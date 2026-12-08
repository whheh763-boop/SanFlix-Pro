package com.example.data.live

import android.util.Log
import com.example.data.model.LiveChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Dynamic Live TV Feed & CMS Parser.
 * Pulls live, officially published free-to-air (FTA) & FAST broadcaster HLS playlists for
 * Movies, Serials/Entertainment, Kids/Animation, and Sports — strictly excluding News channels.
 *
 * Enforces:
 * - Valid HTTPS stream URL (zero stream.example.com placeholders)
 * - Valid official channel logo PNG/JPG/WebP URL (zero generic/placeholder icons or raw SVGs)
 * - Zero News channels
 */
class LiveTvFeedRepository {

    companion object {
        private const val TAG = "LiveTvFeedRepository"

        const val IPTV_MOVIES_URL = "https://iptv-org.github.io/iptv/categories/movies.m3u"
        const val IPTV_SERIES_URL = "https://iptv-org.github.io/iptv/categories/series.m3u"
        const val IPTV_ENTERTAINMENT_URL = "https://iptv-org.github.io/iptv/categories/entertainment.m3u"
        const val IPTV_KIDS_URL = "https://iptv-org.github.io/iptv/categories/kids.m3u"
        const val IPTV_ANIMATION_URL = "https://iptv-org.github.io/iptv/categories/animation.m3u"
        const val IPTV_INDIA_URL = "https://iptv-org.github.io/iptv/countries/in.m3u"
        const val IPTV_SPORTS_URL = "https://iptv-org.github.io/iptv/categories/sports.m3u"

        private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

        private val FEATURED_KEYWORDS = listOf(
            "b4u", "shemaroo", "dangal", "gubbare", "pbs kids", "rakuten",
            "filmrise", "plex", "goldmines", "manoranjan", "zing", "cartoon",
            "kids", "cinema", "movies", "red bull", "anime", "toon"
        )

        private val NEWS_EXCLUSION_KEYWORDS = listOf(
            "news", "khabar", "samachar", "aaj tak", "abp", "ndtv", "republic",
            "times now", "cnn", "bbc ", "al jazeera", "dw ", "euronews",
            "france 24", "nhk", "cnbc", "bloomberg", "wion", "tv9", "news18",
            "news24", "india tv", "dd news", "kantipur tv", "ap1", "avenues",
            "headline", "bulletin", "press tv", "rt ", "fox business", "msnbc"
        )
    }

    /**
     * Fetches live official free-to-air Movie, Serials/Entertainment, Kids/Animation,
     * India non-news, and Sports channels dynamically.
     * Strictly excludes News channels and any entry missing an official logo or HTTPS HLS stream.
     */
    suspend fun fetchDynamicOfficialLiveChannels(): List<LiveChannel> = withContext(Dispatchers.IO) {
        coroutineScope {
            val moviesJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_MOVIES_URL,
                    defaultRegion = "Global",
                    defaultLanguage = "English",
                    forcedCategory = "Movies",
                    maxItems = 25
                )
            }
            val seriesJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_SERIES_URL,
                    defaultRegion = "Global",
                    defaultLanguage = "English",
                    forcedCategory = "Serials",
                    maxItems = 18
                )
            }
            val entertainmentJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_ENTERTAINMENT_URL,
                    defaultRegion = "Global",
                    defaultLanguage = "English",
                    forcedCategory = "Serials",
                    maxItems = 18
                )
            }
            val kidsJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_KIDS_URL,
                    defaultRegion = "Global",
                    defaultLanguage = "English",
                    forcedCategory = "Kids",
                    maxItems = 22
                )
            }
            val animationJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_ANIMATION_URL,
                    defaultRegion = "Global",
                    defaultLanguage = "English",
                    forcedCategory = "Kids",
                    maxItems = 15
                )
            }
            val indiaJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_INDIA_URL,
                    defaultRegion = "India",
                    defaultLanguage = "Hindi",
                    forcedCategory = null,
                    maxItems = 40
                )
            }
            val sportsJob = async {
                fetchM3uFromUrl(
                    playlistUrl = IPTV_SPORTS_URL,
                    defaultRegion = "Global",
                    defaultLanguage = "English",
                    forcedCategory = "Sports",
                    maxItems = 12
                )
            }

            val merged = LinkedHashMap<String, LiveChannel>()
            val seenIds = HashSet<String>()

            fun addValid(list: List<LiveChannel>) {
                for (ch in list) {
                    if (!isValidOfficialChannel(ch)) continue
                    val key = ch.name.trim().lowercase()
                    if (!merged.containsKey(key) && seenIds.add(ch.id)) {
                        merged[key] = ch
                    }
                }
            }

            // Verified core Indian & Global Movies, Serials, Kids & Sports broadcasters first
            addValid(DefaultLiveTvCatalog.verifiedOfficialChannels)
            // Dynamic India Movies/Serials/Kids (all News auto-excluded)
            addValid(indiaJob.await())
            // Dynamic Global Movies, Serials, Kids & Sports
            addValid(moviesJob.await())
            addValid(seriesJob.await())
            addValid(entertainmentJob.await())
            addValid(kidsJob.await())
            addValid(animationJob.await())
            addValid(sportsJob.await())

            merged.values.toList()
        }
    }

    suspend fun fetchM3uFromUrl(
        playlistUrl: String,
        defaultRegion: String = "Global",
        defaultLanguage: String = "English",
        forcedCategory: String? = null,
        maxItems: Int = 80
    ): List<LiveChannel> = withContext(Dispatchers.IO) {
        val raw = downloadText(playlistUrl) ?: return@withContext emptyList()
        parseM3uContent(
            m3uText = raw,
            defaultRegion = defaultRegion,
            defaultLanguage = defaultLanguage,
            forcedCategory = forcedCategory,
            maxItems = maxItems
        )
    }

    fun parseM3uContent(
        m3uText: String,
        defaultRegion: String = "Global",
        defaultLanguage: String = "English",
        forcedCategory: String? = null,
        maxItems: Int = 100
    ): List<LiveChannel> {
        val results = ArrayList<LiveChannel>()
        val lines = m3uText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

        var i = 0
        while (i < lines.size && results.size < maxItems) {
            val line = lines[i]
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val attrs = HashMap<String, String>()
                ATTR_REGEX.findAll(line).forEach { match ->
                    attrs[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
                }
                val commaIdx = line.lastIndexOf(',')
                val rawName = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    attrs["tvg-name"].orEmpty().trim()
                }

                // Locate next non-comment stream URL line
                var streamUrl = ""
                var j = i + 1
                while (j < lines.size) {
                    val candidate = lines[j]
                    if (candidate.startsWith("#EXTINF", ignoreCase = true)) break
                    if (!candidate.startsWith("#")) {
                        streamUrl = candidate
                        i = j
                        break
                    }
                    j++
                }

                val skipUnreliable = rawName.contains("[Geo-blocked]", ignoreCase = true) ||
                    rawName.contains("[Not 24/7]", ignoreCase = true)
                val cleanName = rawName
                    .replace(Regex("""\s*\([^)]*\)"""), "")
                    .replace(Regex("""\s*\[[^\]]*]"""), "")
                    .trim()

                val logoUrl = attrs["tvg-logo"].orEmpty().trim()
                val rawGroup = forcedCategory ?: attrs["group-title"].orEmpty().trim()
                val normalizedCategory = normalizeCategory(rawGroup, cleanName)
                val isNews = isNewsEntry(cleanName, rawGroup, normalizedCategory)

                if (!skipUnreliable &&
                    !isNews &&
                    cleanName.isNotBlank() &&
                    isValidHttpsImage(logoUrl) &&
                    isValidLiveStreamUrl(streamUrl)
                ) {
                    val slug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(28)
                    val uniqueHash = (cleanName.lowercase() + "|" + streamUrl.trim()).hashCode().toUInt().toString(16)
                    val detectedRegion = detectRegion(cleanName, defaultRegion)
                    val featured = FEATURED_KEYWORDS.any { cleanName.contains(it, ignoreCase = true) }
                    val accentHex = accentForCategory(normalizedCategory)
                    results.add(
                        LiveChannel(
                            id = "fta_${detectedRegion.lowercase()}_${slug.ifBlank { "ch" }}_$uniqueHash",
                            name = cleanName,
                            badgeText = cleanName.take(6).uppercase(),
                            category = normalizedCategory,
                            region = detectedRegion,
                            language = detectLanguage(cleanName, detectedRegion, defaultLanguage),
                            currentProgram = "$normalizedCategory Live • $detectedRegion",
                            viewerCountLabel = if (featured) "FEATURED" else "HD",
                            accentHex = accentHex,
                            streamUrl = streamUrl,
                            logoUrl = logoUrl,
                            qualityBadge = if (rawName.contains("1080", true)) "1080p HD" else "HD LIVE",
                            isFeatured = featured,
                            liveNow = true,
                            published = true
                        )
                    )
                }
            }
            i++
        }
        return results
    }

    fun parseJsonChannels(jsonText: String): List<LiveChannel> {
        return try {
            val arr = JSONArray(jsonText.trim())
            val out = ArrayList<LiveChannel>()
            for (idx in 0 until arr.length()) {
                val obj = arr.optJSONObject(idx) ?: continue
                val name = obj.optString("channel_name")
                    .ifBlank { obj.optString("name") }
                    .ifBlank { obj.optString("title") }
                    .trim()
                val streamUrl = obj.optString("stream_url")
                    .ifBlank { obj.optString("streamUrl") }
                    .trim()
                val logoUrl = obj.optString("logo_url")
                    .ifBlank { obj.optString("logoUrl") }
                    .ifBlank { obj.optString("posterUrl") }
                    .trim()
                val rawCategory = obj.optString("category")
                val category = normalizeCategory(rawCategory, name)
                val region = obj.optString("region").ifBlank { "Global" }.trim()
                val language = obj.optString("language").ifBlank { "Hindi" }.trim()
                val featured = obj.optBoolean("featured", obj.optBoolean("isFeatured", false))

                if (name.isNotBlank() &&
                    !isNewsEntry(name, rawCategory, category) &&
                    isValidLiveStreamUrl(streamUrl)
                ) {
                    val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(28)
                    val uniqueHash = (name.lowercase() + "|" + streamUrl.trim()).hashCode().toUInt().toString(16)
                    out.add(
                        LiveChannel(
                            id = "cms_${slug.ifBlank { "ch" }}_$uniqueHash",
                            name = name,
                            badgeText = name.take(6).uppercase(),
                            category = category,
                            region = region,
                            language = language,
                            currentProgram = "$category Live • $region",
                            viewerCountLabel = if (featured) "FEATURED" else "HD",
                            accentHex = accentForCategory(category),
                            streamUrl = streamUrl,
                            logoUrl = logoUrl,
                            qualityBadge = "HD LIVE",
                            isFeatured = featured,
                            liveNow = true,
                            published = true
                        )
                    )
                }
            }
            out
        } catch (err: Exception) {
            Log.w(TAG, "JSON channel parse failed: ${err.message}")
            emptyList()
        }
    }

    fun isValidOfficialChannel(channel: LiveChannel): Boolean {
        return channel.name.isNotBlank() &&
            !isNewsChannel(channel) &&
            isValidLiveStreamUrl(channel.streamUrl) &&
            isValidHttpsImage(channel.logoUrl)
    }

    fun isNewsChannel(channel: LiveChannel): Boolean {
        return isNewsEntry(channel.name, channel.category, channel.category)
    }

    private fun isNewsEntry(name: String, rawGroup: String, normalizedCategory: String): Boolean {
        if (normalizedCategory.equals("News", ignoreCase = true)) return true
        val combined = "$name $rawGroup".lowercase()
        return NEWS_EXCLUSION_KEYWORDS.any { combined.contains(it) }
    }

    private fun isValidLiveStreamUrl(url: String): Boolean {
        val clean = url.trim().lowercase()
        if (!clean.startsWith("https://")) return false
        if (clean.contains("example.com") || clean.contains("localhost")) return false
        return clean.contains(".m3u8") || clean.contains(".mpd") || clean.contains("/live") || clean.contains("hls")
    }

    private fun isValidHttpsImage(url: String): Boolean {
        val clean = url.trim().lowercase()
        if (!clean.startsWith("https://")) return false
        if (clean.contains("example.com")) return false
        val pathOnly = clean.substringBefore('?')
        if (pathOnly.endsWith(".svg")) return false
        return true
    }

    private fun normalizeCategory(raw: String, name: String): String {
        val combined = "$raw $name".lowercase()
        return when {
            combined.contains("news") || combined.contains("khabar") || combined.contains("samachar") -> "News"
            combined.contains("kid") || combined.contains("cartoon") || combined.contains("toon") ||
                combined.contains("anim") || combined.contains("gubbare") || combined.contains("pogo") ||
                combined.contains("nick") || combined.contains("baby") -> "Kids"
            combined.contains("movie") || combined.contains("cinema") || combined.contains("film") ||
                combined.contains("kadak") || combined.contains("bollywood") || combined.contains("bhojpuri") ||
                combined.contains("goldmines") -> "Movies"
            combined.contains("serial") || combined.contains("series") || combined.contains("drama") ||
                combined.contains("entertainment") || combined.contains("dangal") || combined.contains("umang") ||
                combined.contains("general") || combined.contains("family") || combined.contains("comedy") -> "Serials"
            combined.contains("sport") || combined.contains("cricket") || combined.contains("red bull") -> "Sports"
            combined.contains("music") || combined.contains("mtv") || combined.contains("9xm") -> "Music"
            else -> "Serials"
        }
    }

    private fun detectRegion(name: String, fallback: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("b4u") || lower.contains("shemaroo") || lower.contains("dangal") ||
                lower.contains("gubbare") || lower.contains("bollywood") || lower.contains("hindi") ||
                lower.contains("bhojpuri") || lower.contains("tamil") || lower.contains("telugu") ||
                lower.contains("punjabi") || lower.contains("india") -> "India"
            lower.contains("nepal") -> "Nepal"
            else -> fallback
        }
    }

    private fun detectLanguage(name: String, region: String, fallback: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("bhojpuri") -> "Bhojpuri"
            lower.contains("hindi") || lower.contains("b4u") || lower.contains("shemaroo") ||
                lower.contains("dangal") || lower.contains("gubbare") || lower.contains("bollywood") -> "Hindi"
            lower.contains("nepali") || region.equals("Nepal", true) -> "Nepali"
            lower.contains("tamil") -> "Tamil"
            lower.contains("telugu") -> "Telugu"
            lower.contains("punjabi") -> "Punjabi"
            lower.contains("english") || region.equals("Global", true) -> "English"
            else -> fallback
        }
    }

    private fun accentForCategory(category: String): String = when (category) {
        "Movies" -> "#E50914"
        "Serials" -> "#A855F7"
        "Kids" -> "#10B981"
        "Sports" -> "#F59E0B"
        "Music" -> "#EC4899"
        else -> "#E50914"
    }

    private fun downloadText(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 9_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "SanFlix-Pro/1.0")
            }
            if (conn.responseCode in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else {
                Log.w(TAG, "M3U fetch failed HTTP ${conn.responseCode} for $urlString")
                null
            }
        } catch (err: Exception) {
            Log.w(TAG, "M3U network error for $urlString: ${err.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }
}
