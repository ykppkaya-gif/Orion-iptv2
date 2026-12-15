package com.orion.iptv.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["contentType", "groupTitle"]),
        Index(value = ["name"]),
        Index(value = ["epgChannelId"])
    ]
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val streamId: String,
    val name: String,
    val groupTitle: String,
    val logoUrl: String?,
    val streamUrl: String,
    val epgChannelId: String?,
    val contentType: String = "LIVE", // "LIVE", "MOVIE", "SERIES"
    val containerExtension: String = "mp4",
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val catchupDays: Int = 0,
    val lastWatched: Long = 0L,
    val savedPosition: Long = 0L
)

@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["channelEpgId", "startTime", "endTime"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channelEpgId: String,
    val title: String,
    val description: String?,
    val startTime: Long,
    val endTime: Long
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val type: String, // "XTREAM" veya "M3U"
    val serverUrl: String,
    val username: String = "",
    val password: String = "",
    val epgUrl: String = "",
    val expDate: String = "",
    val maxConnections: String = "",
    val lastUpdated: Long = System.currentTimeMillis()
)
