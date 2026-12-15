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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE endTimeMillis < :thresholdMillis")
    suspend fun deleteExpiredEpg(thresholdMillis: Long)

    @Query("SELECT * FROM epg_programs WHERE channelEpgId = :epgId AND startTimeMillis <= :now AND endTimeMillis >= :now LIMIT 1")
    suspend fun getCurrentProgram(epgId: String, now: Long): EpgProgramEntity?
}
