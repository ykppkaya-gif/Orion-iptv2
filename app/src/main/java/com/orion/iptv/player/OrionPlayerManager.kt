package com.orion.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class MediaTrackOption(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean
)

@OptIn(UnstableApi::class)
class OrionPlayerManager(context: Context) {

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering

    private val _playerError = MutableStateFlow<String?>(null)
    val playerError: StateFlow<String?> = _playerError

    private val _audioTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
    val audioTracks: StateFlow<List<MediaTrackOption>> = _audioTracks

    private val _subtitleTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
    val subtitleTracks: StateFlow<List<MediaTrackOption>> = _subtitleTracks

    private var currentUrl: String? = null
    private var lastTracks: Tracks = Tracks.EMPTY
    private var retryCount = 0

    val exoPlayer: ExoPlayer

    init {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("IPTVSmartersPro")
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)
            .setAllowCrossProtocolRedirects(true)

        // Stick cihazlarda RAM taşmasını ve reseti önleyen dengeli tampon ayarı
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                4000,  // minBufferMs: 4 sn (hızlı kanal geçişi)
                20000, // maxBufferMs: 20 sn (düşük RAM tüketimi)
                1500,  // bufferForPlaybackMs: 1.5 sn dolunca başlat
                3000   // bufferForPlaybackAfterRebufferMs: 3 sn
            )
            .setTargetBufferBytes(16 * 1024 * 1024) // Maksimum 16 MB video tamponu (Stick resetini önler)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        // Donanım dekoderini önceliklendir, sadece ses kodekleri (AC3/EAC3) için FFmpeg kullan
        val renderersFactory = NextRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setPreferredAudioLanguages("tur", "tr", "eng", "en")
                .setPreferredTextLanguages("tur", "tr")
                .setMaxVideoSize(1920, 1080) // 4K/oversize yayınlarda Stick GPU kilitlemesini önler
                .setForceHighestSupportedBitrate(false)
                .build()
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        exoPlayer = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .build()
            .apply {
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                playWhenReady = true
                volume = 1.0f
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        _isBuffering.value = playbackState == Player.STATE_BUFFERING
                        if (playbackState == Player.STATE_READY) {
                            _playerError.value = null
                            retryCount = 0
                        }
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        lastTracks = tracks
                        updateTrackLists(tracks)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (retryCount < 3) {
                            retryCount++
                            _playerError.value = "Yayın yenileniyor ($retryCount/3)..."
                            currentUrl?.let {
                                prepare()
                                play()
                            }
                        } else {
                            _playerError.value = "Yayın açılamadı (${error.errorCodeName})"
                        }
                    }
                })
            }
    }

    private fun updateTrackLists(tracks: Tracks) {
        val audios = mutableListOf<MediaTrackOption>()
        val subs = mutableListOf<MediaTrackOption>()

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (trackIdx in 0 until group.length) {
                        val format = group.getTrackFormat(trackIdx)
                        val lang = format.language?.uppercase() ?: "Bilinmeyen"
                        val labelPart = format.label ?: ""
                        val codec = format.sampleMimeType?.substringAfter("/")?.uppercase() ?: ""
                        val channels = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                        val title = listOf(lang, labelPart, codec, channels)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        audios.add(
                            MediaTrackOption(
                                id = "A-$groupIdx-$trackIdx",
                                label = title.ifBlank { "Ses İzi ${audios.size + 1}" },
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                isSelected = group.isTrackSelected(trackIdx)
                            )
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (trackIdx in 0 until group.length) {
                        val format = group.getTrackFormat(trackIdx)
                        val lang = format.language?.uppercase() ?: "Bilinmeyen"
                        val labelPart = format.label ?: ""
                        val title = listOf(lang, labelPart)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        subs.add(
                            MediaTrackOption(
                                id = "S-$groupIdx-$trackIdx",
                                label = title.ifBlank { "Altyazı ${subs.size + 1}" },
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                isSelected = group.isTrackSelected(trackIdx)
                            )
                        )
                    }
                }
            }
        }
        _audioTracks.value = audios
        _subtitleTracks.value = subs
    }

    fun selectAudioTrack(option: MediaTrackOption) {
        val groups = lastTracks.groups
        if (option.groupIndex in groups.indices) {
            val targetGroup = groups[option.groupIndex].mediaTrackGroup
            val override = TrackSelectionOverride(targetGroup, option.trackIndex)
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(override)
                .build()
        }
    }

    fun selectSubtitleTrack(option: MediaTrackOption?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val groups = lastTracks.groups
            if (option.groupIndex in groups.indices) {
                val targetGroup = groups[option.groupIndex].mediaTrackGroup
                val override = TrackSelectionOverride(targetGroup, option.trackIndex)
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                builder.setOverrideForType(override)
            }
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun playStream(url: String) {
        if (url.isBlank()) return
        // Önceki yayının tamponunu ve donanım dekoderini temizle (Stick resetini önler)
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        currentUrl = url
        retryCount = 0
        _playerError.value = null
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()

        val mediaItem = MediaItem.fromUri(url)
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun release() {
        exoPlayer.release()
    }
}
