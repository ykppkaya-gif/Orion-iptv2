package com.orion.iptv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.orion.iptv.data.IptvRepository
import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.EpgProgramEntity
import com.orion.iptv.data.local.OrionDatabase
import com.orion.iptv.player.OrionPlayerManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class OrionViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = OrionDatabase.getInstance(application).orionDao()
    private val repository = IptvRepository(dao)
    val playerManager = OrionPlayerManager(application)

    val activePlaylist = dao.getActivePlaylist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedGroup = MutableStateFlow("FAVORITES")
    val selectedGroup: StateFlow<String> = _selectedGroup

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val groups: StateFlow<List<String>> = dao.getVisibleGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val channels: StateFlow<List<ChannelEntity>> = combine(
        _selectedGroup,
        _searchQuery
    ) { group, query -> Pair(group, query) }
        .flatMapLatest { (group, query) ->
            when {
                query.isNotBlank() -> dao.searchChannels(query)
                group == "FAVORITES" -> dao.getFavoriteChannels()
                else -> dao.getChannelsByGroup(group)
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

    init {
        viewModelScope.launch {
            groups.collect { list ->
                if (list.isNotEmpty() && _selectedGroup.value == "FAVORITES") {
                    val favs = dao.getFavoriteChannels().first()
                    if (favs.isEmpty()) {
                        _selectedGroup.value = list.first()
                    }
                }
            }
        }
    }

    fun selectGroup(group: String) {
        _searchQuery.value = ""
        _selectedGroup.value = group
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun onChannelClicked(channel: ChannelEntity) {
        if (_currentChannel.value?.id == channel.id) {
            // Aynı kanala tekrar basıldıysa tam ekrana geç
            _isFullScreen.value = true
        } else {
            _currentChannel.value = channel
            playerManager.playStream(channel.streamUrl)
            loadEpgForChannel(channel)
        }
    }

    fun switchChannelRelative(offset: Int) {
        val list = channels.value
        val current = _currentChannel.value ?: return
        if (list.isEmpty()) return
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

    fun hideGroup(group: String) {
        viewModelScope.launch {
            dao.setGroupVisibility(group, true)
            if (_selectedGroup.value == group) {
                _selectedGroup.value = groups.value.firstOrNull { it != group } ?: "FAVORITES"
            }
        }
    }

    fun setFullScreen(fullScreen: Boolean) {
        _isFullScreen.value = fullScreen
    }

    fun openSetupDialog(open: Boolean) {
        _showSetupDialog.value = open
    }

    fun loginXtream(name: String, url: String, user: String, pass: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _statusMessage.value = "Xtream sunucusuna bağlanılıyor..."
            val result = repository.loginWithXtream(name, url, user, pass)
            result.onSuccess { count ->
                _statusMessage.value = "$count kanal yüklendi. EPG güncelleniyor..."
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
                _statusMessage.value = "$count kanal yüklendi."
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
        super.onCleared()
        playerManager.release()
    }
}
