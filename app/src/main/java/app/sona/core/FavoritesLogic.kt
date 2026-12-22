package app.sona.core

/** Favorites as stored: stable keys, plus MediaStore ids saved by app versions before the keys. */
data class FavoriteData(val keys: Set<String> = emptySet(), val legacyIds: Set<String> = emptySet())

fun FavoriteData.isFavorite(id: Long, key: String): Boolean = key in keys || id.toString() in legacyIds

/**
 * One-time move of legacy ids to stable keys. Only ids found in [idToKey] (the songs the library
 * knows right now) are converted; every other id stays in [FavoriteData.legacyIds] untouched, so
 * nothing is lost while the library is still loading or a storage card is missing.
 */
fun migrateFavorites(data: FavoriteData, idToKey: Map<Long, String>): FavoriteData {
    if (data.legacyIds.isEmpty()) return data
    val keys = data.keys.toMutableSet()
    val remaining = LinkedHashSet<String>()
    for (raw in data.legacyIds) {
        val key = raw.toLongOrNull()?.let { idToKey[it] }
        if (key != null) keys.add(key) else remaining.add(raw)
    }
    return FavoriteData(keys, remaining)
}

/** Flip one song. Removes it under both identities so a not-yet-migrated heart can be unset. */
fun toggleFavorite(data: FavoriteData, id: Long, key: String): FavoriteData =
    if (data.isFavorite(id, key)) FavoriteData(data.keys - key, data.legacyIds - id.toString())
    else FavoriteData(data.keys + key, data.legacyIds)
