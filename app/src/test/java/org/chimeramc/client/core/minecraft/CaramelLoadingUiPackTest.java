package org.chimeramc.client.core.minecraft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The in-game loading UI ships, is a real resource pack, and is installed below user packs.
 *
 * <p>Two failures are invisible without a device: a pack whose manifest is not a resources module
 * (the game silently ignores it) and a pack placed above the player's own UI pack (the client would
 * override the user instead of the other way round). Both are pinned against the real asset files.
 */
public class CaramelLoadingUiPackTest {

    private static final Path ROOT = findRoot();
    private static final Path PACK = ROOT.resolve("app/src/main/assets/caramel_loading_ui");
    private static final Pattern TEXTURE =
            Pattern.compile("\"textures/ui/([a-z0-9_]+)\"");

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void theBuiltInPackIsAValidResourcesModule() throws IOException {
        JsonObject manifest = JsonParser.parseString(read(PACK.resolve("manifest.json")))
                .getAsJsonObject();
        assertEquals(2, manifest.get("format_version").getAsInt());
        JsonObject header = manifest.getAsJsonObject("header");
        JsonArray modules = manifest.getAsJsonArray("modules");
        assertEquals(1, modules.size());
        JsonObject module = modules.get(0).getAsJsonObject();
        assertEquals("resources", module.get("type").getAsString());
        assertNotEquals("the module uuid must differ from the header uuid",
                header.get("uuid").getAsString(), module.get("uuid").getAsString());
        assertEquals(3, header.getAsJsonArray("version").size());
        assertEquals(3, module.getAsJsonArray("version").size());
    }

    @Test
    public void everyTextureTheScreenNamesShips() throws IOException {
        String screen = read(PACK.resolve("ui/progress_screen.json"));
        Matcher matcher = TEXTURE.matcher(screen);
        int found = 0;
        while (matcher.find()) {
            found++;
            Path texture = PACK.resolve("textures/ui/" + matcher.group(1) + ".png");
            assertTrue(matcher.group(1) + " is named by the screen but not shipped",
                    Files.isRegularFile(texture));
            assertTrue(matcher.group(1) + " is suspiciously small to be art",
                    Files.size(texture) > 500L);
        }
        assertTrue("the screen must reference the Caramel textures", found >= 4);
    }

    @Test
    public void theScreenIsOffsetFreeAndOverridesTheProgressNamespace() throws IOException {
        String screen = read(PACK.resolve("ui/progress_screen.json"));
        assertFalse("the JSON UI pack must not carry native offsets",
                screen.toLowerCase(java.util.Locale.ROOT).contains("libminecraftpe"));
        JsonObject document = JsonParser.parseString(screen).getAsJsonObject();
        assertEquals("progress", document.get("namespace").getAsString());
        JsonObject root = document.getAsJsonObject("progress_screen@common.base_screen");
        assertTrue("the loading screen must route to the Caramel content",
                root.get("$screen_content").getAsString()
                        .equals("progress.caramel_progress_content"));
        // The world-loading screen extends the progress screen, so it has to resolve too or the
        // in-game loading screen would be missing when a world opens.
        assertTrue(document.has("world_loading_progress_screen@progress.progress_screen"));
        assertTrue(document.has("caramel_progress_content"));
    }

    @Test
    public void theWordmarkAndCardsAreDrawnFromTheNamedTextures() throws IOException {
        String screen = read(PACK.resolve("ui/progress_screen.json"));
        assertTrue(screen.contains("textures/ui/caramel_logo_leaf"));
        assertTrue(screen.contains("textures/ui/caramel_progress_bar"));
        assertTrue(screen.contains("textures/ui/caramel_progress_knob"));
        assertTrue(screen.contains("textures/ui/caramel_discord_card"));
        assertTrue(screen.contains("textures/ui/caramel_news_banner"));
    }

    @Test
    public void theBuiltInPackInstallsAndSitsBelowUserPacks() throws Exception {
        File root = temp.newFolder("root");
        File minecraftPe = new File(root, "minecraftpe");
        assertTrue(minecraftPe.mkdirs());
        String userUuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
        Files.write(new File(minecraftPe, "global_resource_packs.json").toPath(),
                ("[{\"pack_id\":\"" + userUuid + "\",\"version\":[1,0,0]}]")
                        .getBytes(StandardCharsets.UTF_8));

        BundledResourcePackInstaller.Result result = BundledResourcePackInstaller
                .syncWithBuiltInPack(PACK.toFile(), Collections.emptyList(),
                        Collections.emptySet(), root);

        assertTrue(result.isComplete());
        assertEquals("the client's loading UI must install even with no mods", 1, result.packCount);

        JsonArray entries = JsonParser.parseString(
                read(new File(minecraftPe, "global_resource_packs.json").toPath()))
                .getAsJsonArray();
        assertEquals(2, entries.size());
        String builtIn = entries.get(0).getAsJsonObject().get("pack_id").getAsString();
        assertNotEquals("the built-in pack must not replace the user's entry", userUuid, builtIn);
        // Bedrock applies bottom-up: the last entry wins, so the user's pack must come last.
        assertEquals(userUuid,
                entries.get(1).getAsJsonObject().get("pack_id").getAsString());
        assertTrue("the pack must be copied under a managed name",
                new File(root, "resource_packs/chimeralauncher_rp_" + builtIn).isDirectory());
        assertTrue(new File(root, "resource_packs/chimeralauncher_rp_" + builtIn
                + "/ui/progress_screen.json").isFile());
    }

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path findRoot() {
        Path dir = Paths.get("").toAbsolutePath();
        for (Path p = dir; p != null; p = p.getParent()) {
            if (Files.isRegularFile(p.resolve("settings.gradle"))) return p;
        }
        return dir;
    }
}
