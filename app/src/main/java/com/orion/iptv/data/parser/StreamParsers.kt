package com.orion.iptv.data.parser

import com.orion.iptv.data.local.ChannelEntity
import com.orion.iptv.data.local.EpgProgramEntity
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

object StreamParsers {

    private val tvgIdRegex = Regex("""tvg-id="([^"]*)"""")
    private val tvgLogoRegex = Regex("""tvg-logo="([^"]*)"""")
    private val groupTitleRegex = Regex("""group-title="([^"]*)"""")
    private val catchupDaysRegex = Regex("""catchup-days="(\d+)"""")
    private val seriesNameHintRegex = Regex("""(?i)\b(s\d{1,2}\s*e\d{1,3}|\d{1,2}x\d{1,3}|\d{1,2}\.\s*sezon)\b""")

    private fun detectContentType(name: String, url: String, group: String): String {
        val lowerUrl = url.lowercase(Locale.ROOT)
        val lowerGroup = group.lowercase(Locale.ROOT)
        return when {
            lowerUrl.contains("/series/") ||
                lowerGroup.contains("dizi") ||
                lowerGroup.contains("series") ||
                seriesNameHintRegex.containsMatchIn(name) -> "SERIES"
            lowerUrl.contains("/movie/") ||
                lowerUrl.endsWith(".mp4") ||
                lowerUrl.endsWith(".mkv") ||
                lowerUrl.endsWith(".avi") ||
                lowerGroup.contains("film") ||
                lowerGroup.contains("vod") ||
                lowerGroup.contains("sinema") -> "MOVIE"
            else -> "LIVE"
        }
    }

    suspend fun parseM3uStream(
        inputStream: InputStream,
        onBatchReady: suspend (List<ChannelEntity>) -> Unit
    ) {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
        val batch = ArrayList<ChannelEntity>(500)

        var currentName = ""
        var currentGroup = "Genel"
        var currentLogo: String? = null
        var currentEpgId: String? = null
        var currentCatchup = 0
        var counter = 1

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue

                if (line.startsWith("#EXTINF:")) {
                    currentEpgId = tvgIdRegex.find(line)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                    currentLogo = tvgLogoRegex.find(line)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                    currentGroup = groupTitleRegex.find(line)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "Genel"
                    currentCatchup = catchupDaysRegex.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

                    val commaIndex = line.lastIndexOf(',')
                    currentName = if (commaIndex != -1 && commaIndex < line.length - 1) {
                        line.substring(commaIndex + 1).trim()
                    } else {
                        "Kanal $counter"
                    }
                } else if (!line.startsWith("#")) {
                    val cleanName = currentName.ifEmpty { "Kanal $counter" }
                    val detectedType = detectContentType(cleanName, line, currentGroup)
                    batch.add(
                        ChannelEntity(
                            streamId = counter.toString(),
                            name = cleanName,
                            groupTitle = currentGroup,
                            logoUrl = currentLogo,
                            streamUrl = line,
                            epgChannelId = currentEpgId,
                            contentType = detectedType,
                            catchupDays = currentCatchup
                        )
                    )
                    counter++

                    if (batch.size >= 500) {
                        onBatchReady(batch.toList())
                        batch.clear()
                    }
                }
            }
        }

        if (batch.isNotEmpty()) {
            onBatchReady(batch.toList())
        }
    }

    suspend fun parseXmlTvStream(
        inputStream: InputStream,
        isGzip: Boolean,
        onBatchReady: suspend (List<EpgProgramEntity>) -> Unit
    ) {
        val stream = if (isGzip) GZIPInputStream(inputStream) else inputStream
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(stream, "UTF-8")

        val dateFormat = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val dateFormatNoTz = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        fun parseXmlDate(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            return try {
                if (raw.contains(" ")) dateFormat.parse(raw)?.time ?: 0L
                else dateFormatNoTz.parse(raw.take(14))?.time ?: 0L
            } catch (e: Exception) {
                0L
            }
        }

        val batch = ArrayList<EpgProgramEntity>(500)
        var eventType = parser.eventType
        var channelId = ""
        var start = 0L
        var stop = 0L
        var title = ""
        var desc = ""

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "programme" -> {
                            channelId = parser.getAttributeValue(null, "channel") ?: ""
                            start = parseXmlDate(parser.getAttributeValue(null, "start"))
                            stop = parseXmlDate(parser.getAttributeValue(null, "stop"))
                            title = ""
                            desc = ""
                        }
                        "title" -> title = parser.nextText()
                        "desc" -> desc = parser.nextText()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "programme" && channelId.isNotEmpty() && start > 0L) {
                        batch.add(
                            EpgProgramEntity(
                                channelEpgId = channelId,
                                title = title.ifEmpty { "Program Bilgisi Yok" },
                                description = desc.takeIf { it.isNotBlank() },
                                startTime = start,
                                endTime = stop
                            )
                        )
                        if (batch.size >= 500) {
                            onBatchReady(batch.toList())
                            batch.clear()
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        if (batch.isNotEmpty()) {
            onBatchReady(batch.toList())
        }
    }
}
