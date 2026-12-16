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
class OrionPlayerManager(private val context: Context) {

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering

    private val _playerError = MutableStateFlow<String?>(null)
    val playerError: StateFlow<String?> = _playerError

    private val _audioTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
    val audioTracks: StateFlow<List<MediaTrackOption>> = _audioTracks

    private val _subtitleTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
    val subtitleTracks: StateFlow<List<MediaTrackOption>> = _subtitleTracks

    private val _useSoftwareDecoder = MutableStateFlow(false)
    val useSoftwareDecoder: StateFlow<Boolean> = _useSoftwareDecoder

    private var currentUrl: String? = null
    private var lastTracks: Tracks = Tracks.EMPTY
    private var retryCount = 0

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("VLC/3.0.18 LibVLC/3.0.18")
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(15_000)
        .setAllowCrossProtocolRedirects(true)

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            12_000, // minBufferMs
            35_000, // maxBufferMs
            1_500,  // bufferForPlaybackMs
            3_000   // bufferForPlaybackAfterRebufferMs
        )
        .setTargetBufferBytes(32 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    private val trackSelector = DefaultTrackSelector(context).apply {
        parameters = buildUponParameters()
            .setPreferredAudioLanguages("tur", "tr", "eng", "en")
            .setPreferredTextLanguages("tur", "tr")
            .setExceedVideoConstraintsIfNecessary(true)
            .setExceedAudioConstraintsIfNecessary(true)
            .setExceedRendererCapabilitiesIfNecessary(true)
            .setForceHighestSupportedBitrate(false)
            .build()
    }

    var exoPlayer: ExoPlayer = buildExoPlayer(useSw = false)
        private set

    private fun buildExoPlayer(useSw: Boolean): ExoPlayer {
        val renderersFactory = if (useSw) {
            // Saf Yazılım Modu (CPU)
            NextRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true)
        } else {
            // HİBRİT HW+ MODU: Video Donanım (MediaCodec), Ses FFmpeg (AC3/EAC3/DTS)
            NextRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true)
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                playWhenReady = true
                volume = 1.0f
                addListener(createPlayerListener())
            }
    }

    private fun createPlayerListener() = object : Player.Listener {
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
            val url = currentUrl
            // Donanım dekoderi kilitlendiyse (DECODER_INIT_FAILED) otomatik olarak SW yedeğine veya alternatif akışa geç
            if (error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED && !_useSoftwareDecoder.value) {
                _playerError.value = "Donanım çözücü uyumsuz, alternatif çözücüye geçiliyor..."
                toggleDecoderMode()
                return
            }

            if (retryCount < 3 && !url.isNullOrBlank()) {
                retryCount++
                val fallbackUrl = when {
                    retryCount == 1 && url.endsWith(".ts", ignoreCase = true) ->
                        url.dropLast(3) + ".m3u8"
                    retryCount == 1 && url.endsWith(".m3u8", ignoreCase = true) ->
                        url.dropLast(5) + ".ts"
                    else -> url
                }
                _playerError.value = "Yayın yenileniyor ($retryCount/3)..."
                exoPlayer.setMediaItem(MediaItem.fromUri(fallbackUrl))
                exoPlayer.prepare()
                exoPlayer.play()
            } else {
                _playerError.value = "Yayın açılamadı (${error.errorCodeName})"
            }
        }
    }

    fun toggleDecoderMode() {
        val nextSw = !_useSoftwareDecoder.value
        _useSoftwareDecoder.value = nextSw
        val urlToResume = currentUrl
        val posToResume = if (exoPlayer.isCurrentMediaItemLive) 0L else exoPlayer.currentPosition

        exoPlayer.stop()
        exoPlayer.release()
        exoPlayer = buildExoPlayer(useSw = nextSw)

        if (!urlToResume.isNullOrBlank()) {
            exoPlayer.setMediaItem(MediaItem.fromUri(urlToResume))
            if (posToResume > 0L) {
                exoPlayer.seekTo(posToResume)
            }
            exoPlayer.prepare()
            exoPlayer.play()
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
        // Önceki kanalın donanım dekoder oturumunu temizle (DECODER_INIT_FAILED önlemi)
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        // Yeni kanal her zaman hızlı donanım (HW+) modunda başlasın
        if (_useSoftwareDecoder.value) {
            _useSoftwareDecoder.value = false
            exoPlayer.release()
            exoPlayer = buildExoPlayer(useSw = false)
        }

        currentUrl = url
        retryCount = 0
        _playerError.value = null
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()

        exoPlayer.setMediaItem(MediaItem.fromUri(url))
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
