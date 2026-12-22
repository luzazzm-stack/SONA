package app.sona.core

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import java.io.IOException

private const val TAG = "SonaPrefs"

/** A settings file that cannot be read (full storage, corrupt) reads as empty instead of crashing the collector. */
internal fun Flow<Preferences>.emptyOnReadError(): Flow<Preferences> = catch { e ->
    if (e !is IOException) throw e
    Log.w(TAG, "Could not read settings, using defaults", e)
    emit(emptyPreferences())
}

/** Writes a setting; a failed write (full or unwritable storage) is logged and reported as false, never thrown. */
internal suspend fun DataStore<Preferences>.editSafely(transform: suspend (MutablePreferences) -> Unit): Boolean =
    try {
        edit(transform)
        true
    } catch (e: IOException) {
        Log.w(TAG, "Could not save settings", e)
        false
    }
