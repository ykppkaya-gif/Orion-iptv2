package com.orion.iptv.data

import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.OrionDao
import com.orion.iptv.data.local.PlaylistEntity
import com.orion.iptv.data.parser.StreamParsers
import com.orion.iptv.data.remote.XtreamApiService
import com.orion.iptv.data.remote.XtreamEpisode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

data class EpisodeWithUrl(
    val episode: XtreamEpisode,
    val streamUrl: String
)

class IptvRepository(private val dao: OrionDao) {

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun createXtreamService(baseUrl: String): XtreamApiService {
        val normalizedUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit.Builder()
            .baseUrl(normalizedUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(XtreamApiService::class.java)
    }

    suspend fun loginWithXtream(
        playlistName: String,
        serverUrl: String,
        username: String,
        password: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = serverUrl.trim().removeSuffix("/")
            val user = username.trim()
            val pass = password.trim()
            val service = createXtreamService(cleanUrl)
            val auth = service.authenticate(user, pass)

            if (auth.userInfo?.status != "Active") {
                return@withContext Result.failure(Exception("Hesap aktif değil: ${auth.userInfo?.status}"))
            }

            dao.clearAllChannels()
            var totalInserted = 0

            val liveCategories = runCatching { service.getLiveCategories(user, pass) }
                .getOrDefault(emptyList())
                .associate { it.categoryId to it.categoryName }
            val liveStreams = runCatching { service.getLiveStreams(user, pass) }.getOrDefault(emptyList())

            liveStreams.chunked(500).forEach { chunk ->
                val entities = chunk.map { stream ->
                    ChannelEntity(
                        streamId = stream.streamId.toString(),
                        name = stream.name,
                        groupTitle = liveCategories[stream.categoryId] ?: "Diğer",
                        logoUrl = stream.streamIcon,
                        // .ts yerine .m3u8 (HLS) — donanım çözücünün kilitlenmesini önler
                        streamUrl = "$cleanUrl/live/$user/$pass/${stream.streamId}.m3u8",
                        epgChannelId = stream.epgChannelId,
                        contentType = "LIVE",
                        catchupDays = stream.tvArchiveDuration ?: 0
                    )
                }
                dao.insertChannels(entities)
                totalInserted += entities.size
            }

            val vodCategories = runCatching { service.getVodCategories(user, pass) }
                .getOrDefault(emptyList())
                .associate { it.categoryId to it.categoryName }
            val vodStreams = runCatching { service.getVodStreams(user, pass) }.getOrDefault(emptyList())

            vodStreams.chunked(500).forEach { chunk ->
                val entities = chunk.map { vod ->
                    val ext = vod.containerExtension?.ifBlank { "mp4" } ?: "mp4"
                    ChannelEntity(
                        streamId = vod.streamId.toString(),
                        name = vod.name,
                        groupTitle = vodCategories[vod.categoryId] ?: "Filmler",
                        logoUrl = vod.streamIcon,
                        streamUrl = "$cleanUrl/movie/$user/$pass/${vod.streamId}.$ext",
                        epgChannelId = null,
                        contentType = "MOVIE",
                        containerExtension = ext
                    )
                }
                dao.insertChannels(entities)
                totalInserted += entities.size
            }

            val seriesCategories = runCatching { service.getSeriesCategories(user, pass) }
                .getOrDefault(emptyList())
                .associate { it.categoryId to it.categoryName }
            val seriesList = runCatching { service.getSeries(user, pass) }.getOrDefault(emptyList())

            seriesList.chunked(500).forEach { chunk ->
                val entities = chunk.map { series ->
                    ChannelEntity(
                        streamId = series.seriesId.toString(),
                        name = series.name,
                        groupTitle = seriesCategories[series.categoryId] ?: "Diziler",
                        logoUrl = series.cover,
                        streamUrl = "",
                        epgChannelId = null,
                        contentType = "SERIES"
                    )
                }
                dao.insertChannels(entities)
                totalInserted += entities.size
            }

            val epgUrl = "$cleanUrl/xmltv.php?username=$user&password=$pass"
            dao.insertPlaylist(
                PlaylistEntity(
                    id = 1,
                    name = playlistName.ifBlank { "Xtream Hesabı" },
                    type = "XTREAM",
                    serverUrl = cleanUrl,
                    username = user,
                    password = pass,
                    epgUrl = epgUrl,
                    expDate = auth.userInfo?.expDate.orEmpty(),
                    maxConnections = auth.userInfo?.maxConnections.orEmpty(),
                    lastUpdated = System.currentTimeMillis()
                )
            )

            Result.success(totalInserted)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSeriesEpisodes(seriesId: String): Map<String, List<EpisodeWithUrl>> =
        withContext(Dispatchers.IO) {
            try {
                val playlist = dao.getActivePlaylistSync() ?: return@withContext emptyMap()
                if (playlist.type != "XTREAM") return@withContext emptyMap()

                val service = createXtreamService(playlist.serverUrl)
                val info = service.getSeriesInfo(playlist.username, playlist.password, seriesId)
                info.episodes?.mapValues { (_, epList) ->
                    epList.map { ep ->
                        val ext = ep.containerExtension?.ifBlank { "mp4" } ?: "mp4"
                        val url = "${playlist.serverUrl}/series/${playlist.username}/${playlist.password}/${ep.id}.$ext"
                        EpisodeWithUrl(ep, url)
                    }
                } ?: emptyMap()
            } catch (e: Exception) {
                emptyMap()
            }
        }

    suspend fun loadM3uPlaylist(
        playlistName: String,
        m3uUrl: String,
        epgUrl: String = ""
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(m3uUrl.trim()).build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("M3U indirilemedi: HTTP ${response.code}"))
            }

            val bodyStream = response.body?.byteStream()
                ?: return@withContext Result.failure(Exception("Boş M3U yanıtı"))

            dao.clearAllChannels()
            var count = 0
            StreamParsers.parseM3uStream(bodyStream) { batch ->
                // M3U içindeki canlı .ts linklerini .m3u8 (HLS) yap
                val hlsBatch = batch.map { ch ->
                    if (ch.contentType == "LIVE" && ch.streamUrl.endsWith(".ts", ignoreCase = true)) {
                        ch.copy(streamUrl = ch.streamUrl.dropLast(3) + ".m3u8")
                    } else {
                        ch
                    }
                }
                dao.insertChannels(hlsBatch)
                count += hlsBatch.size
            }

            dao.insertPlaylist(
                PlaylistEntity(
                    id = 1,
                    name = playlistName.ifBlank { "M3U Listesi" },
                    type = "M3U",
                    serverUrl = m3uUrl.trim(),
                    epgUrl = epgUrl.trim(),
                    lastUpdated = System.currentTimeMillis()
                )
            )

            Result.success(count)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncEpg(epgUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (epgUrl.isBlank()) return@withContext Result.success(Unit)
            val request = Request.Builder().url(epgUrl.trim()).build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("EPG indirilemedi: HTTP ${response.code}"))
            }

            val stream = response.body?.byteStream()
                ?: return@withContext Result.failure(Exception("Boş EPG yanıtı"))

            val isGzip = epgUrl.endsWith(".gz", ignoreCase = true) ||
                    response.header("Content-Encoding")?.contains("gzip", ignoreCase = true) == true

            val sixHoursAgo = System.currentTimeMillis() - (6 * 3600 * 1000L)
            dao.deleteExpiredEpg(sixHoursAgo)

            StreamParsers.parseXmlTvStream(stream, isGzip) { batch ->
                dao.insertEpgPrograms(batch)
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
