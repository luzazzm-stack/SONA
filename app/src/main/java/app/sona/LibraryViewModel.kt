package app.sona

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.sona.core.Album
import app.sona.core.Artist
import app.sona.core.FavoriteData
import app.sona.core.FavoritesStore
import app.sona.core.Folder
import app.sona.core.MediaStoreRepository
import app.sona.core.Song
import app.sona.core.SortMode
import app.sona.core.isFavorite
import app.sona.core.UiPrefsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class LibraryState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val favorites: Set<Long> = emptySet(),
    val sort: SortMode = SortMode.Title,
    val tab: Int = 0,
) {
    val favoriteSongs: List<Song> get() = songs.filter { it.id in favorites }
}

private data class Built(
    val songs: List<Song>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val folders: List<Folder>,
)

class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(LibraryState())
    val state = _state.asStateFlow()

    // Raw stored favorites (stable keys + not-yet-migrated MediaStore ids). Main thread only; declared before
    // init because the collector below can start running inside it.
    private var favData = FavoriteData()

    private fun favoriteIds(songs: List<Song>, data: FavoriteData): Set<Long> =
        songs.filter { data.isFavorite(it.id, it.key) }.mapTo(HashSet()) { it.id }

    init {
        // Started before load() is ever called; the tiny prefs read lands well ahead of the
        // MediaStore scan, so the first loaded render is already in the persisted sort order.
        viewModelScope.launch {
            UiPrefsStore.flow(getApplication()).collect { prefs ->
                _state.update { it.copy(sort = prefs.sort, tab = prefs.libraryTab) }
            }
        }
        viewModelScope.launch {
            FavoritesStore.flow(getApplication()).collect { data ->
                favData = data
                _state.update { it.copy(favorites = favoriteIds(it.songs, data)) }
            }
        }
    }

    fun load() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val built = withContext(Dispatchers.IO) {
                val songs = runCatching { MediaStoreRepository.songs(getApplication()) }.getOrDefault(emptyList())
                Built(songs, MediaStoreRepository.albums(songs), MediaStoreRepository.artists(songs), MediaStoreRepository.folders(songs))
            }
            _state.update {
                it.copy(
                    loaded = true, loading = false, songs = built.songs, albums = built.albums, artists = built.artists,
                    folders = built.folders, favorites = favoriteIds(built.songs, favData),
                )
            }
            // Old versions saved favorites as MediaStore ids. Convert the ones this library knows;
            // the rest stay saved untouched (card missing, scan incomplete) and are retried next load.
            if (built.songs.isNotEmpty()) FavoritesStore.migrate(getApplication(), built.songs.associate { it.id to it.key })
        }
    }

    fun setSort(mode: SortMode) {
        _state.update { it.copy(sort = mode) } // instant; the prefs collector re-emits the same value
        viewModelScope.launch { UiPrefsStore.setSort(getApplication(), mode) }
    }

    fun setTab(tab: Int) {
        _state.update { it.copy(tab = tab) }
        viewModelScope.launch { UiPrefsStore.setLibraryTab(getApplication(), tab) }
    }

    fun toggleFavorite(songId: Long) {
        // The stable key comes from the library entry, so a heart tapped before the library has
        // loaded (e.g. from a restored player) is ignored rather than saved under a guess.
        val song = _state.value.songs.firstOrNull { it.id == songId } ?: return
        viewModelScope.launch { FavoritesStore.toggle(getApplication(), song.id, song.key) }
    }
}
