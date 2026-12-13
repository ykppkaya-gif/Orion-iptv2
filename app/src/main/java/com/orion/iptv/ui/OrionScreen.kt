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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.delay

@Composable
fun OrionMainScreen(viewModel: OrionViewModel) {
    val activePlaylist by viewModel.activePlaylist.collectAsState()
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
    val searchQuery by viewModel.searchQuery.collectAsState()

    var showOsd by remember { mutableStateOf(true) }

    LaunchedEffect(currentChannel, isFullScreen) {
        if (isFullScreen) {
            showOsd = true
            delay(4500)
            showOsd = false
        }
    }

    BackHandler(enabled = isFullScreen) {
        viewModel.setFullScreen(false)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16))
            .onPreviewKeyEvent { keyEvent ->
                if (isFullScreen && keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                            viewModel.switchChannelRelative(-1)
                            showOsd = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            viewModel.switchChannelRelative(1)
                            showOsd = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            showOsd = !showOsd
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
    ) {
        if (isFullScreen) {
            // TAM EKRAN OYNATICI MODU
            Box(modifier = Modifier.fillMaxSize().focusable()) {
                VideoSurface(viewModel)

                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color(0xFF38BDF8)
                    )
                }

                // Alt Bilgi Çubuğu (OSD)
                if (showOsd && currentChannel != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color(0xDD0B1120))
                            .padding(24.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = currentChannel!!.name,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = currentChannel!!.groupTitle,
                                color = Color(0xFF38BDF8),
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = currentEpg?.title ?: "Şu anki program bilgisi mevcut değil",
                            color = Color(0xFFCBD5E1),
                            fontSize = 16.sp
                        )
                        if (playerError != null) {
                            Text(text = playerError!!, color = Color(0xFFF87171), fontSize = 13.sp)
                        }
                    }
                }
            }
        } else {
            // TIVIMATE TARZI 3 SÜTUNLU ANA EKRAN
            Row(modifier = Modifier.fillMaxSize()) {
                // 1. SÜTUN: KATEGORİLER VE MENÜ
                Column(
                    modifier = Modifier
                        .width(230.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF0F172A))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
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

                    // Arama Kutusu
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        placeholder = { Text("Kanal ara...", fontSize = 12.sp, color = Color.Gray) },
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

                // 2. SÜTUN: KANAL LİSTESİ
                Column(
                    modifier = Modifier
                        .width(340.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF131C31))
                        .padding(12.dp)
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) "Arama: $searchQuery"
                        else if (selectedGroup == "FAVORITES") "Favori Kanallar (${channels.size})"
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
                                else "Bu kategoride kanal yok",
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

                // 3. SÜTUN: CANLI ÖNİZLEME VE EPG BİLGİSİ
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(16.dp)
                ) {
                    // Küçük Canlı Yayın Ekranı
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
                                    Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("İzlemek için bir kanal seçin", color = Color.Gray)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Seçili Kanal EPG ve Kontrol Kartı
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
                                    text = "Yayın Akışı: ${currentEpg?.title ?: "Bilgi bulunamadı"}",
                                    color = Color(0xFF38BDF8),
                                    fontSize = 15.sp
                                )
                                if (!currentEpg?.description.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentEpg!!.description!!,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 13.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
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

        // PLAYLIST / XTREAM KURULUM PENCERESİ
        if (showSetupDialog || (activePlaylist == null && !isLoading)) {
            PlaylistSetupDialog(
                isLoading = isLoading,
                statusMessage = statusMessage,
                canDismiss = activePlaylist != null,
                onDismiss = { viewModel.openSetupDialog(false) },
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
fun VideoSurface(viewModel: OrionViewModel) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = viewModel.playerManager.exoPlayer
                useController = false
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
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
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF1E293B))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = channel.name,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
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
    isLoading: Boolean,
    statusMessage: String?,
    canDismiss: Boolean,
    onDismiss: () -> Unit,
    onXtreamSubmit: (String, String, String, String) -> Unit,
    onM3uSubmit: (String, String, String) -> Unit
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("Orion TV") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (canDismiss && !isLoading) onDismiss() },
        containerColor = Color(0xFF0F172A),
        title = {
            Column {
                Text("IPTV Kaynağı Ekle", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tabIndex == 0,
                        onClick = { tabIndex = 0 },
                        label = { Text("Xtream Codes API") }
                    )
                    FilterChip(
                        selected = tabIndex == 1,
                        onClick = { tabIndex = 1 },
                        label = { Text("M3U Linki") }
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Liste Adı") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                if (tabIndex == 0) {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Sunucu URL (http://...)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Kullanıcı Adı") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Şifre") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                } else {
                    OutlinedTextField(
                        value = m3uUrl,
                        onValueChange = { m3uUrl = it },
                        label = { Text("M3U / M3U8 URL") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    OutlinedTextField(
                        value = epgUrl,
                        onValueChange = { epgUrl = it },
                        label = { Text("EPG XMLTV URL (İsteğe Bağlı)") },
                        singleLine = true,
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
                    Text("İptal", color = Color.Gray)
                }
            }
        }
    )
}
