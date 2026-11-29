package org.chimeramc.client.core.minecraft;

import org.chimeramc.client.util.AppLog;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.chimeramc.client.core.mods.Mod;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class BundledResourcePackInstaller {
    private static final String RESOURCE_ROOT = "resources/minecraft_resource_packs";
    private static final String BEHAVIOR_ROOT = "resources/minecraft_behavior_packs";
    private static final String MANAGED_STATE = "chimeralauncher_bundled_mod_packs.json";
    private static final String LEGACY_STATE = "chimeralauncher_bundled_resource_packs.json";
    private static final String GLOBAL_RESOURCE_PACKS = "global_resource_packs.json";
    /** The client's own loading-screen pack, packaged as assets rather than inside a mod. */
    private static final String BUILT_IN_UI_ASSET = "caramel_loading_ui";
    private static final String BUILT_IN_UI_ID = "caramelclient_loading_ui";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private BundledResourcePackInstaller() {}

    /**
     * The outcome of one sync, so the caller can report a partial failure without a launch abort.
     *
     * <p>The caller writes to several candidate game-data roots because the game picks its storage
     * from the instance's isolation setting and internal/external preference, so only one root is
     * actually read. A write to the wrong guess failing is therefore normal, and aborting the launch
     * over it stopped a session that would have run correctly off the other root.
     */
    static final class Result {
        final int packCount;
        final List<File> succeededRoots;
        final List<File> failedRoots;
        final Exception firstError;

        Result(int packCount, List<File> succeededRoots, List<File> failedRoots, Exception firstError) {
            this.packCount = packCount;
            this.succeededRoots = succeededRoots;
            this.failedRoots = failedRoots;
            this.firstError = firstError;
        }

        /** True when every candidate root accepted the packs (the normal case). */
        boolean isComplete() {
            return failedRoots.isEmpty();
        }
    }

    /**
     * Writes the client's built-in loading-screen pack plus every enabled native mod's bundled pack
     * into every candidate game-data root.
     *
     * <p>The loading UI is extracted from assets first: it is part of the client, not of a mod, so
     * it has to be installed even when no mod is enabled. Extraction and the sync itself never
     * throw, because a missing cosmetic pack must not stop a launch.
     */
    static Result sync(Context context, List<Mod> mods, Set<String> loadedModIds, File... gameDataDirs) {
        return sync(discoverBuiltIn(context), mods, loadedModIds, gameDataDirs);
    }

    /**
     * Writes the enabled native mods' bundled packs into every candidate game-data root.
     *
     * <p>Never throws: a failure is returned so the caller can log it and keep launching. Aborting
     * the launch over a bundled pack made the whole instance unlaunchable because one of several
     * candidate roots was not writable, which is a cosmetic problem, not a launch problem.
     */
    static Result sync(List<Mod> mods, Set<String> loadedModIds, File... gameDataDirs) {
        return sync(Collections.<Pack>emptyList(), mods, loadedModIds, gameDataDirs);
    }

    /**
     * Test seam: treats {@code builtInPack} as the client's built-in UI pack, without an Android
     * {@link Context}. The production path extracts the same directory from assets first.
     */
    static Result syncWithBuiltInPack(File builtInPack, List<Mod> mods, Set<String> loadedModIds,
            File... gameDataDirs) {
        List<Pack> builtIn = new ArrayList<>();
        Pack pack = readPack(BUILT_IN_UI_ID, builtInPack, PackType.RESOURCE);
        if (pack != null) {
            builtIn.add(new Pack(pack.modId, pack.source, pack.uuid, pack.version,
                    pack.targetName, pack.type, true));
        }
        return sync(builtIn, mods, loadedModIds, gameDataDirs);
    }

    private static Result sync(List<Pack> builtInPacks, List<Mod> mods, Set<String> loadedModIds,
            File... gameDataDirs) {
        List<Pack> packs = discover(builtInPacks, mods, loadedModIds);
        List<File> succeeded = new ArrayList<>();
        List<File> failed = new ArrayList<>();
        Exception firstError = null;
        for (File gameDataDir : gameDataDirs) {
            if (gameDataDir == null) continue;
            try {
                syncRoot(gameDataDir, packs);
                succeeded.add(gameDataDir);
            } catch (Exception error) {
                // Exception, not IOException: a JSON serialisation failure or an unexpected runtime
                // error must not be the one thing that stops a launch either.
                failed.add(gameDataDir);
                if (firstError == null) firstError = error;
                else firstError.addSuppressed(error);
            }
        }
        return new Result(packs.size(), succeeded, failed, firstError);
    }

    /**
     * Extracts {@code assets/caramel_loading_ui} into the cache and returns it as a resource pack.
     *
     * <p>Assets are not files, so the pack has to be materialised before the existing copy path can
     * install it. The extraction directory is rebuilt on every launch: the pack is small, and a
     * stale copy after an app update would keep showing the previous build's art.
     */
    private static List<Pack> discoverBuiltIn(Context context) {
        if (context == null) return Collections.emptyList();
        File target = new File(context.getCacheDir(), "bundled_ui_packs/" + BUILT_IN_UI_ASSET);
        try {
            deleteRecursively(target);
            copyAssetDirectory(context.getAssets(), BUILT_IN_UI_ASSET, target);
            Pack pack = readPack(BUILT_IN_UI_ID, target, PackType.RESOURCE);
            if (pack == null) return Collections.emptyList();
            return Collections.singletonList(new Pack(pack.modId, pack.source, pack.uuid,
                    pack.version, pack.targetName, pack.type, true));
        } catch (Exception error) {
            AppLog.warnOnce("CaramelClient", "BundledResourcePackInstaller:discoverBuiltIn",
                    "Ignored a failure extracting the built-in loading UI", error);
            return Collections.emptyList();
        }
    }

    private static void copyAssetDirectory(AssetManager assets, String path, File target)
            throws IOException {
        String[] children = assets.list(path);
        if (children == null || children.length == 0) {
            ensureDirectory(target.getParentFile());
            try (InputStream input = assets.open(path);
                    OutputStream output = new FileOutputStream(target)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) > 0) output.write(buffer, 0, read);
            }
            return;
        }
        ensureDirectory(target);
        for (String child : children) {
            copyAssetDirectory(assets, path + '/' + child, new File(target, child));
        }
    }

    private static List<Pack> discover(List<Pack> builtInPacks, List<Mod> mods,
            Set<String> loadedModIds) {
        Map<String, Pack> packs = new LinkedHashMap<>();
        if (builtInPacks != null) {
            for (Pack pack : builtInPacks) packs.put(pack.type.name() + ':' + pack.uuid, pack);
        }
        if (mods == null || loadedModIds == null) return new ArrayList<>(packs.values());
        for (Mod mod : mods) {
            if (mod == null || !mod.isEnabled() || !loadedModIds.contains(mod.getId()) || mod.getModRootPath() == null) continue;
            discoverRoot(packs, mod.getId(), new File(mod.getModRootPath(), RESOURCE_ROOT), PackType.RESOURCE);
            discoverRoot(packs, mod.getId(), new File(mod.getModRootPath(), BEHAVIOR_ROOT), PackType.BEHAVIOR);
        }
        return new ArrayList<>(packs.values());
    }

    private static void discoverRoot(Map<String, Pack> packs, String modId, File root, PackType type) {
        File[] entries = root.listFiles(File::isDirectory);
        if (entries == null) return;
        java.util.Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File entry : entries) {
            Pack pack = readPack(modId, entry, type);
            if (pack != null) packs.put(type.name() + ':' + pack.uuid, pack);
        }
    }

    private static Pack readPack(String modId, File root, PackType type) {
        File manifest = new File(root, "manifest.json");
        if (!manifest.isFile()) return null;
        try (FileReader reader = new FileReader(manifest)) {
            JsonObject document = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject header = document.getAsJsonObject("header");
            JsonArray modules = document.getAsJsonArray("modules");
            if (header == null || !header.has("uuid") || !header.has("version") || modules == null) return null;
            boolean compatibleModule = false;
            for (JsonElement element : modules) {
                if (!element.isJsonObject()) continue;
                JsonObject module = element.getAsJsonObject();
                if (!module.has("type")) continue;
                String moduleType = module.get("type").getAsString().toLowerCase(Locale.ROOT);
                if (type == PackType.RESOURCE && "resources".equals(moduleType)) compatibleModule = true;
                if (type == PackType.BEHAVIOR && ("data".equals(moduleType) || "script".equals(moduleType))) compatibleModule = true;
            }
            if (!compatibleModule) return null;
            String uuid = header.get("uuid").getAsString().trim().toLowerCase(Locale.ROOT);
            JsonArray version = header.getAsJsonArray("version");
            if (uuid.isEmpty() || version == null || version.size() < 3) return null;
            JsonArray versionCopy = new JsonArray();
            for (JsonElement element : version) versionCopy.add(element.deepCopy());
            String prefix = type == PackType.RESOURCE ? "chimeralauncher_rp_" : "chimeralauncher_bp_";
            String targetName = prefix + uuid.replaceAll("[^a-z0-9._-]", "_");
            return new Pack(modId, root, uuid, versionCopy, targetName, type, false);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void syncRoot(File gameDataDir, List<Pack> desired) throws IOException {
        File resourcePacksDir = new File(gameDataDir, "resource_packs");
        File behaviorPacksDir = new File(gameDataDir, "behavior_packs");
        File minecraftPeDir = new File(gameDataDir, "minecraftpe");
        ensureDirectory(resourcePacksDir);
        ensureDirectory(behaviorPacksDir);
        ensureDirectory(minecraftPeDir);

        File stateFile = new File(minecraftPeDir, MANAGED_STATE);
        File legacyStateFile = new File(minecraftPeDir, LEGACY_STATE);
        List<ManagedPack> previous = readState(stateFile);
        if (previous.isEmpty()) previous = readState(legacyStateFile);
        Set<String> desiredTargets = new HashSet<>();
        Set<String> managedResourceUuids = new HashSet<>();
        for (ManagedPack pack : previous) {
            if (pack.type == PackType.RESOURCE) managedResourceUuids.add(pack.uuid);
        }
        for (Pack pack : desired) {
            desiredTargets.add(pack.type.name() + ':' + pack.targetName);
            if (pack.type == PackType.RESOURCE) managedResourceUuids.add(pack.uuid);
        }

        for (ManagedPack pack : previous) {
            if (!desiredTargets.contains(pack.type.name() + ':' + pack.targetName)) {
                deleteRecursively(new File(packDirectory(pack.type, resourcePacksDir, behaviorPacksDir), pack.targetName));
            }
        }

        for (Pack pack : desired) {
            File parent = packDirectory(pack.type, resourcePacksDir, behaviorPacksDir);
            File target = new File(parent, pack.targetName);
            File staging = new File(parent, pack.targetName + ".chimeralauncher_tmp");
            deleteRecursively(staging);
            copyRecursively(pack.source, staging);
            deleteRecursively(target);
            moveReplace(staging, target);
        }

        mergeGlobalResourcePacks(new File(minecraftPeDir, GLOBAL_RESOURCE_PACKS), managedResourceUuids, desired);
        writeState(stateFile, desired);
        if (legacyStateFile.isFile() && !legacyStateFile.delete()) {
            throw new IOException("Failed to remove legacy bundled-pack state");
        }
    }

    private static File packDirectory(PackType type, File resourcePacksDir, File behaviorPacksDir) {
        return type == PackType.RESOURCE ? resourcePacksDir : behaviorPacksDir;
    }

    private static List<ManagedPack> readState(File stateFile) {
        List<ManagedPack> result = new ArrayList<>();
        if (!stateFile.isFile()) return result;
        try (FileReader reader = new FileReader(stateFile)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonArray entries = root.getAsJsonArray("packs");
            if (entries == null) return result;
            for (JsonElement element : entries) {
                if (!element.isJsonObject()) continue;
                JsonObject object = element.getAsJsonObject();
                if (!object.has("uuid") || !object.has("target")) continue;
                PackType type = PackType.RESOURCE;
                if (object.has("type") && "behavior".equalsIgnoreCase(object.get("type").getAsString())) {
                    type = PackType.BEHAVIOR;
                }
                String target = object.get("target").getAsString();
                if (!target.startsWith("chimeralauncher_") || !target.equals(new File(target).getName())) continue;
                result.add(new ManagedPack(object.get("uuid").getAsString(), target, type));
            }
        } catch (Exception ignored) {
            AppLog.warnOnce("CaramelClient", "BundledResourcePackInstaller:readState", "Ignored a failure in readState", ignored);
        }
        return result;
    }

    private static void writeState(File stateFile, List<Pack> desired) throws IOException {
        JsonObject root = new JsonObject();
        JsonArray entries = new JsonArray();
        for (Pack pack : desired) {
            JsonObject entry = new JsonObject();
            entry.addProperty("mod_id", pack.modId);
            entry.addProperty("type", pack.type == PackType.RESOURCE ? "resource" : "behavior");
            entry.addProperty("uuid", pack.uuid);
            entry.addProperty("target", pack.targetName);
            entry.add("version", pack.version.deepCopy());
            entries.add(entry);
        }
        root.add("packs", entries);
        writeJsonAtomic(stateFile, root);
    }

    private static void mergeGlobalResourcePacks(File globalFile, Set<String> managedUuids, List<Pack> desired) throws IOException {
        List<JsonElement> userEntries = new ArrayList<>();
        if (globalFile.isFile()) {
            try (FileReader reader = new FileReader(globalFile)) {
                JsonElement parsed = JsonParser.parseReader(reader);
                if (!parsed.isJsonArray()) throw new IOException("Invalid global_resource_packs.json: expected a JSON array");
                for (JsonElement element : parsed.getAsJsonArray()) {
                    if (!element.isJsonObject()) {
                        userEntries.add(element.deepCopy());
                        continue;
                    }
                    JsonObject object = element.getAsJsonObject();
                    String uuid = object.has("pack_id") ? object.get("pack_id").getAsString().toLowerCase(Locale.ROOT) : "";
                    if (!managedUuids.contains(uuid)) userEntries.add(object.deepCopy());
                }
            } catch (IOException error) {
                throw error;
            } catch (Exception error) {
                throw new IOException("Failed to parse global_resource_packs.json", error);
            }
        }
        JsonArray output = new JsonArray();
        // Bedrock applies active packs bottom-up: the last entry wins. The client's own loading UI
        // therefore goes first, so a user pack placed after it still overrides the loading screen.
        for (Pack pack : desired) {
            if (pack.type == PackType.RESOURCE && pack.builtIn) output.add(globalEntry(pack));
        }
        for (JsonElement entry : userEntries) output.add(entry);
        for (Pack pack : desired) {
            if (pack.type == PackType.RESOURCE && !pack.builtIn) output.add(globalEntry(pack));
        }
        writeJsonAtomic(globalFile, output);
    }

    private static JsonObject globalEntry(Pack pack) {
        JsonObject entry = new JsonObject();
        entry.addProperty("pack_id", pack.uuid);
        entry.add("version", pack.version.deepCopy());
        return entry;
    }

    private static void writeJsonAtomic(File target, JsonElement json) throws IOException {
        ensureDirectory(target.getParentFile());
        File temp = new File(target.getParentFile(), target.getName() + ".chimeralauncher_tmp");
        try (FileWriter writer = new FileWriter(temp, false)) {
            GSON.toJson(json, writer);
        }
        moveReplace(temp, target);
    }

    private static void copyRecursively(File source, File target) throws IOException {
        if (source.isDirectory()) {
            ensureDirectory(target);
            File[] children = source.listFiles();
            if (children == null) return;
            for (File child : children) copyRecursively(child, new File(target, child.getName()));
            return;
        }
        ensureDirectory(target.getParentFile());
        Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
    }

    private static void moveReplace(File source, File target) throws IOException {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteRecursively(File file) throws IOException {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        if (!file.delete() && file.exists()) throw new IOException("Failed to delete " + file);
    }

    private static void ensureDirectory(File dir) throws IOException {
        if (dir == null || dir.isDirectory()) return;
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("Failed to create " + dir);
    }

    private enum PackType { RESOURCE, BEHAVIOR }

    private static final class Pack {
        final String modId;
        final File source;
        final String uuid;
        final JsonArray version;
        final String targetName;
        final PackType type;
        final boolean builtIn;

        Pack(String modId, File source, String uuid, JsonArray version, String targetName,
                PackType type, boolean builtIn) {
            this.modId = modId;
            this.source = source;
            this.uuid = uuid;
            this.version = version;
            this.targetName = targetName;
            this.type = type;
            this.builtIn = builtIn;
        }
    }

    private static final class ManagedPack {
        final String uuid;
        final String targetName;
        final PackType type;

        ManagedPack(String uuid, String targetName, PackType type) {
            this.uuid = uuid;
            this.targetName = targetName;
            this.type = type;
        }
    }
}
