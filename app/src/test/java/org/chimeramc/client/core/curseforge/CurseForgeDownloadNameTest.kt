package org.chimeramc.client.core.curseforge

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A CurseForge `fileName` must never be able to place a download outside the cache directory.
 *
 * <p>The API value is written straight into a `File(cacheDir, name)`, so a name carrying `../` or
 * an absolute path would escape it. Only a plain final segment is accepted; anything else falls
 * back to a generated name.
 */
class CurseForgeDownloadNameTest {

    @Test
    fun `a plain file name is kept`() {
        assertEquals("cool-mod.mcaddon", CurseForgeBrowser.safeFileName("cool-mod.mcaddon", 7))
    }

    @Test
    fun `directory components are stripped to the final segment`() {
        assertEquals("evil.zip", CurseForgeBrowser.safeFileName("../../evil.zip", 7))
        assertEquals("evil.zip", CurseForgeBrowser.safeFileName("a/b/c/evil.zip", 7))
        assertEquals("evil.zip", CurseForgeBrowser.safeFileName("a\\b\\evil.zip", 7))
        assertEquals("evil.zip", CurseForgeBrowser.safeFileName("/data/local/tmp/evil.zip", 7))
    }

    @Test
    fun `a name that reduces to a traversal segment falls back`() {
        assertEquals("curseforge_7.zip", CurseForgeBrowser.safeFileName("..", 7))
        assertEquals("curseforge_7.zip", CurseForgeBrowser.safeFileName(".", 7))
        assertEquals("curseforge_7.zip", CurseForgeBrowser.safeFileName("a/..", 7))
    }

    @Test
    fun `an empty name falls back to a generated one`() {
        assertEquals("curseforge_7.zip", CurseForgeBrowser.safeFileName(null, 7))
        assertEquals("curseforge_7.zip", CurseForgeBrowser.safeFileName("", 7))
    }
}
