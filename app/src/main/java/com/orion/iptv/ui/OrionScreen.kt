package com.orion.iptv.ui

import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.PlaylistEntity
import com.orion.iptv.data.remote.XtreamEpisode
import com.orion.iptv.update.ReleaseInfo
import com.orion.iptv.update.UpdateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@Composable
fun OrionMainScreen(viewModel: OrionViewModel) {
    val activePlaylist by viewModel.activePlaylist.collectAsState()
    val contentType by viewModel.contentType.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val selectedGroup by viewModel.selectedGroup.collectAsState()
    val channels by viewModel.channels.collectAsState()
    val currentChannel by viewModel.currentChannel.collectAsState()
    val currentEpg by viewModel.currentEpg.collectAsState()
    val isFullScreen by viewModel.isFullScreen.collectAsState()
    val showSetupDialog by viewModel.showSetupDialog.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val isBuffering by viewModel.playerManager.isBuffering.collectAsState()
    val playerError by viewModel.playerManager.playerError.collectAsState()
    val audioTracks by viewModel.playerManager.audioTracks.collectAsState()
    val subtitleTracks by viewModel.playerManager.subtitleTracks.collectAsState()
    val useSoftwareDecoder by viewModel.playerManager.useSoftwareDecoder.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    val selectedSeries by viewModel.selectedSeries.collectAsState()
    val seriesSeasons by viewModel.seriesSeasons.collectAsState()
    val isLoadingEpisodes by viewModel.isLoadingEpisodes.collectAsState()
    val nextEpisode by viewModel.nextEpisode.collectAsState()

    // Ulusal kategorisini her zaman en üste al (Favorilerin hemen altına)
    val sortedGroups = remember(groups) {
        groups.sortedWith(
            compareByDescending<String> {
                it.contains("ULUSAL", ignoreCase = true)
            }
        )
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    // Otomatik OTA Güncelleme Durumları (İlk açılışta kontrol edilir)
    var availableUpdate by remember { mutableStateOf<ReleaseInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var updateError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val currentCode = try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (_: Exception) {
            1
        }
        availableUpdate = UpdateManager.checkForUpdate(currentCode)
    }

    var showOsd by remember { mutableStateOf(true) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var osdTrigger by remember { mutableIntStateOf(0) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    var showTvSearchBar by remember { mutableStateOf(false) }

    val fullScreenFocus = remember { FocusRequester() }
    val osdFirstButtonFocus = remember { FocusRequester() }
    val drawerListFocus = remember { FocusRequester() }
    val drawerListState = rememberLazyListState()
    val channelListFocus = remember { FocusRequester() }
    val channelListState = rememberLazyListState()
    var isAnyOsdControlFocused by remember { mutableStateOf(false) }

    var resizeModeIndex by remember { mutableIntStateOf(0) }

    val currentResizeMode = when (resizeModeIndex) {
        0 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }
    val resizeModeLabel = when (resizeModeIndex) {
        0 -> "Sığdır"
        1 -> "Doldur"
        else -> "Esnet"
    }

    LaunchedEffect(currentChannel, isFullScreen) {
        if (isFullScreen) {
            showOsd = true
            showChannelDrawer = false
            osdTrigger++
            val player = viewModel.playerManager.exoPlayer
            player.playWhenReady = true
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                player.prepare()
            }
            player.play()
        } else {
            showChannelDrawer = false
            // Menüde hızlı gezerken donmaması için 700ms bekle,
            // kullanıcı kanalın üstünde durursa küçük canlı önizleme başlasın
            if (currentChannel != null && currentChannel?.contentType == "LIVE") {
                delay(700L)
                val player = viewModel.playerManager.exoPlayer
                player.playWhenReady = true
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    player.prepare()
                }
                player.play()
            } else {
                viewModel.playerManager.exoPlayer.pause()
            }
        }
    }

    LaunchedEffect(isFullScreen, showOsd, showChannelDrawer) {
        if (isFullScreen && showChannelDrawer) {
            val currentIndex = channels.indexOfFirst { it.id == currentChannel?.id }
            if (currentIndex >= 0) {
                drawerListState.scrollToItem(currentIndex)
            }
            delay(40)
            try {
                drawerListFocus.requestFocus()
            } catch (_: Exception) {
            }
        } else if (isFullScreen && showOsd && !showChannelDrawer) {
            delay(40)
            try {
                osdFirstButtonFocus.requestFocus()
            } catch (_: Exception) {
            }
        } else if (isFullScreen) {
            // Menü ve çekmece kapalıyken odağı tam ekran katmanına geri ver
            isAnyOsdControlFocused = false
            delay(20)
            try {
                fullScreenFocus.requestFocus()
            } catch (_: Exception) {
            }
        } else {
            // Tam ekrandan ana menüye dönüldüğünde odağı en soldaki "Ara" ikonuna değil,
            // doğrudan o an izlenen kanalın satırına ver
            isAnyOsdControlFocused = false
            if (contentType == "LIVE" && channels.isNotEmpty()) {
                val currentIndex = channels.indexOfFirst { it.id == currentChannel?.id }.coerceAtLeast(0)
                channelListState.scrollToItem(currentIndex)
                delay(60)
                try {
                    channelListFocus.requestFocus()
                } catch (_: Exception) {
                }
            }
        }
    }

    LaunchedEffect(currentChannel, isFullScreen) {
        while (currentChannel != null && currentChannel?.contentType != "LIVE") {
            delay(5000)
            viewModel.saveCurrentPlaybackProgress()
        }
    }

    // Kontrol paneli 6 saniye boyunca etkileşim olmazsa otomatik gizlenir
    LaunchedEffect(isFullScreen, showOsd, showChannelDrawer, osdTrigger, showAudioDialog, showSubtitleDialog, currentChannel?.id) {
        if (isFullScreen && showOsd && !showChannelDrawer && !showAudioDialog && !showSubtitleDialog) {
            delay(6000L)
            showOsd = false
        }
    }

    BackHandler(enabled = true) {
        when {
            availableUpdate != null && !isDownloadingUpdate -> availableUpdate = null
            showAudioDialog -> showAudioDialog = false
            showSubtitleDialog -> showSubtitleDialog = false
            showChannelDrawer -> showChannelDrawer = false
            selectedSeries != null -> viewModel.closeSeriesDialog()
            showSetupDialog && activePlaylist != null -> viewModel.openSetupDialog(false)
            isFullScreen -> viewModel.setFullScreen(false)
            showTvSearchBar -> {
                showTvSearchBar = false
                viewModel.updateSearchQuery("")
            }
            searchQuery.isNotBlank() -> viewModel.updateSearchQuery("")
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressTime < 2000L) {
                    viewModel.saveCurrentPlaybackProgress()
                    viewModel.playerManager.exoPlayer.stop()
                    (context as? Activity)?.finish()
                } else {
                    lastBackPressTime = now
                    Toast.makeText(
                        context,
                        "Çıkmak için tekrar geri tuşuna basın",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
            .focusRequester(fullScreenFocus)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (isFullScreen && availableUpdate == null && !showAudioDialog && !showSubtitleDialog && keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    // Basılı tutma / çift tetiklenmeyi tüm yön tuşlarında engelle
                    if (keyEvent.nativeKeyEvent.repeatCount > 0) {
                        return@onPreviewKeyEvent true
                    }
                    val isVod = currentChannel?.contentType != "LIVE"
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (!isVod) {
                                if (showOsd && isAnyOsdControlFocused) {
                                    osdTrigger++
                                    false
                                } else {
                                    viewModel.setFullScreen(false)
                                    true
                                }
                            } else if (showOsd && isAnyOsdControlFocused) {
                                osdTrigger++
                                false
                            } else {
                                val pos = (viewModel.playerManager.exoPlayer.currentPosition - 15000L).coerceAtLeast(0L)
                                viewModel.playerManager.exoPlayer.seekTo(pos)
                                viewModel.saveCurrentPlaybackProgress()
                                showOsd = true
                                osdTrigger++
                                true
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (!isVod) {
                                if (showChannelDrawer) {
                                    showChannelDrawer = false
                                    osdTrigger++
                                    true
                                } else {
                                    // Alt panel açık veya kapalı fark etmeksizin Sağ tuş -> Anında Kanal Listesi
                                    showOsd = false
                                    isAnyOsdControlFocused = false
                                    showChannelDrawer = true
                                    true
                                }
                            } else if (showOsd && isAnyOsdControlFocused) {
                                osdTrigger++
                                false
                            } else if (isVod) {
                                val pos = viewModel.playerManager.exoPlayer.currentPosition + 15000L
                                viewModel.playerManager.exoPlayer.seekTo(pos)
                                viewModel.saveCurrentPlaybackProgress()
                                showOsd = true
                                osdTrigger++
                                true
                            } else {
                                showOsd = true
                                osdTrigger++
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (showChannelDrawer) {
                                false
                            } else if (!showOsd) {
                                if (!isVod) {
                                    viewModel.switchChannelRelative(-1)
                                }
                                showOsd = true
                                osdTrigger++
                                true
                            } else if (isAnyOsdControlFocused) {
                                osdTrigger++
                                false
                            } else if (!isVod) {
                                viewModel.switchChannelRelative(-1)
                                osdTrigger++
                                true
                            } else {
                                osdTrigger++
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (showChannelDrawer) {
                                false
                            } else if (!showOsd) {
                                if (!isVod) {
                                    viewModel.switchChannelRelative(1)
                                }
                                showOsd = true
                                osdTrigger++
                                true
                            } else if (isAnyOsdControlFocused) {
                                osdTrigger++
                                false
                            } else if (!isVod) {
                                viewModel.switchChannelRelative(1)
                                osdTrigger++
                                true
                            } else {
                                osdTrigger++
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (showChannelDrawer) {
                                false
                            } else if (!showOsd) {
                                showOsd = true
                                osdTrigger++
                                true
                            } else if (isAnyOsdControlFocused) {
                                osdTrigger++
                                false
                            } else if (isVod) {
                                viewModel.playerManager.togglePlayPause()
                                viewModel.saveCurrentPlaybackProgress()
                                osdTrigger++
                                true
                            } else {
                                showOsd = false
                                true
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
    ) {
        if (isFullScreen) {
            val player = viewModel.playerManager.exoPlayer
            var showNextEpisodeCard by remember(currentChannel) { mutableStateOf(false) }
            var autoNextCountdown by remember(currentChannel) { mutableIntStateOf(8) }

            DisposableEffect(player, currentChannel, nextEpisode, useSoftwareDecoder) {
                val listener = object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED &&
                            currentChannel?.contentType == "SERIES" &&
                            nextEpisode != null
                        ) {
                            showNextEpisodeCard = true
                        }
                    }
                }
                player.addListener(listener)
                onDispose { player.removeListener(listener) }
            }

            LaunchedEffect(currentChannel, nextEpisode) {
                showNextEpisodeCard = false
                autoNextCountdown = 8
                while (currentChannel?.contentType == "SERIES" && nextEpisode != null) {
                    val dur = player.duration
                    val pos = player.currentPosition
                    if (dur > 30000L && pos > 10000L && pos >= dur - 15000L) {
                        showNextEpisodeCard = true
                    }
                    if (showNextEpisodeCard) {
                        while (autoNextCountdown > 0 && showNextEpisodeCard) {
                            delay(1000)
                            autoNextCountdown--
                        }
                        if (showNextEpisodeCard && autoNextCountdown <= 0) {
                            viewModel.playNextEpisodeNow()
                        }
                        break
                    }
                    delay(1000)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                VideoSurface(
                    viewModel = viewModel,
                    resizeMode = currentResizeMode,
                    decoderState = useSoftwareDecoder
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (showChannelDrawer) {
                                showChannelDrawer = false
                            } else {
                                showOsd = !showOsd
                                if (showOsd) osdTrigger++
                            }
                        }
                )

                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color(0xFF38BDF8)
                    )
                }

                if (showChannelDrawer && currentChannel?.contentType == "LIVE") {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(330.dp)
                            .fillMaxHeight()
                            .background(Color(0xF20B1120))
                            .border(BorderStroke(1.dp, Color(0xFF1E293B)))
                            .padding(12.dp)
                            .focusGroup()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = "$selectedGroup (${channels.size})",
                                color = Color(0xFF38BDF8),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Sağ: Kapat",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }

                        LazyColumn(
                            state = drawerListState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = channels,
                                key = { it.id },
                                contentType = { "drawer_channel" }
                            ) { channel ->
                                val isCurrent = currentChannel?.id == channel.id
                                val isFirstWhenNone = currentChannel == null && channels.firstOrNull()?.id == channel.id
                                var rowFocused by remember { mutableStateOf(false) }
                                val itemModifier = if (isCurrent || isFirstWhenNone) {
                                    Modifier.focusRequester(drawerListFocus)
                                } else {
                                    Modifier
                                }
                                val logoRequest = remember(channel.logoUrl) {
                                    ImageRequest.Builder(context)
                                        .data(channel.logoUrl)
                                        .size(48, 48)
                                        .precision(Precision.INEXACT)
                                        .allowHardware(true)
                                        .crossfade(false)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .build()
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = itemModifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .background(
                                            when {
                                                rowFocused -> Color(0xFF0EA5E9)
                                                isCurrent -> Color(0xFF1E3A8A)
                                                else -> Color(0xFF131C31)
                                            },
                                            RoundedCornerShape(8.dp)
                                        )
                                        .border(
                                            BorderStroke(if (rowFocused) 3.dp else 1.dp, if (rowFocused) Color.White else Color(0xFF1E293B)),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .onFocusChanged { rowFocused = it.isFocused }
                                        .focusable()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            viewModel.onChannelClicked(channel)
                                            showChannelDrawer = false
                                        }
                                        .padding(horizontal = 10.dp)
                                ) {
                                    AsyncImage(
                                        model = logoRequest,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .background(Color(0xFF0F172A), RoundedCornerShape(4.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (isCurrent || rowFocused) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (showNextEpisodeCard && nextEpisode != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(20.dp)
                            .widthIn(max = 320.dp)
                            .background(Color(0xEE0F172A), RoundedCornerShape(12.dp))
                            .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    ) {
                        Column {
                            Text(
                                text = "Sonraki Bölüm ($autoNextCountdown sn)",
                                color = Color(0xFF38BDF8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "B${nextEpisode!!.episode.episodeNum}: ${nextEpisode!!.episode.title}",
                                color = Color.White,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.playNextEpisodeNow() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Şimdi Geç")
                                }
                                TextButton(onClick = { showNextEpisodeCard = false }) {
                                    Text("İptal", color = Color.Gray)
                                }
                            }
                        }
                    }
                }

                if (showOsd && !showChannelDrawer && currentChannel != null) {
                    val isVod = currentChannel!!.contentType != "LIVE"
                    var currentPos by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
                    var totalDur by remember { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }

                    LaunchedEffect(isVod, showOsd) {
                        while (isVod && showOsd) {
                            currentPos = player.currentPosition.coerceAtLeast(0L)
                            totalDur = player.duration.coerceAtLeast(0L)
                            delay(500)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color(0xEE0B1120))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .focusGroup()
                    ) {
                        Text(
                            text = currentChannel!!.name,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusGroup()
                        ) {
                            OsdFocusButton(
                                text = resizeModeLabel,
                                icon = Icons.Default.AspectRatio,
                                baseColor = Color(0xFF1E293B),
                                modifier = Modifier.focusRequester(osdFirstButtonFocus),
                                onFocusStateChanged = { isAnyOsdControlFocused = it },
                                onClick = {
                                    resizeModeIndex = (resizeModeIndex + 1) % 3
                                    osdTrigger++
                                }
                            )

                            OsdFocusButton(
                                text = if (audioTracks.isNotEmpty()) "Ses (${audioTracks.size})" else "Ses",
                                icon = Icons.Default.Audiotrack,
                                baseColor = Color(0xFF0284C7),
                                onFocusStateChanged = { isAnyOsdControlFocused = it },
                                onClick = { showAudioDialog = true }
                            )

                            OsdFocusButton(
                                text = if (subtitleTracks.isNotEmpty()) "Altyazı (${subtitleTracks.size})" else "Altyazı",
                                icon = Icons.Default.Subtitles,
                                baseColor = Color(0xFF0284C7),
                                onFocusStateChanged = { isAnyOsdControlFocused = it },
                                onClick = { showSubtitleDialog = true }
                            )

                            OsdFocusButton(
                                text = if (useSoftwareDecoder) "Dekoder: SW" else "Dekoder: HW",
                                icon = Icons.Default.Memory,
                                baseColor = if (useSoftwareDecoder) Color(0xFFB45309) else Color(0xFF1E293B),
                                onFocusStateChanged = { isAnyOsdControlFocused = it },
                                onClick = {
                                    viewModel.playerManager.toggleDecoderMode()
                                    osdTrigger++
                                }
                            )

                            if (!isVod) {
                                OsdFocusButton(
                                    text = "Kanal Listesi",
                                    icon = Icons.Default.List,
                                    baseColor = Color(0xFF1E293B),
                                    onFocusStateChanged = { isAnyOsdControlFocused = it },
                                    onClick = { showChannelDrawer = true }
                                )
                            }

                            if (currentChannel!!.contentType == "SERIES" && nextEpisode != null) {
                                OsdFocusButton(
                                    text = "Sonraki Bölüm",
                                    icon = Icons.Default.SkipNext,
                                    baseColor = Color(0xFF1D4ED8),
                                    onFocusStateChanged = { isAnyOsdControlFocused = it },
                                    onClick = { viewModel.playNextEpisodeNow() }
                                )
                            }
                        }

                        if (isVod && totalDur > 0L) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = formatDuration(currentPos),
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                                Slider(
                                    value = currentPos.toFloat().coerceIn(0f, totalDur.toFloat()),
                                    onValueChange = { newValue ->
                                        currentPos = newValue.toLong()
                                        player.seekTo(currentPos)
                                        viewModel.saveCurrentPlaybackProgress()
                                        osdTrigger++
                                    },
                                    valueRange = 0f..totalDur.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color(0xFF38BDF8),
                                        activeTrackColor = Color(0xFF38BDF8),
                                        inactiveTrackColor = Color(0xFF334155)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 12.dp)
                                )
                                Text(
                                    text = formatDuration(totalDur),
                                    color = Color(0xFF94A3B8),
                                    fontSize = 13.sp
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                            ) {
                                OsdFocusButton(
                                    text = "-15 sn",
                                    icon = Icons.Default.Replay10,
                                    baseColor = Color(0xFF1E293B),
                                    onFocusStateChanged = { isAnyOsdControlFocused = it },
                                    onClick = {
                                        val target = (player.currentPosition - 15000L).coerceAtLeast(0L)
                                        player.seekTo(target)
                                        currentPos = target
                                        viewModel.saveCurrentPlaybackProgress()
                                        osdTrigger++
                                    }
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                OsdFocusButton(
                                    text = if (player.isPlaying) "Duraklat" else "Oynat",
                                    icon = if (player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    baseColor = Color(0xFF0284C7),
                                    onFocusStateChanged = { isAnyOsdControlFocused = it },
                                    onClick = {
                                        viewModel.playerManager.togglePlayPause()
                                        viewModel.saveCurrentPlaybackProgress()
                                        osdTrigger++
                                    }
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                OsdFocusButton(
                                    text = "+15 sn",
                                    icon = Icons.Default.Forward10,
                                    baseColor = Color(0xFF1E293B),
                                    onFocusStateChanged = { isAnyOsdControlFocused = it },
                                    onClick = {
                                        val target = (player.currentPosition + 15000L).coerceAtMost(totalDur)
                                        player.seekTo(target)
                                        currentPos = target
                                        viewModel.saveCurrentPlaybackProgress()
                                        osdTrigger++
                                    }
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = currentEpg?.title ?: "Şu anki program bilgisi mevcut değil",
                                color = Color(0xFFCBD5E1),
                                fontSize = 14.sp
                            )
                        }

                        if (playerError != null) {
                            Text(text = playerError!!, color = Color(0xFFF87171), fontSize = 13.sp)
                        }
                    }
                }
            }

            if (showAudioDialog) {
                AlertDialog(
                    onDismissRequest = { showAudioDialog = false },
                    containerColor = Color(0xFF0F172A),
                    title = { Text("Ses Dili Seçin", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        if (audioTracks.isEmpty()) {
                            Text(
                                text = "Bu yayında seçilebilir alternatif ses izi bulunamadı.",
                                color = Color(0xFF94A3B8),
                                fontSize = 14.sp
                            )
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(audioTracks, key = { it.id }) { track ->
                                    var itemFocused by remember { mutableStateOf(false) }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                when {
                                                    itemFocused -> Color(0xFF0EA5E9)
                                                    track.isSelected -> Color(0xFF1D4ED8)
                                                    else -> Color(0xFF1E293B)
                                                },
                                                RoundedCornerShape(8.dp)
                                            )
                                            .border(
                                                BorderStroke(if (itemFocused) 3.dp else 1.dp, if (itemFocused) Color.White else Color.Transparent),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .onFocusChanged { itemFocused = it.isFocused }
                                            .focusable()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                viewModel.playerManager.selectAudioTrack(track)
                                                showAudioDialog = false
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (track.isSelected) Icons.Default.CheckCircle else Icons.Default.Audiotrack,
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = track.label,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = if (itemFocused || track.isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAudioDialog = false }) {
                            Text("Kapat", color = Color(0xFF38BDF8))
                        }
                    }
                )
            }

            if (showSubtitleDialog) {
                val noneSelected = subtitleTracks.none { it.isSelected }
                AlertDialog(
                    onDismissRequest = { showSubtitleDialog = false },
                    containerColor = Color(0xFF0F172A),
                    title = { Text("Altyazı Seçin", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        if (subtitleTracks.isEmpty()) {
                            Text(
                                text = "Bu yayında altyazı izi bulunamadı.",
                                color = Color(0xFF94A3B8),
                                fontSize = 14.sp
                            )
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    var noneFocused by remember { mutableStateOf(false) }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                when {
                                                    noneFocused -> Color(0xFF0EA5E9)
                                                    noneSelected -> Color(0xFF1D4ED8)
                                                    else -> Color(0xFF1E293B)
                                                },
                                                RoundedCornerShape(8.dp)
                                            )
                                            .border(
                                                BorderStroke(if (noneFocused) 3.dp else 1.dp, if (noneFocused) Color.White else Color.Transparent),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .onFocusChanged { noneFocused = it.isFocused }
                                            .focusable()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                viewModel.playerManager.selectSubtitleTrack(null)
                                                showSubtitleDialog = false
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (noneSelected) Icons.Default.CheckCircle else Icons.Default.SubtitlesOff,
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Altyazı Kapalı",
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = if (noneFocused || noneSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                                items(subtitleTracks, key = { it.id }) { track ->
                                    var subFocused by remember { mutableStateOf(false) }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                when {
                                                    subFocused -> Color(0xFF0EA5E9)
                                                    track.isSelected -> Color(0xFF1D4ED8)
                                                    else -> Color(0xFF1E293B)
                                                },
                                                RoundedCornerShape(8.dp)
                                            )
                                            .border(
                                                BorderStroke(if (subFocused) 3.dp else 1.dp, if (subFocused) Color.White else Color.Transparent),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .onFocusChanged { subFocused = it.isFocused }
                                            .focusable()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                viewModel.playerManager.selectSubtitleTrack(track)
                                                showSubtitleDialog = false
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (track.isSelected) Icons.Default.CheckCircle else Icons.Default.Subtitles,
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = track.label,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = if (subFocused || track.isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showSubtitleDialog = false }) {
                            Text("Kapat", color = Color(0xFF38BDF8))
                        }
                    }
                )
            }
        } else if (isPortrait) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0F172A))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "ORION IPTV",
                        color = Color(0xFF38BDF8),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.openSetupDialog(true) }) {
                        Icon(Icons.Default.Settings, contentDescription = "Ayarlar", tint = Color.White)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                ) {
                    if (currentChannel != null) {
                        VideoSurface(
                            viewModel = viewModel,
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                            decoderState = useSoftwareDecoder
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { viewModel.setFullScreen(true) }
                        )
                        if (isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center),
                                color = Color(0xFF38BDF8)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = when (contentType) {
                                    "MOVIE" -> Icons.Default.Movie
                                    "SERIES" -> Icons.Default.VideoLibrary
                                    else -> Icons.Default.Tv
                                },
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when (contentType) {
                                    "MOVIE" -> "İzlemek için aşağıdan bir film seçin"
                                    "SERIES" -> "Bölümleri görmek için aşağıdan dizi seçin"
                                    else -> "İzlemek için aşağıdan bir kanal seçin"
                                },
                                color = Color.Gray,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0F172A))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ContentTypeTab("Canlı", contentType == "LIVE", Modifier.weight(1f)) {
                            viewModel.selectContentType("LIVE")
                        }
                        ContentTypeTab("Film", contentType == "MOVIE", Modifier.weight(1f)) {
                            viewModel.selectContentType("MOVIE")
                        }
                        ContentTypeTab("Dizi", contentType == "SERIES", Modifier.weight(1f)) {
                            viewModel.selectContentType("SERIES")
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        placeholder = {
                            Text(
                                text = when (contentType) {
                                    "MOVIE" -> "Film ara..."
                                    "SERIES" -> "Dizi ara..."
                                    else -> "Kanal ara..."
                                },
                                fontSize = 13.sp,
                                color = Color.Gray
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color(0xFF334155)
                        )
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedGroup == "FAVORITES" && searchQuery.isBlank(),
                                onClick = { viewModel.selectGroup("FAVORITES") },
                                label = { Text("★ Favoriler") }
                            )
                        }
                        if (contentType != "LIVE") {
                            item {
                                FilterChip(
                                    selected = selectedGroup == "RECENT" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("RECENT") },
                                    label = { Text("🕒 Son İzlenen") }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedGroup == "NEW" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("NEW") },
                                    label = { Text("✨ Yeni Eklenen") }
                                )
                            }
                        }
                        items(sortedGroups, key = { it }) { group ->
                            FilterChip(
                                selected = selectedGroup == group && searchQuery.isBlank(),
                                onClick = { viewModel.selectGroup(group) },
                                label = { Text(group, maxLines = 1) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF131C31))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (channels.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (activePlaylist == null) {
                                Button(
                                    onClick = { viewModel.openSetupDialog(true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Xtream Codes veya M3U Listesi Ekle")
                                }
                            } else {
                                Text("Bu kategoride içerik bulunamadı", color = Color.Gray, fontSize = 14.sp)
                            }
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(
                                items = channels,
                                key = { it.id },
                                contentType = { "portrait_channel" }
                            ) { channel ->
                                ChannelItemRow(
                                    channel = channel,
                                    isPlaying = currentChannel?.id == channel.id,
                                    onClick = { viewModel.onChannelClicked(channel) },
                                    onFavoriteToggle = { viewModel.toggleFavorite(channel) }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // TV BOX / YATAY MOD: NET ODAK ÇERÇEVESİ + GECİKMELİ CANLI ÖNİZLEME
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .width(72.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF0B1120))
                        .padding(vertical = 16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .background(Color(0xFF0284C7), CircleShape)
                        ) {
                            Text(
                                text = "O",
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 20.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        TvNavRailIcon(
                            icon = Icons.Default.Search,
                            label = "Ara",
                            isSelected = showTvSearchBar,
                            onClick = { showTvSearchBar = !showTvSearchBar }
                        )
                        TvNavRailIcon(
                            icon = Icons.Default.LiveTv,
                            label = "Canlı",
                            isSelected = contentType == "LIVE" && !showTvSearchBar,
                            onClick = {
                                showTvSearchBar = false
                                viewModel.selectContentType("LIVE")
                            }
                        )
                        TvNavRailIcon(
                            icon = Icons.Default.Movie,
                            label = "Filmler",
                            isSelected = contentType == "MOVIE" && !showTvSearchBar,
                            onClick = {
                                showTvSearchBar = false
                                viewModel.selectContentType("MOVIE")
                            }
                        )
                        TvNavRailIcon(
                            icon = Icons.Default.VideoLibrary,
                            label = "Diziler",
                            isSelected = contentType == "SERIES" && !showTvSearchBar,
                            onClick = {
                                showTvSearchBar = false
                                viewModel.selectContentType("SERIES")
                            }
                        )
                    }

                    TvNavRailIcon(
                        icon = Icons.Default.Settings,
                        label = "Ayarlar",
                        isSelected = false,
                        onClick = { viewModel.openSetupDialog(true) }
                    )
                }

                if (contentType == "LIVE") {
                    Row(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Column(
                            modifier = Modifier
                                .width(220.dp)
                                .fillMaxHeight()
                                .background(Color(0xFF0F172A))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "CANLI TV",
                                color = Color(0xFF38BDF8),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                            if (showTvSearchBar) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.updateSearchQuery(it) },
                                    placeholder = { Text("Kanal ara...", fontSize = 12.sp, color = Color.Gray) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = Color(0xFF38BDF8)
                                    )
                                )
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                item(key = "fav_group", contentType = "group_item") {
                                    GroupItemRow(
                                        title = "★ Favori Kanallar",
                                        isSelected = selectedGroup == "FAVORITES" && searchQuery.isBlank(),
                                        onClick = { viewModel.selectGroup("FAVORITES") }
                                    )
                                }
                                items(
                                    items = sortedGroups,
                                    key = { it },
                                    contentType = { "group_item" }
                                ) { group ->
                                    GroupItemRow(
                                        title = group,
                                        isSelected = selectedGroup == group && searchQuery.isBlank(),
                                        onClick = { viewModel.selectGroup(group) }
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .width(340.dp)
                                .fillMaxHeight()
                                .background(Color(0xFF131C31))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) "Arama: $searchQuery" else "$selectedGroup (${channels.size})",
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            LazyColumn(
                                state = channelListState,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(
                                    items = channels,
                                    key = { it.id },
                                    contentType = { "tv_channel_item" }
                                ) { channel ->
                                    val isCurrent = currentChannel?.id == channel.id
                                    val isFirstWhenNone = currentChannel == null && channels.firstOrNull()?.id == channel.id
                                    val itemModifier = if (isCurrent || isFirstWhenNone) {
                                        Modifier.focusRequester(channelListFocus)
                                    } else {
                                        Modifier
                                    }
                                    ChannelItemRow(
                                        channel = channel,
                                        isPlaying = isCurrent,
                                        modifier = itemModifier,
                                        onClick = { viewModel.onChannelClicked(channel) },
                                        onFavoriteToggle = { viewModel.toggleFavorite(channel) }
                                    )
                                }
                            }
                        }

                        // Sağ panel: Gecikmeli (donmayan) canlı önizleme + EPG kartı
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .background(Color.Black)
                                    .border(1.dp, Color(0xFF1E293B))
                            ) {
                                if (currentChannel != null) {
                                    VideoSurface(
                                        viewModel = viewModel,
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                                        decoderState = useSoftwareDecoder
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { viewModel.setFullScreen(true) }
                                    )
                                    if (isBuffering) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.align(Alignment.Center),
                                            color = Color(0xFF38BDF8)
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.align(Alignment.Center),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(Icons.Default.Tv, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(48.dp))
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text("İzlemek için bir kanal seçin", color = Color.Gray)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            if (currentChannel != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF0F172A), RoundedCornerShape(12.dp))
                                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                                        .padding(16.dp)
                                ) {
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = currentChannel!!.name,
                                                color = Color.White,
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = { viewModel.setFullScreen(true) },
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                            ) {
                                                Icon(Icons.Default.Fullscreen, contentDescription = null)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Tam Ekran")
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Yayın Akışı: ${currentEpg?.title ?: "Bilgi bulunamadı"}",
                                            color = Color(0xFF38BDF8),
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (contentType == "MOVIE") "ORION SİNEMA" else "ORION DİZİ ARŞİVİ",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.weight(1f)
                            )

                            if (showTvSearchBar || searchQuery.isNotBlank()) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.updateSearchQuery(it) },
                                    placeholder = {
                                        Text(
                                            text = if (contentType == "MOVIE") "Film adı yazın..." else "Dizi adı yazın...",
                                            fontSize = 13.sp,
                                            color = Color.Gray
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.width(280.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = Color(0xFF38BDF8),
                                        unfocusedBorderColor = Color(0xFF334155)
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "chip_fav", contentType = "cat_chip") {
                                TvCategoryChip(
                                    label = "★ Favoriler",
                                    isSelected = selectedGroup == "FAVORITES" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("FAVORITES") }
                                )
                            }
                            item(key = "chip_recent", contentType = "cat_chip") {
                                TvCategoryChip(
                                    label = "🕒 Son İzlenenler",
                                    isSelected = selectedGroup == "RECENT" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("RECENT") }
                                )
                            }
                            item(key = "chip_new", contentType = "cat_chip") {
                                TvCategoryChip(
                                    label = "✨ Yeni Eklenenler",
                                    isSelected = selectedGroup == "NEW" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("NEW") }
                                )
                            }
                            items(
                                items = sortedGroups,
                                key = { it },
                                contentType = { "cat_chip" }
                            ) { group ->
                                TvCategoryChip(
                                    label = group,
                                    isSelected = selectedGroup == group && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup(group) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (channels.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (activePlaylist == null) {
                                    Button(
                                        onClick = { viewModel.openSetupDialog(true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Xtream Codes veya M3U Listesi Ekle")
                                    }
                                } else {
                                    Text("Bu kategoride içerik bulunamadı", color = Color.Gray, fontSize = 15.sp)
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 135.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(
                                    items = channels,
                                    key = { it.id },
                                    contentType = { "vod_poster" }
                                ) { item ->
                                    TvPosterCard(
                                        channel = item,
                                        onClick = { viewModel.onChannelClicked(item) },
                                        onFavoriteToggle = { viewModel.toggleFavorite(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedSeries != null) {
            SeriesEpisodeDialog(
                series = selectedSeries!!,
                seasons = seriesSeasons,
                isLoading = isLoadingEpisodes,
                onDismiss = { viewModel.closeSeriesDialog() },
                onEpisodeSelected = { ep, url ->
                    viewModel.playEpisode(selectedSeries!!.name, ep, url)
                }
            )
        }

        if (showSetupDialog || (activePlaylist == null && !isLoading)) {
            PlaylistSetupDialog(
                activePlaylist = activePlaylist,
                isLoading = isLoading,
                statusMessage = statusMessage,
                canDismiss = activePlaylist != null,
                onDismiss = { viewModel.openSetupDialog(false) },
                onRefreshPlaylist = { viewModel.refreshActivePlaylist() },
                onXtreamSubmit = { name, url, user, pass ->
                    viewModel.loginXtream(name, url, user, pass)
                },
                onM3uSubmit = { name, m3uUrl, epgUrl ->
                    viewModel.loadM3u(name, m3uUrl, epgUrl)
                }
            )
        }

        if (availableUpdate != null) {
            AlertDialog(
                onDismissRequest = { if (!isDownloadingUpdate) availableUpdate = null },
                containerColor = Color(0xFF0F172A),
                title = {
                    Text(
                        text = "Yeni Güncelleme (${availableUpdate!!.tagName})",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = availableUpdate!!.notes,
                            color = Color(0xFFCBD5E1),
                            fontSize = 14.sp
                        )
                        if (isDownloadingUpdate) {
                            LinearProgressIndicator(
                                progress = { downloadProgress / 100f },
                                color = Color(0xFF38BDF8),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "İndiriliyor: %$downloadProgress",
                                color = Color(0xFF38BDF8),
                                fontSize = 13.sp
                            )
                        }
                        if (updateError != null) {
                            Text(text = updateError!!, color = Color(0xFFF87171), fontSize = 13.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !isDownloadingUpdate,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        onClick = {
                            isDownloadingUpdate = true
                            updateError = null
                            scope.launch {
                                val ok = UpdateManager.downloadAndInstall(
                                    context = context,
                                    apkUrl = availableUpdate!!.apkUrl,
                                    onProgress = { downloadProgress = it }
                                )
                                isDownloadingUpdate = false
                                if (!ok) {
                                    updateError = "İndirme başarısız oldu, internet bağlantısını kontrol edin."
                                }
                            }
                        }
                    ) {
                        Text(if (isDownloadingUpdate) "Yükleniyor..." else "Şimdi Güncelle")
                    }
                },
                dismissButton = {
                    if (!isDownloadingUpdate) {
                        TextButton(onClick = { availableUpdate = null }) {
                            Text("Sonra", color = Color.Gray)
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun OsdFocusButton(
    text: String,
    icon: ImageVector,
    baseColor: Color,
    modifier: Modifier = Modifier,
    onFocusStateChanged: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(if (isFocused) Color(0xFF0EA5E9) else baseColor, RoundedCornerShape(8.dp))
            .border(
                BorderStroke(if (isFocused) 3.dp else 1.dp, if (isFocused) Color.White else Color(0xFF334155)),
                RoundedCornerShape(8.dp)
            )
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusStateChanged(it.isFocused)
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun TvNavRailIcon(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0EA5E9)
        isSelected -> Color(0xFF1E293B)
        else -> Color.Transparent
    }
    val tintColor = when {
        isFocused -> Color.White
        isSelected -> Color(0xFF38BDF8)
        else -> Color(0xFF94A3B8)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(56.dp)
            .background(bgColor, RoundedCornerShape(12.dp))
            .border(
                BorderStroke(3.dp, if (isFocused) Color.White else Color.Transparent),
                RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(vertical = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tintColor, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = tintColor,
            fontSize = 10.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun TvCategoryChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0EA5E9)
        isSelected -> Color(0xFF1D4ED8)
        else -> Color(0xFF131C31)
    }

    Box(
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(20.dp))
            .border(
                BorderStroke(if (isFocused) 3.dp else 1.dp, if (isFocused) Color.White else Color(0xFF1E293B)),
                RoundedCornerShape(20.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun TvPosterCard(
    channel: ChannelEntity,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = if (isFocused) Color.White else Color(0xFF1E293B)
    val borderWidth = if (isFocused) 4.dp else 1.dp

    val posterRequest = remember(channel.logoUrl) {
        ImageRequest.Builder(context)
            .data(channel.logoUrl)
            .size(150, 225)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .background(Color(0xFF0F172A), RoundedCornerShape(10.dp))
            .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
    ) {
        AsyncImage(
            model = posterRequest,
            contentDescription = channel.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(26.dp)
                .background(Color(0xAA090D16), CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onFavoriteToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (channel.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Favori",
                tint = if (channel.isFavorite) Color(0xFFFACC15) else Color.White,
                modifier = Modifier.size(15.dp)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(if (isFocused) Color(0xEE0EA5E9) else Color(0xCC070B14))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text(
                text = channel.name,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (channel.savedPosition > 5000L) {
                Text(
                    text = "Kaldığı yer: ${formatDuration(channel.savedPosition)}",
                    color = if (isFocused) Color.White else Color(0xFF38BDF8),
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun ContentTypeTab(label: String, isSelected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0EA5E9)
        isSelected -> Color(0xFF1D4ED8)
        else -> Color(0xFF1E293B)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(bgColor, RoundedCornerShape(6.dp))
            .border(BorderStroke(if (isFocused) 2.dp else 0.dp, if (isFocused) Color.White else Color.Transparent), RoundedCornerShape(6.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun SeriesEpisodeDialog(
    series: ChannelEntity,
    seasons: List<SeasonGroup>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onEpisodeSelected: (XtreamEpisode, String) -> Unit
) {
    var selectedSeason by remember(seasons) { mutableStateOf(seasons.firstOrNull()?.seasonNumber ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = {
            Text(text = series.name, color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF38BDF8))
                }
            } else if (seasons.isEmpty()) {
                Text("Bu diziye ait bölüm bulunamadı.", color = Color.Gray)
            } else {
                Column(modifier = Modifier.heightIn(max = 350.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(seasons, key = { it.seasonNumber }) { sg ->
                            FilterChip(
                                selected = selectedSeason == sg.seasonNumber,
                                onClick = { selectedSeason = sg.seasonNumber },
                                label = { Text("${sg.seasonNumber}. Sezon") }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    val currentEpisodes = seasons.find { it.seasonNumber == selectedSeason }?.episodes.orEmpty()
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(currentEpisodes, key = { it.episode.id }) { item ->
                            val ep = item.episode
                            val url = item.streamUrl
                            var epFocused by remember { mutableStateOf(false) }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (epFocused) Color(0xFF0EA5E9) else Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                    .border(
                                        BorderStroke(if (epFocused) 3.dp else 1.dp, if (epFocused) Color.White else Color.Transparent),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .onFocusChanged { epFocused = it.isFocused }
                                    .focusable()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onEpisodeSelected(ep, url) }
                                    .padding(12.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${ep.episodeNum}. Bölüm - ${ep.title}",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (epFocused) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Kapat", color = Color(0xFF38BDF8))
            }
        }
    )
}

@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    viewModel: OrionViewModel,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    decoderState: Boolean = false
) {
    val context = LocalContext.current
    val playerView = remember {
        PlayerView(context).apply {
            player = viewModel.playerManager.exoPlayer
            useController = false
            isClickable = false
            isFocusable = false
            keepScreenOn = true
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            this.resizeMode = resizeMode
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Yüzey yok edildiğinde oynatıcıyı serbest bırakma, sadece referansı ayır
            playerView.player = null
        }
    }

    AndroidView(
        factory = { playerView },
        update = { pv ->
            pv.resizeMode = resizeMode
            val activePlayer = viewModel.playerManager.exoPlayer
            if (pv.player !== activePlayer) {
                pv.player = activePlayer
            }
            if (activePlayer.playbackState == Player.STATE_READY && !activePlayer.isPlaying) {
                activePlayer.playWhenReady = true
                activePlayer.play()
            }
            if (decoderState || !decoderState) {
                // Dekoder değiştiğinde update bloğunun tetiklenmesini sağlar
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun GroupItemRow(title: String, isSelected: Boolean, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0EA5E9)
        isSelected -> Color(0xFF1E293B)
        else -> Color.Transparent
    }
    val borderColor = if (isFocused) Color.White else Color.Transparent

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(bgColor, RoundedCornerShape(8.dp))
            .border(BorderStroke(3.dp, borderColor), RoundedCornerShape(8.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 12.dp)
    ) {
        Text(
            text = title,
            color = if (isFocused || isSelected) Color.White else Color(0xFFCBD5E1),
            fontSize = 14.sp,
            fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ChannelItemRow(
    channel: ChannelEntity,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0EA5E9)
        isPlaying -> Color(0xFF1E3A8A)
        else -> Color(0xFF0F172A)
    }
    val borderColor = if (isFocused) Color.White else Color(0xFF1E293B)

    val logoRequest = remember(channel.logoUrl) {
        ImageRequest.Builder(context)
            .data(channel.logoUrl)
            .size(48, 48)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(bgColor, RoundedCornerShape(8.dp))
            .border(BorderStroke(if (isFocused) 3.dp else 1.dp, borderColor), RoundedCornerShape(8.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 10.dp)
    ) {
        AsyncImage(
            model = logoRequest,
            contentDescription = channel.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(34.dp)
                .background(Color(0xFF1E293B), RoundedCornerShape(4.dp))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = if (isFocused || isPlaying) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (channel.contentType != "LIVE" && channel.savedPosition > 5000L) {
                Text(
                    text = "Kaldığı yer: ${formatDuration(channel.savedPosition)}",
                    color = if (isFocused) Color.White else Color(0xFF38BDF8),
                    fontSize = 10.sp
                )
            }
        }
        Icon(
            imageVector = if (channel.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
            contentDescription = "Favori",
            tint = if (channel.isFavorite) Color(0xFFFACC15) else if (isFocused) Color.White else Color.Gray,
            modifier = Modifier
                .size(28.dp)
                .padding(4.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onFavoriteToggle() }
        )
    }
}

@Composable
fun PlaylistSetupDialog(
    activePlaylist: PlaylistEntity?,
    isLoading: Boolean,
    statusMessage: String?,
    canDismiss: Boolean,
    onDismiss: () -> Unit,
    onRefreshPlaylist: () -> Unit,
    onXtreamSubmit: (String, String, String, String) -> Unit,
    onM3uSubmit: (String, String, String) -> Unit
) {
    var tabIndex by remember { mutableIntStateOf(if (activePlaylist?.type == "M3U") 1 else 0) }
    var name by remember(activePlaylist) { mutableStateOf(activePlaylist?.name ?: "Orion TV") }
    var serverUrl by remember(activePlaylist) { mutableStateOf(if (activePlaylist?.type == "XTREAM") activePlaylist.serverUrl else "") }
    var username by remember(activePlaylist) { mutableStateOf(activePlaylist?.username ?: "") }
    var password by remember(activePlaylist) { mutableStateOf(activePlaylist?.password ?: "") }
    var m3uUrl by remember(activePlaylist) { mutableStateOf(if (activePlaylist?.type == "M3U") activePlaylist.serverUrl else "") }
    var epgUrl by remember(activePlaylist) { mutableStateOf(activePlaylist?.epgUrl ?: "") }

    AlertDialog(
        onDismissRequest = { if (canDismiss && !isLoading) onDismiss() },
        containerColor = Color(0xFF0F172A),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Ayarlar:", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                FilterChip(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    label = { Text("Xtream API") }
                )
                FilterChip(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    label = { Text("M3U Linki") }
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (activePlaylist != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1E293B), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Aktif Hesap: ${activePlaylist.name}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                if (activePlaylist.expDate.isNotBlank()) {
                                    Text(
                                        text = "Bitiş Tarihi: ${formatUnixDate(activePlaylist.expDate)}",
                                        color = Color(0xFF38BDF8),
                                        fontSize = 12.sp
                                    )
                                }
                                if (activePlaylist.maxConnections.isNotBlank()) {
                                    Text(
                                        text = "Bağlantı Limiti: ${activePlaylist.maxConnections} Cihaz",
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Button(
                                enabled = !isLoading,
                                onClick = onRefreshPlaylist,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Listeyi Yenile", fontSize = 12.sp)
                            }
                        }
                    }
                }

                if (tabIndex == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Liste Adı") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                        )
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = { Text("Sunucu URL (http://...)") },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Kullanıcı Adı") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Şifre") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Liste Adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    OutlinedTextField(
                        value = m3uUrl,
                        onValueChange = { m3uUrl = it },
                        label = { Text("M3U / M3U8 URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    OutlinedTextField(
                        value = epgUrl,
                        onValueChange = { epgUrl = it },
                        label = { Text("EPG XMLTV URL (İsteğe Bağlı)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                }

                if (statusMessage != null) {
                    Text(text = statusMessage, color = Color(0xFF38BDF8), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isLoading,
                onClick = {
                    if (tabIndex == 0) {
                        onXtreamSubmit(name, serverUrl, username, password)
                    } else {
                        onM3uSubmit(name, m3uUrl, epgUrl)
                    }
                }
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                } else {
                    Text("Bağlan ve Yükle")
                }
            }
        },
        dismissButton = {
            if (canDismiss && !isLoading) {
                TextButton(onClick = onDismiss) {
                    Text("Kapat", color = Color.Gray)
                }
            }
        }
    )
}

private fun formatUnixDate(unixSecondsStr: String): String {
    val seconds = unixSecondsStr.toLongOrNull() ?: return "Sınırsız"
    if (seconds <= 0L) return "Sınırsız"
    val sdf = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))
    return sdf.format(Date(seconds * 1000L))
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(ms)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
