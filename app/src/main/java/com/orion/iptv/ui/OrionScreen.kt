package com.orion.iptv.ui

import android.app.Activity
import android.content.res.Configuration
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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.PlaylistEntity
import com.orion.iptv.data.remote.XtreamEpisode
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class, ExperimentalLayoutApi::class)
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
    val searchQuery by viewModel.searchQuery.collectAsState()

    val selectedSeries by viewModel.selectedSeries.collectAsState()
    val seriesSeasons by viewModel.seriesSeasons.collectAsState()
    val isLoadingEpisodes by viewModel.isLoadingEpisodes.collectAsState()
    val nextEpisode by viewModel.nextEpisode.collectAsState()

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    var showOsd by remember { mutableStateOf(true) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var osdTrigger by remember { mutableIntStateOf(0) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }

    var resizeModeIndex by remember { mutableIntStateOf(1) }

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
            osdTrigger++
        }
    }

    LaunchedEffect(currentChannel, isFullScreen) {
        while (currentChannel != null && currentChannel?.contentType != "LIVE") {
            delay(5000)
            viewModel.saveCurrentPlaybackProgress()
        }
    }

    LaunchedEffect(isFullScreen, showOsd, osdTrigger) {
        if (isFullScreen && showOsd) {
            delay(5000)
            if (!showAudioDialog && !showSubtitleDialog) showOsd = false
        }
    }

    // Tek noktadan güvenli Geri Tuşu yönetimi
    BackHandler(enabled = true) {
        when {
            showAudioDialog -> showAudioDialog = false
            showSubtitleDialog -> showSubtitleDialog = false
            selectedSeries != null -> viewModel.closeSeriesDialog()
            showSetupDialog && activePlaylist != null -> viewModel.openSetupDialog(false)
            isFullScreen -> {
                viewModel.setFullScreen(false)
            }
            searchQuery.isNotBlank() -> {
                viewModel.updateSearchQuery("")
            }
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
            .background(Color(0xFF090D16))
            .onPreviewKeyEvent { keyEvent ->
                if (isFullScreen && !showAudioDialog && !showSubtitleDialog && keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    val isVod = currentChannel?.contentType != "LIVE"
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (!isVod) viewModel.switchChannelRelative(-1)
                            showOsd = true
                            osdTrigger++
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (!isVod) viewModel.switchChannelRelative(1)
                            showOsd = true
                            osdTrigger++
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (isVod) {
                                val pos = (viewModel.playerManager.exoPlayer.currentPosition - 15000L).coerceAtLeast(0L)
                                viewModel.playerManager.exoPlayer.seekTo(pos)
                                viewModel.saveCurrentPlaybackProgress()
                                showOsd = true
                                osdTrigger++
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (isVod) {
                                val pos = viewModel.playerManager.exoPlayer.currentPosition + 15000L
                                viewModel.playerManager.exoPlayer.seekTo(pos)
                                viewModel.saveCurrentPlaybackProgress()
                                showOsd = true
                                osdTrigger++
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (!showOsd) {
                                showOsd = true
                                osdTrigger++
                                true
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

            DisposableEffect(player, currentChannel, nextEpisode) {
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
                    .focusable()
            ) {
                VideoSurface(viewModel = viewModel, resizeMode = currentResizeMode)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            showOsd = !showOsd
                            if (showOsd) osdTrigger++
                        }
                )

                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color(0xFF38BDF8)
                    )
                }

                if (showNextEpisodeCard && nextEpisode != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xEE0F172A)),
                        border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(20.dp)
                            .widthIn(max = 320.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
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

                if (showOsd && currentChannel != null) {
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
                            .background(Color(0xDD0B1120))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { osdTrigger++ }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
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

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (currentChannel!!.contentType == "SERIES" && nextEpisode != null) {
                                Button(
                                    onClick = { viewModel.playNextEpisodeNow() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8))
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Sonraki Bölüm", maxLines = 1)
                                }
                            }

                            Button(
                                onClick = {
                                    resizeModeIndex = (resizeModeIndex + 1) % 3
                                    osdTrigger++
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B))
                            ) {
                                Icon(Icons.Default.AspectRatio, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(resizeModeLabel, maxLines = 1)
                            }

                            if (audioTracks.isNotEmpty()) {
                                Button(
                                    onClick = { showAudioDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Icon(Icons.Default.Audiotrack, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Ses (${audioTracks.size})", maxLines = 1)
                                }
                            }
                            if (subtitleTracks.isNotEmpty()) {
                                Button(
                                    onClick = { showSubtitleDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Icon(Icons.Default.Subtitles, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Altyazı (${subtitleTracks.size})", maxLines = 1)
                                }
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
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TextButton(onClick = {
                                    val target = (player.currentPosition - 15000L).coerceAtLeast(0L)
                                    player.seekTo(target)
                                    currentPos = target
                                    viewModel.saveCurrentPlaybackProgress()
                                    osdTrigger++
                                }) {
                                    Icon(Icons.Default.Replay10, contentDescription = null, tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("-15 sn", color = Color.White)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Button(
                                    onClick = {
                                        viewModel.playerManager.togglePlayPause()
                                        viewModel.saveCurrentPlaybackProgress()
                                        osdTrigger++
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Text(if (player.isPlaying) "Duraklat" else "Oynat")
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                TextButton(onClick = {
                                    val target = (player.currentPosition + 15000L).coerceAtMost(totalDur)
                                    player.seekTo(target)
                                    currentPos = target
                                    viewModel.saveCurrentPlaybackProgress()
                                    osdTrigger++
                                }) {
                                    Text("+15 sn", color = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(Icons.Default.Forward10, contentDescription = null, tint = Color.White)
                                }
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
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(audioTracks) { track ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (track.isSelected) Color(0xFF1D4ED8) else Color(0xFF1E293B))
                                        .clickable {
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
                                    Text(text = track.label, color = Color.White, fontSize = 15.sp)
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
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (noneSelected) Color(0xFF1D4ED8) else Color(0xFF1E293B))
                                        .clickable {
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
                                    Text(text = "Altyazı Kapalı", color = Color.White, fontSize = 15.sp)
                                }
                            }
                            items(subtitleTracks) { track ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (track.isSelected) Color(0xFF1D4ED8) else Color(0xFF1E293B))
                                        .clickable {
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
                                    Text(text = track.label, color = Color.White, fontSize = 15.sp)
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
                        VideoSurface(viewModel = viewModel, resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { viewModel.setFullScreen(true) }
                        )
                        if (isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center),
                                color = Color(0xFF38BDF8)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.setFullScreen(true) },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .background(Color(0x99000000), RoundedCornerShape(8.dp))
                        ) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "Tam Ekran", tint = Color.White)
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
                        items(groups) { group ->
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
                            items(channels, key = { it.id }) { channel ->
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
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(250.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF0F172A))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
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

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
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
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color(0xFF334155)
                        )
                    )

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item {
                            GroupItemRow(
                                title = "★ Favoriler",
                                isSelected = selectedGroup == "FAVORITES" && searchQuery.isBlank(),
                                onClick = { viewModel.selectGroup("FAVORITES") }
                            )
                        }
                        if (contentType != "LIVE") {
                            item {
                                GroupItemRow(
                                    title = "🕒 Son İzlenen",
                                    isSelected = selectedGroup == "RECENT" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("RECENT") }
                                )
                            }
                            item {
                                GroupItemRow(
                                    title = "✨ Yeni Eklenen",
                                    isSelected = selectedGroup == "NEW" && searchQuery.isBlank(),
                                    onClick = { viewModel.selectGroup("NEW") }
                                )
                            }
                        }
                        items(groups) { group ->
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
                    val headerTitle = when {
                        searchQuery.isNotBlank() -> "Arama: $searchQuery (${channels.size})"
                        selectedGroup == "FAVORITES" -> "Favoriler (${channels.size})"
                        selectedGroup == "RECENT" -> "Son İzlenen (${channels.size})"
                        selectedGroup == "NEW" -> "Yeni Eklenen (${channels.size})"
                        else -> "$selectedGroup (${channels.size})"
                    }
                    Text(
                        text = headerTitle,
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    if (channels.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (activePlaylist == null) "Başlamak için sağ üstten\nliste ekleyin"
                                else "Bu kategoride içerik bulunamadı",
                                color = Color.Gray,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(channels, key = { it.id }) { channel ->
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
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                    ) {
                        if (currentChannel != null) {
                            VideoSurface(viewModel = viewModel, resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable { viewModel.setFullScreen(true) }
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
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = when (contentType) {
                                        "MOVIE" -> "İzlemek için bir film seçin"
                                        "SERIES" -> "Bölümlerini görmek için bir dizi seçin"
                                        else -> "İzlemek için bir kanal seçin"
                                    },
                                    color = Color.Gray
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (currentChannel != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = currentChannel!!.name,
                                        color = Color.White,
                                        fontSize = 20.sp,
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
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (currentChannel!!.contentType == "LIVE")
                                        "Yayın Akışı: ${currentEpg?.title ?: "Bilgi bulunamadı"}"
                                    else "Kategori: ${currentChannel!!.groupTitle}",
                                    color = Color(0xFF38BDF8),
                                    fontSize = 15.sp
                                )
                            }
                        }
                    } else if (activePlaylist == null) {
                        Button(
                            onClick = { viewModel.openSetupDialog(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Xtream Codes veya M3U Listesi Ekle", fontSize = 16.sp)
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
    }
}

@Composable
fun ContentTypeTab(label: String, isSelected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0284C7)
        isSelected -> Color(0xFF1D4ED8)
        else -> Color(0xFF1E293B)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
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
                        items(seasons) { sg ->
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
                        items(currentEpisodes) { item ->
                            val ep = item.episode
                            val url = item.streamUrl
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E293B))
                                    .clickable { onEpisodeSelected(ep, url) }
                                    .padding(12.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF38BDF8))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${ep.episodeNum}. Bölüm - ${ep.title}",
                                    color = Color.White,
                                    fontSize = 14.sp,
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
fun VideoSurface(viewModel: OrionViewModel, resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = viewModel.playerManager.exoPlayer
                useController = false
                isClickable = false
                isFocusable = false
                this.resizeMode = resizeMode
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        update = { playerView ->
            playerView.resizeMode = resizeMode
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun GroupItemRow(title: String, isSelected: Boolean, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0284C7)
        isSelected -> Color(0xFF1E293B)
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            color = if (isFocused || isSelected) Color.White else Color(0xFFCBD5E1),
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ChannelItemRow(
    channel: ChannelEntity,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFF0284C7)
        isPlaying -> Color(0xFF1E3A8A)
        else -> Color(0xFF0F172A)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(
                BorderStroke(if (isFocused) 2.dp else 0.dp, Color(0xFF7DD3FC)),
                RoundedCornerShape(8.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        AsyncImage(
            model = channel.logoUrl,
            contentDescription = channel.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 38.dp, height = if (channel.contentType == "LIVE") 38.dp else 52.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF1E293B))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (channel.contentType != "LIVE" && channel.savedPosition > 5000L) {
                Text(
                    text = "Kaldığı yer: ${formatDuration(channel.savedPosition)}",
                    color = Color(0xFF38BDF8),
                    fontSize = 11.sp
                )
            }
        }
        IconButton(onClick = onFavoriteToggle, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = if (channel.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Favori",
                tint = if (channel.isFavorite) Color(0xFFFACC15) else Color.Gray
            )
        }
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
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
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
