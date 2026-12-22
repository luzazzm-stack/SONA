package app.sona.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesTest {

    @Test fun keyIgnoresStorageVolume() {
        assertEquals("Music/a/b.mp3", stableSongKey("/storage/emulated/0/Music/a/b.mp3", 1))
        assertEquals("Music/a/b.mp3", stableSongKey("/storage/1234-ABCD/Music/a/b.mp3", 99))
        assertEquals("Music/a/b.mp3", stableSongKey("/sdcard/Music/a/b.mp3", 7))
    }

    @Test fun keyFallsBackToIdWithoutPath() {
        assertEquals("id:42", stableSongKey("", 42))
        assertEquals("id:42", stableSongKey("  ", 42))
    }

    @Test fun migratesOnlyKnownIdsAndKeepsTheRest() {
        val data = FavoriteData(keys = setOf("Music/old.mp3"), legacyIds = setOf("1", "2", "3", "junk"))
        val out = migrateFavorites(data, mapOf(1L to "Music/one.mp3", 3L to "Music/three.mp3"))
        assertEquals(setOf("Music/old.mp3", "Music/one.mp3", "Music/three.mp3"), out.keys)
        // 2 is not in the library right now (card missing / scan incomplete): must NOT be dropped.
        assertEquals(setOf("2", "junk"), out.legacyIds)
    }

    @Test fun emptyLibraryMigratesNothing() {
        val data = FavoriteData(legacyIds = setOf("1", "2"))
        assertEquals(data, migrateFavorites(data, emptyMap()))
    }

    @Test fun migrationIsIdempotent() {
        val data = FavoriteData(legacyIds = setOf("1", "2"))
        val once = migrateFavorites(data, mapOf(1L to "a", 2L to "b"))
        assertEquals(once, migrateFavorites(once, mapOf(1L to "a", 2L to "b")))
        assertTrue(once.legacyIds.isEmpty())
    }

    @Test fun toggleAddsAndRemovesByKey() {
        val on = toggleFavorite(FavoriteData(), 5, "k")
        assertTrue(on.isFavorite(5, "k"))
        assertFalse(toggleFavorite(on, 5, "k").isFavorite(5, "k"))
    }

    @Test fun toggleOffClearsAnUnmigratedLegacyHeart() {
        val data = FavoriteData(legacyIds = setOf("5", "6"))
        assertTrue(data.isFavorite(5, "k"))
        val off = toggleFavorite(data, 5, "k")
        assertFalse(off.isFavorite(5, "k"))
        assertEquals(setOf("6"), off.legacyIds)
    }
}
