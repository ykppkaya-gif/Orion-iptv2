package com.orion.iptv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OrionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists ORDER BY id DESC LIMIT 1")
    fun getActivePlaylist(): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists ORDER BY id DESC LIMIT 1")
    suspend fun getActivePlaylistSync(): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    suspend fun clearAllChannels()

    @Query("SELECT DISTINCT groupTitle FROM channels WHERE contentType = :type AND isHidden = 0 ORDER BY groupTitle ASC")
    fun getVisibleGroupsByType(type: String): Flow<List<String>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND groupTitle = :group AND isHidden = 0 ORDER BY id ASC")
    fun getChannelsByTypeAndGroup(type: String, group: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND isFavorite = 1 AND isHidden = 0 ORDER BY name ASC")
    fun getFavoriteChannelsByType(type: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND name LIKE '%' || :query || '%' AND isHidden = 0 LIMIT 100")
    fun searchChannelsByType(type: String, query: String): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET isFavorite = :isFav WHERE id = :channelId")
    suspend fun updateFavorite(channelId: Long, isFav: Boolean)

    @Query("UPDATE channels SET isHidden = :hidden WHERE contentType = :type AND groupTitle = :group")
    suspend fun setGroupVisibility(type: String, group: String, hidden: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE endTime < :cutoffTime")
    suspend fun deleteExpiredEpg(cutoffTime: Long)

    @Query("SELECT * FROM epg_programs WHERE channelEpgId = :epgId AND startTime <= :now AND endTime >= :now LIMIT 1")
    suspend fun getCurrentProgram(epgId: String, now: Long): EpgProgramEntity?
}
