package org.chimeramc.client.core.minecraft;

import android.util.Log;

import org.chimeramc.client.preloader.NativeMapper;

import java.io.File;

/**
 * Opens one extracted game library, mapping any dependency the launcher cannot open itself.
 *
 * <p>1.26.60's {@code libminecraftpe.so} names {@code libpairipcore.so} in {@code DT_NEEDED}. That
 * file cannot be opened as a library in its own right: its {@code JNI_OnLoad} aborts outside the
 * game's own process ("Bad JNI version"), and {@code System.load} always runs that hook. It is
 * therefore mapped with a raw {@code dlopen} first, so the game library finds it as a dependency.
 */
public final class GameLibraryOpener {

    private static final String TAG = "GamePackageManager";
    private static final String PAIRIP_LIBRARY = "libpairipcore.so";

    /**
     * The pairip file already mapped into the process, or null.
     *
     * <p>Mapping is a process-wide `dlopen` of a dependency every library in the bundle needs, so
     * doing it before each {@link System#load} took the linker lock for every library without
     * changing anything. The path (not a boolean) is remembered so a launch from a different
     * extracted directory still maps its own copy.
     */
    private static String mappedPairIpPath;

    private GameLibraryOpener() {
    }

    /**
     * Loads {@code library} into the process.
     *
     * @param library     the extracted library file
     * @param nativeDir   the directory the game's libraries were extracted to
     * @param versionCode the instance's version code, for the dependency gate
     */
    public static void open(File library, File nativeDir, String versionCode) {
        // Every library in the bundle is PairIP-protected, and the bundle is opened in list order,
        // so mapping only when the game library came round was too late: fmod is opened first and
        // its JNI_OnLoad then returned a version the VM rejects ("Bad JNI version ... : 28"). It
        // must be mapped before the first open; once it is in the global namespace, later opens
        // find it without another dlopen.
        if (NativeLibraryVersionGate.shouldLoadPairIp(versionCode)) {
            mapDependencyOnce(new File(nativeDir, PAIRIP_LIBRARY));
        }
        System.load(library.getAbsolutePath());
    }

    private static void mapDependencyOnce(File dependency) {
        String path;
        try {
            path = dependency.getCanonicalPath();
        } catch (java.io.IOException e) {
            path = dependency.getAbsolutePath();
        }
        synchronized (GameLibraryOpener.class) {
            if (path.equals(mappedPairIpPath)) {
                return;
            }
            mapDependency(dependency);
            mappedPairIpPath = path;
        }
    }

    private static void mapDependency(File dependency) {
        if (!dependency.isFile() || dependency.length() <= 0L) {
            throw new IllegalStateException(dependency.getName() + " missing from "
                    + dependency.getParent());
        }
        String error = NativeMapper.dlopenGlobal(dependency.getAbsolutePath());
        if (error != null) {
            throw new IllegalStateException("Failed to map " + dependency.getName() + ": " + error);
        }
        Log.i(TAG, "Mapped " + dependency.getName() + " before the bundle");
    }
}
