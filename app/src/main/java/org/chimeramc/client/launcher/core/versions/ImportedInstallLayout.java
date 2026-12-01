package org.chimeramc.client.core.versions;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * Turns the importer's staging folder into the layout the launcher launches.
 *
 * <p>{@link ImportedPackageLayout} collects an archive's parts into {@code apk/} and {@code obb/}.
 * That is not where the launch reads them: the base package is {@code base.apk.chimera} at the
 * instance root and every split is {@code splits/<name>.apk.chimera}. A bundle left in the staging
 * shape launched without its splits, which is where a bundled package keeps its native libraries -
 * the ABI scan then found nothing and reported {@code unknown}.
 *
 * <p>Plain {@code java.io} so the move rules are unit-tested against a directory tree.
 */
public final class ImportedInstallLayout {

    public static final String BASE = "base.apk.chimera";
    public static final String SPLITS = "splits";

    private ImportedInstallLayout() {
    }

    /** What the move produced. */
    public static final class Result {
        public File base;
        public int splits;
    }

    /**
     * Moves {@code apkDir}'s base to the instance root and its splits under {@code splits/}.
     *
     * @throws IOException when a file cannot be moved; a partial install must fail loudly rather
     *     than produce an instance that lists but cannot launch.
     */
    public static Result install(File apkDir, File versionDir) throws IOException {
        Result result = new Result();
        result.base = new File(versionDir, BASE);
        File[] apks = apkDir == null ? null : apkDir.listFiles();
        if (apks == null) return result;

        File baseSource = new File(apkDir, ImportedPackageLayout.BASE_APK);
        for (File apk : apks) {
            if (!apk.isFile() || !isApk(apk.getName())) continue;
            if (apk.equals(baseSource)) {
                move(apk, result.base);
            } else {
                File splitsDir = new File(versionDir, SPLITS);
                if (!splitsDir.isDirectory() && !splitsDir.mkdirs()) {
                    throw new IOException("could not create " + splitsDir);
                }
                move(apk, new File(splitsDir, apk.getName() + ".chimera"));
                result.splits++;
            }
        }
        // The staging folder is empty now; a stale apk/ would make a backup round-trip confusing.
        File[] leftover = apkDir.listFiles();
        if (leftover != null && leftover.length == 0) apkDir.delete();
        return result;
    }

    /**
     * The row label for an imported instance.
     *
     * <p>The picked file's own name is the most specific thing the importer knows, so it is used
     * when there is one; otherwise the APK's version name keeps the row from showing a raw UUID.
     */
    public static String displayNameFor(String pickedFileName, String versionName) {
        String stem = stem(pickedFileName);
        if (!stem.isEmpty()) return stem;
        String version = versionName == null || versionName.trim().isEmpty()
                ? "Minecraft" : versionName.trim();
        return "Minecraft " + version;
    }

    private static String stem(String fileName) {
        if (fileName == null) return "";
        String name = new File(fileName).getName().trim();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static boolean isApk(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".apk");
    }

    private static void move(File source, File target) throws IOException {
        if (source.equals(target)) return;
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("could not create " + parent.getName());
        }
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[131072];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        }
        if (!source.delete()) {
            throw new IOException("could not remove the staged copy " + source.getName());
        }
    }
}
