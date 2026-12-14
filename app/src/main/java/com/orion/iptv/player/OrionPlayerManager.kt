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

data class AudioTrackOption(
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

    private val _audioTracks = MutableStateFlow<List<AudioTrackOption>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrackOption>> = _audioTracks

    private var currentUrl: String? = null
    private var lastTracks: Tracks = Tracks.EMPTY

    val exoPlayer: ExoPlayer

    init {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("OrionIPTV/1.0 (Android TV)")
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(20000)
            .setAllowCrossProtocolRedirects(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                3000,
                30000,
                1500,
                3000
            )
            .build()

        // 4K VOD filmlerdeki EAC3, AC3, DTS, TrueHD sesleri yazılımsal FFmpeg ile öncelikli çöz
        val renderersFactory = NextRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setPreferredAudioLanguages("tur", "tr", "eng", "en")
                .setExceedAudioConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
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
                        }
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        lastTracks = tracks
                        updateAudioTrackList(tracks)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        _playerError.value = "Yayın hatası (${error.errorCodeName}) - Yeniden bağlanılıyor..."
                        currentUrl?.let {
                            prepare()
                            play()
                        }
                    }
                })
            }
    }

    private fun updateAudioTrackList(tracks: Tracks) {
        val list = mutableListOf<AudioTrackOption>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (trackIdx in 0 until group.length) {
                    val format = group.getTrackFormat(trackIdx)
                    val lang = format.language?.uppercase() ?: "Bilinmeyen"
                    val labelPart = format.label ?: ""
                    val codec = format.sampleMimeType?.substringAfter("/")?.uppercase() ?: ""
                    val channels = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                    val title = listOf(lang, labelPart, codec, channels)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    list.add(
                        AudioTrackOption(
                            id = "$groupIdx-$trackIdx",
                            label = title.ifBlank { "Ses İzi ${list.size + 1}" },
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            isSelected = group.isTrackSelected(trackIdx)
                        )
                    )
                }
            }
        }
        _audioTracks.value = list
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val audioGroups = lastTracks.groups
        if (option.groupIndex in audioGroups.indices) {
            val targetGroup = audioGroups[option.groupIndex].mediaTrackGroup
            val override = TrackSelectionOverride(targetGroup, option.trackIndex)
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(override)
                .build()
        }
    }

    fun playStream(url: String) {
        if (url.isBlank()) return
        currentUrl = url
        _playerError.value = null
        _audioTracks.value = emptyList()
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
