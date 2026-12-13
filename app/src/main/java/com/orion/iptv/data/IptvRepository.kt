package com.orion.iptv.data

import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.OrionDao
import com.orion.iptv.data.local.PlaylistEntity
import com.orion.iptv.data.parser.StreamParsers
import com.orion.iptv.data.remote.XtreamApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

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
            val service = createXtreamService(cleanUrl)
            val auth = service.authenticate(username.trim(), password.trim())

            if (auth.userInfo?.status != "Active") {
                return@withContext Result.failure(Exception("Hesap aktif değil: ${auth.userInfo?.status}"))
            }

            val categories = service.getLiveCategories(username.trim(), password.trim())
                .associate { it.categoryId to it.categoryName }

            val streams = service.getLiveStreams(username.trim(), password.trim())

            dao.clearAllChannels()

            var totalInserted = 0
            streams.chunked(500).forEach { chunk ->
                val entities = chunk.map { stream ->
                    ChannelEntity(
                        streamId = stream.streamId.toString(),
                        name = stream.name,
                        groupTitle = categories[stream.categoryId] ?: "Diğer",
                        logoUrl = stream.streamIcon,
                        streamUrl = "$cleanUrl/live/${username.trim()}/${password.trim()}/${stream.streamId}.ts",
                        epgChannelId = stream.epgChannelId,
                        catchupDays = stream.tvArchiveDuration ?: 0
                    )
                }
                dao.insertChannels(entities)
                totalInserted += entities.size
            }

            val epgUrl = "$cleanUrl/xmltv.php?username=${username.trim()}&password=${password.trim()}"
            dao.insertPlaylist(
                PlaylistEntity(
                    name = playlistName.ifBlank { "Xtream Hesabı" },
                    type = "XTREAM",
                    serverUrl = cleanUrl,
                    username = username.trim(),
                    password = password.trim(),
                    epgUrl = epgUrl
                )
            )

            Result.success(totalInserted)
        } catch (e: Exception) {
            Result.failure(e)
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
                dao.insertChannels(batch)
                count += batch.size
            }

            dao.insertPlaylist(
                PlaylistEntity(
                    name = playlistName.ifBlank { "M3U Listesi" },
                    type = "M3U",
                    serverUrl = m3uUrl.trim(),
                    epgUrl = epgUrl.trim()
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
