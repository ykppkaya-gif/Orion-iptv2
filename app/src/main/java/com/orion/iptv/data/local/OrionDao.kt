package com.orion.iptv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OrionDao {

    @Query("SELECT * FROM playlists LIMIT 1")
    fun getActivePlaylist(): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists LIMIT 1")
    suspend fun getActivePlaylistSync(): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity)

    @Query(
        """
        SELECT DISTINCT groupTitle FROM channels 
        WHERE contentType = :type AND isHidden = 0 
        ORDER BY 
            CASE 
                WHEN UPPER(TRIM(groupTitle)) LIKE 'TR%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'TUR%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'TÜRK%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'ULUSAL%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'SPOR%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'HABER%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'BELGESEL%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'ÇOCUK%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'SİNEMA%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'SINEMA%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'MÜZİK%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'MUZIK%' 
                THEN 0 
                ELSE 1 
            END,
            groupTitle ASC
        """
    )
    fun getVisibleGroupsByType(type: String): Flow<List<String>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND groupTitle = :group AND isHidden = 0 ORDER BY id ASC")
    fun getChannelsByTypeAndGroup(type: String, group: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND isFavorite = 1 AND isHidden = 0 ORDER BY name ASC")
    fun getFavoriteChannelsByType(type: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND lastWatched > 0 AND isHidden = 0 ORDER BY lastWatched DESC LIMIT 100")
    fun getRecentlyWatchedByType(type: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE contentType = :type AND isHidden = 0 ORDER BY id DESC LIMIT 150")
    fun getNewlyAddedByType(type: String): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT * FROM channels 
        WHERE contentType = :type AND isHidden = 0 AND name LIKE '%' || :query || '%' 
        ORDER BY 
            CASE 
                WHEN UPPER(TRIM(groupTitle)) LIKE 'TR%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'TUR%' 
                  OR UPPER(TRIM(groupTitle)) LIKE 'TÜRK%' 
                THEN 0 
                ELSE 1 
            END,
            name ASC 
        LIMIT 200
        """
    )
    fun searchChannelsByType(type: String, query: String): Flow<List<ChannelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    suspend fun clearAllChannels()

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE id = :channelId")
    suspend fun updateFavorite(channelId: Long, isFavorite: Boolean)

    @Query("UPDATE channels SET lastWatched = :timestamp WHERE id = :channelId")
    suspend fun updateLastWatched(channelId: Long, timestamp: Long)

    @Query("UPDATE channels SET savedPosition = :positionMs, lastWatched = :timestamp WHERE id = :channelId")
    suspend fun updatePlaybackProgress(channelId: Long, positionMs: Long, timestamp: Long)

    @Query("SELECT savedPosition FROM channels WHERE id = :channelId LIMIT 1")
    suspend fun getSavedPosition(channelId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE endTime < :thresholdMillis")
    suspend fun deleteExpiredEpg(thresholdMillis: Long)

    @Query("SELECT * FROM epg_programs WHERE channelEpgId = :epgId AND startTime <= :now AND endTime >= :now LIMIT 1")
    suspend fun getCurrentProgram(epgId: String, now: Long): EpgProgramEntity?
}
