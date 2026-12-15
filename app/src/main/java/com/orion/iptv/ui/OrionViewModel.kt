package com.orion.iptv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.orion.iptv.data.EpisodeWithUrl
import com.orion.iptv.data.IptvRepository
import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.EpgProgramEntity
import com.orion.iptv.data.local.OrionDatabase
import com.orion.iptv.data.remote.XtreamEpisode
import com.orion.iptv.player.OrionPlayerManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SeasonGroup(
    val seasonNumber: String,
    val episodes: List<EpisodeWithUrl>
)

data class NextEpisodeInfo(
    val seriesId: Long,
    val seriesName: String,
    val seriesLogo: String?,
    val episode: XtreamEpisode,
    val streamUrl: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class OrionViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = OrionDatabase.getInstance(application).orionDao()
    private val repository = IptvRepository(dao)
    val playerManager = OrionPlayerManager(application)

    val activePlaylist = dao.getActivePlaylist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _contentType = MutableStateFlow("LIVE")
    val contentType: StateFlow<String> = _contentType

    private val _selectedGroup = MutableStateFlow("FAVORITES")
    val selectedGroup: StateFlow<String> = _selectedGroup

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val groups: StateFlow<List<String>> = _contentType
        .flatMapLatest { type -> dao.getVisibleGroupsByType(type) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val channels: StateFlow<List<ChannelEntity>> = combine(
        _contentType,
        _selectedGroup,
        _searchQuery
    ) { type, group, query -> Triple(type, group, query) }
        .flatMapLatest { (type, group, query) ->
            when {
                query.isNotBlank() -> dao.searchChannelsByType(type, query)
                group == "FAVORITES" -> dao.getFavoriteChannelsByType(type)
                group == "RECENT" -> dao.getRecentlyWatchedByType(type)
                group == "NEW" -> dao.getNewlyAddedByType(type)
                else -> dao.getChannelsByTypeAndGroup(type, group)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentChannel = MutableStateFlow<ChannelEntity?>(null)
    val currentChannel: StateFlow<ChannelEntity?> = _currentChannel

    private val _currentEpg = MutableStateFlow<EpgProgramEntity?>(null)
    val currentEpg: StateFlow<EpgProgramEntity?> = _currentEpg

    private val _isFullScreen = MutableStateFlow(false)
    val isFullScreen: StateFlow<Boolean> = _isFullScreen

    private val _showSetupDialog = MutableStateFlow(false)
    val showSetupDialog: StateFlow<Boolean> = _showSetupDialog

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    private val _selectedSeries = MutableStateFlow<ChannelEntity?>(null)
    val selectedSeries: StateFlow<ChannelEntity?> = _selectedSeries

    private val _seriesSeasons = MutableStateFlow<List<SeasonGroup>>(emptyList())
    val seriesSeasons: StateFlow<List<SeasonGroup>> = _seriesSeasons

    private val _isLoadingEpisodes = MutableStateFlow(false)
    val isLoadingEpisodes: StateFlow<Boolean> = _isLoadingEpisodes

    private val _nextEpisode = MutableStateFlow<NextEpisodeInfo?>(null)
    val nextEpisode: StateFlow<NextEpisodeInfo?> = _nextEpisode

    private var cachedSeriesId: Long = 0L
    private var cachedSeriesName: String = ""
    private var cachedSeriesLogo: String? = null
    private var cachedSeasons: List<SeasonGroup> = emptyList()

    init {
        viewModelScope.launch {
            groups.collect { list ->
                if (list.isNotEmpty() && _selectedGroup.value == "FAVORITES") {
                    val favs = dao.getFavoriteChannelsByType(_contentType.value).first()
                    if (favs.isEmpty()) {
                        _selectedGroup.value = list.first()
                    }
                }
            }
        }
    }

    fun selectContentType(type: String) {
        if (_contentType.value == type) return
        _contentType.value = type
        _searchQuery.value = ""
        _selectedGroup.value = "FAVORITES"
    }

    fun selectGroup(group: String) {
        _searchQuery.value = ""
        _selectedGroup.value = group
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun onChannelClicked(channel: ChannelEntity) {
        when (channel.contentType) {
            "SERIES" -> {
                markAsWatched(channel.id)
                if (channel.streamUrl.isNotBlank()) {
                    _nextEpisode.value = null
                    _currentChannel.value = channel
                    playWithResume(channel)
                    _isFullScreen.value = true
                } else {
                    openSeriesDialog(channel)
                }
            }
            "MOVIE" -> {
                _nextEpisode.value = null
                markAsWatched(channel.id)
                _currentChannel.value = channel
                _currentEpg.value = null
                playWithResume(channel)
                _isFullScreen.value = true
            }
            else -> {
                _nextEpisode.value = null
                if (_currentChannel.value?.id == channel.id) {
                    _isFullScreen.value = true
                } else {
                    _currentChannel.value = channel
                    playerManager.playStream(channel.streamUrl)
                    loadEpgForChannel(channel)
                }
            }
        }
    }

    private fun playWithResume(channel: ChannelEntity) {
        playerManager.playStream(channel.streamUrl)
        if (channel.id > 0L) {
            viewModelScope.launch {
                val savedPos = dao.getSavedPosition(channel.id) ?: channel.savedPosition
                if (savedPos > 5000L) {
                    var waited = 0
                    while (playerManager.exoPlayer.duration <= 0L && waited < 4000) {
                        delay(200)
                        waited += 200
                    }
                    val duration = playerManager.exoPlayer.duration
                    if (duration <= 0L || savedPos < duration - 10000L) {
                        playerManager.exoPlayer.seekTo(savedPos)
                    }
                }
            }
        }
    }

    fun saveCurrentPlaybackProgress() {
        val channel = _currentChannel.value ?: return
        if (channel.contentType == "LIVE" || channel.id <= 0L) return
        val pos = playerManager.exoPlayer.currentPosition
        val duration = playerManager.exoPlayer.duration
        if (pos > 3000L) {
            val positionToSave = if (duration > 0L && pos >= duration - 15000L) 0L else pos
            viewModelScope.launch {
                dao.updatePlaybackProgress(channel.id, positionToSave, System.currentTimeMillis())
            }
        }
    }

    private fun markAsWatched(channelId: Long) {
        if (channelId <= 0L) return
        viewModelScope.launch {
            dao.updateLastWatched(channelId, System.currentTimeMillis())
        }
    }

    private fun openSeriesDialog(series: ChannelEntity) {
        _selectedSeries.value = series
        _seriesSeasons.value = emptyList()
        _isLoadingEpisodes.value = true
        viewModelScope.launch {
            val map = repository.getSeriesEpisodes(series.streamId)
            val seasonsList = map.map { (season, eps) ->
                SeasonGroup(seasonNumber = season, episodes = eps)
            }
            _seriesSeasons.value = seasonsList
            cachedSeriesId = series.id
            cachedSeriesName = series.name
            cachedSeriesLogo = series.logoUrl
            cachedSeasons = seasonsList
            _isLoadingEpisodes.value = false
        }
    }

    fun closeSeriesDialog() {
        _selectedSeries.value = null
        _seriesSeasons.value = emptyList()
    }

    fun playEpisode(seriesName: String, episode: XtreamEpisode, streamUrl: String) {
        val parentSeriesId = _selectedSeries.value?.id ?: cachedSeriesId
        val parentLogo = _selectedSeries.value?.logoUrl ?: cachedSeriesLogo
        if (parentSeriesId > 0L) markAsWatched(parentSeriesId)

        // Mevcut sezondaki veya sonraki sezondaki sıradaki bölümü bul
        val flatEpisodes = cachedSeasons.flatMap { it.episodes }
        val currentIdx = flatEpisodes.indexOfFirst { it.episode.id == episode.id }
        val nextItem = if (currentIdx != -1 && currentIdx + 1 < flatEpisodes.size) {
            flatEpisodes[currentIdx + 1]
        } else null

        _nextEpisode.value = nextItem?.let {
            NextEpisodeInfo(
                seriesId = parentSeriesId,
                seriesName = seriesName,
                seriesLogo = parentLogo,
                episode = it.episode,
                streamUrl = it.streamUrl
            )
        }

        val epChannel = ChannelEntity(
            id = parentSeriesId,
            streamId = episode.id,
            name = "$seriesName - B${episode.episodeNum}: ${episode.title}",
            groupTitle = "Dizi",
            logoUrl = parentLogo,
            streamUrl = streamUrl,
            epgChannelId = null,
            contentType = "SERIES"
        )
        closeSeriesDialog()
        _currentChannel.value = epChannel
        _currentEpg.value = null
        playerManager.playStream(streamUrl)
        _isFullScreen.value = true
    }

    fun playNextEpisodeNow() {
        val next = _nextEpisode.value ?: return
        playEpisode(next.seriesName, next.episode, next.streamUrl)
    }

    fun switchChannelRelative(offset: Int) {
        val list = channels.value
        val current = _currentChannel.value ?: return
        if (list.isEmpty() || current.contentType != "LIVE") return
        val index = list.indexOfFirst { it.id == current.id }
        if (index != -1) {
            val nextIndex = (index + offset + list.size) % list.size
            val nextChannel = list[nextIndex]
            _currentChannel.value = nextChannel
            playerManager.playStream(nextChannel.streamUrl)
            loadEpgForChannel(nextChannel)
        }
    }

    private fun loadEpgForChannel(channel: ChannelEntity) {
        viewModelScope.launch {
            val epgId = channel.epgChannelId
            if (!epgId.isNullOrBlank()) {
                _currentEpg.value = dao.getCurrentProgram(epgId, System.currentTimeMillis())
            } else {
                _currentEpg.value = null
            }
        }
    }

    fun toggleFavorite(channel: ChannelEntity) {
        viewModelScope.launch {
            dao.updateFavorite(channel.id, !channel.isFavorite)
            if (_currentChannel.value?.id == channel.id) {
                _currentChannel.value = channel.copy(isFavorite = !channel.isFavorite)
            }
        }
    }

    fun setFullScreen(fullScreen: Boolean) {
        if (!fullScreen) {
            saveCurrentPlaybackProgress()
        }
        _isFullScreen.value = fullScreen
    }

    fun openSetupDialog(open: Boolean) {
        _showSetupDialog.value = open
    }

    fun refreshActivePlaylist() {
        val playlist = activePlaylist.value ?: return
        if (playlist.type == "XTREAM") {
            loginXtream(playlist.name, playlist.serverUrl, playlist.username, playlist.password)
        } else {
            loadM3u(playlist.name, playlist.serverUrl, playlist.epgUrl)
        }
    }

    fun loginXtream(name: String, url: String, user: String, pass: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _statusMessage.value = "Canlı TV, Filmler ve Diziler yükleniyor..."
            val result = repository.loginWithXtream(name, url, user, pass)
            result.onSuccess { count ->
                _statusMessage.value = "$count içerik yüklendi. EPG güncelleniyor..."
                _showSetupDialog.value = false
                val cleanUrl = url.trim().removeSuffix("/")
                repository.syncEpg("$cleanUrl/xmltv.php?username=${user.trim()}&password=${pass.trim()}")
                _statusMessage.value = null
            }.onFailure { err ->
                _statusMessage.value = "Hata: ${err.message}"
            }
            _isLoading.value = false
        }
    }

    fun loadM3u(name: String, m3uUrl: String, epgUrl: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _statusMessage.value = "M3U listesi indiriliyor..."
            val result = repository.loadM3uPlaylist(name, m3uUrl, epgUrl)
            result.onSuccess { count ->
                _statusMessage.value = "$count içerik yüklendi."
                _showSetupDialog.value = false
                if (epgUrl.isNotBlank()) {
                    repository.syncEpg(epgUrl)
                }
                _statusMessage.value = null
            }.onFailure { err ->
                _statusMessage.value = "Hata: ${err.message}"
            }
            _isLoading.value = false
        }
    }

    override fun onCleared() {
        saveCurrentPlaybackProgress()
        super.onCleared()
        playerManager.release()
    }
}
