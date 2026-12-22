package app.sona.core

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.favDataStore by preferencesDataStore(
    name = "sona_favorites",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

// Old versions saved MediaStore ids here; they are kept (and migrated) so no heart is lost.
private val LEGACY_ID_KEY = stringSetPreferencesKey("favorite_song_ids")
private val SONG_KEY_KEY = stringSetPreferencesKey("favorite_song_keys")

/** Favorites persistence: a set of stable song keys (see [stableSongKey]). */
object FavoritesStore {
    fun flow(context: Context): Flow<FavoriteData> =
        context.favDataStore.data.emptyOnReadError().map { prefs ->
            FavoriteData(prefs[SONG_KEY_KEY].orEmpty(), prefs[LEGACY_ID_KEY].orEmpty())
        }

    suspend fun toggle(context: Context, songId: Long, songKey: String): Boolean =
        context.favDataStore.editSafely { prefs ->
            val next = toggleFavorite(FavoriteData(prefs[SONG_KEY_KEY].orEmpty(), prefs[LEGACY_ID_KEY].orEmpty()), songId, songKey)
            prefs[SONG_KEY_KEY] = next.keys
            prefs[LEGACY_ID_KEY] = next.legacyIds
        }

    /** Converts legacy ids that match a known song; leaves the rest. Safe to call on every library load. */
    suspend fun migrate(context: Context, idToKey: Map<Long, String>): Boolean =
        context.favDataStore.editSafely { prefs ->
            val cur = FavoriteData(prefs[SONG_KEY_KEY].orEmpty(), prefs[LEGACY_ID_KEY].orEmpty())
            if (cur.legacyIds.isEmpty()) return@editSafely
            val next = migrateFavorites(cur, idToKey)
            if (next == cur) return@editSafely
            prefs[SONG_KEY_KEY] = next.keys
            prefs[LEGACY_ID_KEY] = next.legacyIds
        }
}
