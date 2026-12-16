package com.orion.iptv.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.orion.iptv.data.EpisodeWithUrl
import com.orion.iptv.data.IptvRepository
import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.EpgProgramEntity
import com.orion.iptv.data.local.OrionDatabase
import com.orion.iptv.data.local.PlaylistEntity
import com.orion.iptv.data.remote.XtreamEpisode
import com.orion.iptv.player.OrionPlayerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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

private data class ParsedM3uEpisode(
    val baseSeriesName: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class OrionViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = OrionDatabase.getInstance(application).orionDao()
    private val repository = IptvRepository(dao)
    val playerManager = OrionPlayerManager(application)

    private val prefs = application.getSharedPreferences("orion_account_prefs", Context.MODE_PRIVATE)

    private fun loadSavedPlaylistFromPrefs(): PlaylistEntity? {
        val type = prefs.getString("type", null) ?: return null
        val serverUrl = prefs.getString("serverUrl", "") ?: ""
        if (serverUrl.isBlank()) return null
        return PlaylistEntity(
            id = 1,
            name = prefs.getString("name", "Orion TV") ?: "Orion TV",
            type = type,
            serverUrl = serverUrl,
            username = prefs.getString("username", "") ?: "",
            password = prefs.getString("password", "") ?: "",
            epgUrl = prefs.getString("epgUrl", "") ?: "",
            expDate = prefs.getString("expDate", "") ?: "",
            maxConnections = prefs.getString("maxConnections", "") ?: ""
        )
    }

    private fun savePlaylistToPrefs(
        name: String,
        type: String,
        serverUrl: String,
        username: String = "",
        password: String = "",
        epgUrl: String = ""
    ) {
        prefs.edit()
            .putString("name", name)
            .putString("type", type)
            .putString("serverUrl", serverUrl)
            .putString("username", username)
            .putString("password", password)
            .putString("epgUrl", epgUrl)
            .apply()
    }

    val activePlaylist: StateFlow<PlaylistEntity?> = dao.getActivePlaylist()
        .map { dbPlaylist ->
            if (dbPlaylist != null) {
                prefs.edit()
                    .putString("name", dbPlaylist.name)
                    .putString("type", dbPlaylist.type)
                    .putString("serverUrl", dbPlaylist.serverUrl)
                    .putString("username", dbPlaylist.username)
                    .putString("password", dbPlaylist.password)
                    .putString("epgUrl", dbPlaylist.epgUrl)
                    .putString("expDate", dbPlaylist.expDate)
                    .putString("maxConnections", dbPlaylist.maxConnections)
                    .apply()
                dbPlaylist
            } else {
                loadSavedPlaylistFromPrefs()
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, loadSavedPlaylistFromPrefs())

    private val _contentType = MutableStateFlow("LIVE")
    val contentType: StateFlow<String> = _contentType

    private val _selectedGroup = MutableStateFlow("FAVORITES")
    val selectedGroup: StateFlow<String> = _selectedGroup

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val m3uGroupedEpisodes = ConcurrentHashMap<String, List<ChannelEntity>>()

    private val seRegex = Regex("""(?i)(.*?)(?:[\s\-_.:|]+)?\bS(\d{1,2})\s*[-_.]?\s*E(\d{1,3})\b(.*)$""")
    private val xRegex = Regex("""(?i)(.*?)(?:[\s\-_.:|]+)?\b(\d{1,2})x(\d{1,3})\b(.*)$""")
    private val trSezonRegex = Regex("""(?i)(.*?)(?:[\s\-_.:|]+)?(\d{1,2})\.\s*Sezon\s*(\d{1,3})\.\s*Bölüm(.*)$""")
    private val bolumOnlyRegex = Regex("""(?i)(.*?)(?:[\s\-_.:|]+)?(?:Bölüm|Episode|Ep\.?|B)\s*(\d{1,3})\b(.*)$""")

    private fun parseEpisodeMetadata(rawName: String): ParsedM3uEpisode {
        val trimmed = rawName.trim()

        seRegex.find(trimmed)?.let { m ->
            val base = m.groupValues[1].trim().trimEnd('-', '_', ':', '|', '.')
            val season = m.groupValues[2].toIntOrNull() ?: 1
            val ep = m.groupValues[3].toIntOrNull() ?: 1
            val extra = m.groupValues[4].trim().trimStart('-', '_', ':', '|', '.')
            return ParsedM3uEpisode(
                baseSeriesName = base.ifBlank { trimmed },
                seasonNumber = season,
                episodeNumber = ep,
                episodeTitle = extra.ifBlank { "$ep. Bölüm" }
            )
        }

        xRegex.find(trimmed)?.let { m ->
            val base = m.groupValues[1].trim().trimEnd('-', '_', ':', '|', '.')
            val season = m.groupValues[2].toIntOrNull() ?: 1
            val ep = m.groupValues[3].toIntOrNull() ?: 1
            val extra = m.groupValues[4].trim().trimStart('-', '_', ':', '|', '.')
            return ParsedM3uEpisode(
                baseSeriesName = base.ifBlank { trimmed },
                seasonNumber = season,
                episodeNumber = ep,
                episodeTitle = extra.ifBlank { "$ep. Bölüm" }
            )
        }

        trSezonRegex.find(trimmed)?.let { m ->
            val base = m.groupValues[1].trim().trimEnd('-', '_', ':', '|', '.')
            val season = m.groupValues[2].toIntOrNull() ?: 1
            val ep = m.groupValues[3].toIntOrNull() ?: 1
            val extra = m.groupValues[4].trim().trimStart('-', '_', ':', '|', '.')
            return ParsedM3uEpisode(
                baseSeriesName = base.ifBlank { trimmed },
                seasonNumber = season,
                episodeNumber = ep,
                episodeTitle = extra.ifBlank { "$ep. Bölüm" }
            )
        }

        bolumOnlyRegex.find(trimmed)?.let { m ->
            val base = m.groupValues[1].trim().trimEnd('-', '_', ':', '|', '.')
            val ep = m.groupValues[2].toIntOrNull() ?: 1
            val extra = m.groupValues[3].trim().trimStart('-', '_', ':', '|', '.')
            return ParsedM3uEpisode(
                baseSeriesName = base.ifBlank { trimmed },
                seasonNumber = 1,
                episodeNumber = ep,
                episodeTitle = extra.ifBlank { "$ep. Bölüm" }
            )
        }

        return ParsedM3uEpisode(
            baseSeriesName = trimmed,
            seasonNumber = 1,
            episodeNumber = 1,
            episodeTitle = trimmed
        )
    }

    private fun groupM3uSeriesList(rawList: List<ChannelEntity>): List<ChannelEntity> {
        if (rawList.isEmpty()) return emptyList()
        if (rawList.all { it.streamUrl.isBlank() }) return rawList

        val groupedMap = LinkedHashMap<String, MutableList<ChannelEntity>>()
        for (item in rawList) {
            if (item.streamUrl.isBlank()) {
                groupedMap.getOrPut("XTREAM_${item.id}") { mutableListOf() }.add(item)
            } else {
                val meta = parseEpisodeMetadata(item.name)
                val key = meta.baseSeriesName.lowercase(Locale.ROOT)
                groupedMap.getOrPut(key) { mutableListOf() }.add(item)
            }
        }

        val result = ArrayList<ChannelEntity>(groupedMap.size)
        for ((key, items) in groupedMap) {
            val first = items.first()
            if (first.streamUrl.isBlank()) {
                result.add(first)
            } else {
                val meta = parseEpisodeMetadata(first.name)
                m3uGroupedEpisodes[key] = items
                result.add(
                    first.copy(
                        name = meta.baseSeriesName,
                        isFavorite = items.any { it.isFavorite },
                        lastWatched = items.maxOf { it.lastWatched },
                        savedPosition = 0L
                    )
                )
            }
        }
        return result
    }

    val groups: StateFlow<List<String>> = _contentType
        .flatMapLatest { type -> dao.getVisibleGroupsByType(type) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val debouncedSearchQuery: Flow<String> = _searchQuery
        .debounce { if (it.isBlank()) 0L else 250L }
        .distinctUntilChanged()

    val channels: StateFlow<List<ChannelEntity>> = combine(
        _contentType,
        _selectedGroup,
        debouncedSearchQuery
    ) { type, group, query -> Triple(type, group, query) }
        .distinctUntilChanged()
        .flatMapLatest { (type, group, query) ->
            val flow = when {
                query.isNotBlank() -> dao.searchChannelsByType(type, query)
                group == "FAVORITES" -> dao.getFavoriteChannelsByType(type)
                group == "RECENT" -> dao.getRecentlyWatchedByType(type)
                group == "NEW" -> dao.getNewlyAddedByType(type)
                else -> dao.getChannelsByTypeAndGroup(type, group)
            }
            flow.map { list ->
                if (type == "SERIES") groupM3uSeriesList(list) else list
            }
        }
        .flowOn(Dispatchers.Default)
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
                    val favs = withContext(Dispatchers.IO) {
                        dao.getFavoriteChannelsByType(_contentType.value).first()
                    }
                    if (favs.isEmpty()) {
                        _selectedGroup.value = list.first()
                    }
                }
            }
        }

        viewModelScope.launch {
            val saved = loadSavedPlaylistFromPrefs()
            if (saved != null) {
                val existingGroups = withContext(Dispatchers.IO) {
                    dao.getVisibleGroupsByType("LIVE").first()
                }
                if (existingGroups.isEmpty()) {
                    if (saved.type == "XTREAM") {
                        loginXtream(saved.name, saved.serverUrl, saved.username, saved.password)
                    } else {
                        loadM3u(saved.name, saved.serverUrl, saved.epgUrl)
                    }
                }
            }
        }
    }

    fun selectContentType(type: String) {
        if (_contentType.value == type) return
        _searchQuery.value = ""
        _selectedGroup.value = "FAVORITES"
        _contentType.value = type
    }

    fun selectGroup(group: String) {
        if (_selectedGroup.value == group && _searchQuery.value.isBlank()) return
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
                openSeriesDialog(channel)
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
                val savedPos = withContext(Dispatchers.IO) {
                    dao.getSavedPosition(channel.id) ?: channel.savedPosition
                }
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
            viewModelScope.launch(Dispatchers.IO) {
                dao.updatePlaybackProgress(channel.id, positionToSave, System.currentTimeMillis())
            }
        }
    }

    private fun markAsWatched(channelId: Long) {
        if (channelId <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateLastWatched(channelId, System.currentTimeMillis())
        }
    }

    private fun openSeriesDialog(series: ChannelEntity) {
        _selectedSeries.value = series
        _seriesSeasons.value = emptyList()
        _isLoadingEpisodes.value = true
        viewModelScope.launch {
            val seasonsList: List<SeasonGroup> = withContext(Dispatchers.Default) {
                if (series.streamUrl.isBlank()) {
                    val map = repository.getSeriesEpisodes(series.streamId)
                    map.map { (season, eps) ->
                        SeasonGroup(seasonNumber = season, episodes = eps)
                    }
                } else {
                    val key = series.name.lowercase(Locale.ROOT)
                    val episodesRaw = m3uGroupedEpisodes[key]
                        ?: withContext(Dispatchers.IO) {
                            dao.searchChannelsByType("SERIES", series.name).first()
                        }

                    val bySeason = linkedMapOf<Int, MutableList<EpisodeWithUrl>>()
                    for (epEntity in episodesRaw) {
                        val meta = parseEpisodeMetadata(epEntity.name)
                        if (!meta.baseSeriesName.equals(series.name, ignoreCase = true) && episodesRaw.size > 1) {
                            continue
                        }
                        val xtreamEp = XtreamEpisode(
                            id = epEntity.id.toString(),
                            episodeNum = meta.episodeNumber,
                            title = meta.episodeTitle,
                            containerExtension = "mp4"
                        )
                        bySeason.getOrPut(meta.seasonNumber) { mutableListOf() }
                            .add(EpisodeWithUrl(xtreamEp, epEntity.streamUrl))
                    }

                    bySeason.toSortedMap().map { (seasonNum, epList) ->
                        SeasonGroup(
                            seasonNumber = seasonNum.toString(),
                            episodes = epList.sortedBy { it.episode.episodeNum }
                        )
                    }
                }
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
        val targetEntityId = episode.id.toLongOrNull() ?: parentSeriesId
        if (targetEntityId > 0L) markAsWatched(targetEntityId)

        val flatEpisodes = cachedSeasons.flatMap { it.episodes }
        val currentIdx = flatEpisodes.indexOfFirst { it.episode.id == episode.id || it.streamUrl == streamUrl }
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
            id = targetEntityId,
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
                _currentEpg.value = withContext(Dispatchers.IO) {
                    dao.getCurrentProgram(epgId, System.currentTimeMillis())
                }
            } else {
                _currentEpg.value = null
            }
        }
    }

    fun toggleFavorite(channel: ChannelEntity) {
        viewModelScope.launch(Dispatchers.IO) {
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
        val playlist = activePlaylist.value ?: loadSavedPlaylistFromPrefs() ?: return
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
            val result = withContext(Dispatchers.IO) {
                repository.loginWithXtream(name, url, user, pass)
            }
            result.onSuccess { count ->
                savePlaylistToPrefs(
                    name = name,
                    type = "XTREAM",
                    serverUrl = url.trim(),
                    username = user.trim(),
                    password = pass.trim()
                )
                _statusMessage.value = "$count içerik yüklendi. EPG güncelleniyor..."
                _showSetupDialog.value = false
                val cleanUrl = url.trim().removeSuffix("/")
                withContext(Dispatchers.IO) {
                    repository.syncEpg("$cleanUrl/xmltv.php?username=${user.trim()}&password=${pass.trim()}")
                }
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
            val result = withContext(Dispatchers.IO) {
                repository.loadM3uPlaylist(name, m3uUrl, epgUrl)
            }
            result.onSuccess { count ->
                savePlaylistToPrefs(
                    name = name,
                    type = "M3U",
                    serverUrl = m3uUrl.trim(),
                    epgUrl = epgUrl.trim()
                )
                _statusMessage.value = "$count içerik yüklendi."
                _showSetupDialog.value = false
                if (epgUrl.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        repository.syncEpg(epgUrl)
                    }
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
