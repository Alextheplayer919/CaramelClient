package org.chimeramc.client.core.versions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Where an imported bundle's parts have to end up for the launch to find them.
 *
 * <p>The launcher reads the base from {@code base.apk.chimera} and every split from
 * {@code splits/<name>.apk.chimera}. A bundle that stayed in the staging {@code apk/} folder kept
 * its native libraries invisible to the ABI scan.
 */
public class ImportedInstallLayoutTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void theBaseAndEverySplitMoveWhereTheLaunchReadsThem() throws IOException {
        File versionDir = folder.newFolder("instance");
        File apkDir = new File(versionDir, "apk");
        assertTrue(apkDir.mkdirs());
        write(new File(apkDir, "base.apk"), 2048);
        write(new File(apkDir, "split_config.arm64_v8a.apk"), 4096);

        ImportedInstallLayout.Result result = ImportedInstallLayout.install(apkDir, versionDir);

        assertEquals(2048, result.base.length());
        assertEquals(1, result.splits);
        assertTrue(new File(versionDir, "splits/split_config.arm64_v8a.apk.chimera").isFile());
        assertFalse(new File(versionDir, "apk").exists());
    }

    @Test
    public void aStagedFolderWithoutABaseYieldsNoBase() throws IOException {
        File versionDir = folder.newFolder("empty");
        File apkDir = new File(versionDir, "apk");
        assertTrue(apkDir.mkdirs());
        write(new File(apkDir, "split_config.arm64_v8a.apk"), 16);

        ImportedInstallLayout.Result result = ImportedInstallLayout.install(apkDir, versionDir);

        assertTrue(result.base == null || !result.base.isFile());
        assertEquals(1, result.splits);
    }

    @Test
    public void theRowLabelComesFromThePickedFileName() {
        assertEquals("Minecraft_1.26.60.30", ImportedInstallLayout.displayNameFor(
                "Minecraft_1.26.60.30.xapk", "1.26.60.30"));
        assertEquals("Minecraft 1.26.60.30", ImportedInstallLayout.displayNameFor(null, "1.26.60.30"));
    }

    private static void write(File file, int bytes) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("could not create " + parent);
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(new byte[bytes]);
        }
    }
}
