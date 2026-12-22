package app.sona.core

// Storage-volume prefixes that differ between phones: internal storage (/storage/emulated/0/),
// its aliases, and SD cards (/storage/XXXX-XXXX/). Stripped so the same file on a new phone
// (or after a card is re-mounted under another id) gets the same key.
private val VOLUME_PREFIX = Regex("^/(?:storage/(?:emulated/\\d+|[^/]+)|sdcard|mnt/sdcard)/")

/**
 * Identity of a song that survives a rebuilt MediaStore database, a backup restore onto another
 * phone and a re-mounted SD card (MediaStore row ids do not). It is the path relative to the
 * storage volume. A song with no path at all falls back to its row id.
 */
fun stableSongKey(path: String, id: Long): String {
    if (path.isBlank()) return "id:$id"
    return path.replaceFirst(VOLUME_PREFIX, "")
}
