package com.orion.iptv.ui

import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.remote.XtreamEpisode
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.TimeUnit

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
    val searchQuery by viewModel.searchQuery.collectAsState()

    val selectedSeries by viewModel.selectedSeries.collectAsState()
    val seriesSeasons by viewModel.seriesSeasons.collectAsState()
    val isLoadingEpisodes by viewModel.isLoadingEpisodes.collectAsState()

    var showOsd by remember { mutableStateOf(true) }
    var showAudioDialog by remember { mutableStateOf(false) }

    LaunchedEffect(currentChannel, isFullScreen) {
        if (isFullScreen) {
            showOsd = true
            delay(5000)
            if (!showAudioDialog) showOsd = false
        }
    }

    BackHandler(enabled = isFullScreen) {
        if (showAudioDialog) {
            showAudioDialog = false
        } else {
            viewModel.setFullScreen(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16))
            .onPreviewKeyEvent { keyEvent ->
                if (isFullScreen && !showAudioDialog && keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    val isVod = currentChannel?.contentType != "LIVE"
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (!isVod) viewModel.switchChannelRelative(-1)
                            showOsd = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (!isVod) viewModel.switchChannelRelative(1)
                            showOsd = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (isVod) {
                                val pos = (viewModel.playerManager.exoPlayer.currentPosition - 15000L).coerceAtLeast(0L)
                                viewModel.playerManager.exoPlayer.seekTo(pos)
                                showOsd = true
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (isVod) {
                                val pos = viewModel.playerManager.exoPlayer.currentPosition + 15000L
                                viewModel.playerManager.exoPlayer.seekTo(pos)
                                showOsd = true
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            if (!showOsd) {
                                showOsd = true
                                true
                            } else if (isVod) {
                                viewModel.playerManager.togglePlayPause()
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
            Box(modifier = Modifier.fillMaxSize().focusable()) {
                VideoSurface(viewModel)

                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color(0xFF38BDF8)
                    )
                }

                if (showOsd && currentChannel != null) {
                    val isVod = currentChannel!!.contentType != "LIVE"
                    val player = viewModel.playerManager.exoPlayer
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
                            .padding(20.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = currentChannel!!.name,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (audioTracks.isNotEmpty()) {
                                Button(
                                    onClick = { showAudioDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Icon(Icons.Default.Audiotrack, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ses Dili (${audioTracks.size})")
                                }
                            }
                        }

                        if (isVod && totalDur > 0L) {
                            Spacer(modifier = Modifier.height(8.dp))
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
                                }) {
                                    Icon(Icons.Default.Replay10, contentDescription = null, tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("-15 sn", color = Color.White)
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Button(
                                    onClick = { viewModel.playerManager.togglePlayPause() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                ) {
                                    Text(if (player.isPlaying) "Duraklat" else "Oynat")
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                TextButton(onClick = {
                                    val target = (player.currentPosition + 15000L).coerceAtMost(totalDur)
                                    player.seekTo(target)
                                    currentPos = target
                                }) {
                                    Text("+15 sn", color = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(Icons.Default.Forward10, contentDescription = null, tint = Color.White)
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.height(6.dp))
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
                    title = { Text("Ses İzi Seçin", color = Color.White, fontWeight = FontWeight.Bold) },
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
                    Text(
                        text = if (searchQuery.isNotBlank()) "Arama: $searchQuery (${channels.size})"
                        else if (selectedGroup == "FAVORITES") "Favoriler (${channels.size})"
                        else "$selectedGroup (${channels.size})",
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
                            .clickable {
                                if (currentChannel != null) viewModel.setFullScreen(true)
                            }
                    ) {
                        if (currentChannel != null) {
                            VideoSurface(viewModel)
                            if (isBuffering) {
                                CircularProgressIndicator(
