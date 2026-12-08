package com.example.data.tmdb

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CastCrewMember(
    val id: String,
    val name: String,
    val role: String,
    val avatarUrl: String
)

data class TmdbAutoFillResult(
    val title: String,
    val tmdbId: String,
    val synopsis: String,
    val castCrew: String,
    val rating: Double,
    val releaseYear: Int,
    val seasonsCount: Int,
    val episodesCount: Int,
    val posterUrl: String,
    val backdropUrl: String,
    val trailerYoutubeId: String,
    val tags: List<String>,
    val language: String,
    val isSeries: Boolean
)

data class StreamValidationResult(
    val isReachable: Boolean,
    val statusCode: Int,
    val contentType: String,
    val message: String
)

class TmdbRepository {

    companion object {
        private const val TAG = "TmdbRepository"
        private const val BASE_URL = "https://api.themoviedb.org/3"
        private const val POSTER_BASE = "https://image.tmdb.org/t/p/w500"
        private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w780"
        private const val PROFILE_BASE = "https://image.tmdb.org/t/p/w185"
        private const val PLACEHOLDER_KEY = "TMDB_API_KEY_PLACEHOLDER"
    }

    fun isConfigured(): Boolean {
        val key = BuildConfig.TMDB_API_KEY.trim()
        return key.isNotEmpty() && key != PLACEHOLDER_KEY
    }

    suspend fun scrapeByQueryOrLink(rawInput: String, preferSeries: Boolean): TmdbAutoFillResult? =
        withContext(Dispatchers.IO) {
            val apiKey = BuildConfig.TMDB_API_KEY.trim()
            val query = rawInput.trim()
            if (query.isEmpty() || apiKey.isEmpty() || apiKey == PLACEHOLDER_KEY) return@withContext null

            // Detect IMDb ID (e.g., tt1375666 or https://www.imdb.com/title/tt1375666/)
            val imdbMatch = Regex("tt\\d{6,10}").find(query)?.value
            // Detect TMDB URL (e.g., themoviedb.org/movie/27205 or themoviedb.org/tv/1399)
            val tmdbUrlMatch = Regex("themoviedb\\.org/(movie|tv)/(\\d+)").find(query)
            val pureDigits = query.toIntOrNull()

            var resolvedType = if (preferSeries) "tv" else "movie"
            var resolvedId: Int? = null

            when {
                imdbMatch != null -> {
                    val found = fetchJson("$BASE_URL/find/$imdbMatch?api_key=${encode(apiKey)}&external_source=imdb_id")
                    val movieHits = found?.optJSONArray("movie_results")
                    val tvHits = found?.optJSONArray("tv_results")
                    if (movieHits != null && movieHits.length() > 0 && (!preferSeries || tvHits == null || tvHits.length() == 0)) {
                        resolvedType = "movie"
                        resolvedId = movieHits.optJSONObject(0)?.optInt("id")
                    } else if (tvHits != null && tvHits.length() > 0) {
                        resolvedType = "tv"
                        resolvedId = tvHits.optJSONObject(0)?.optInt("id")
                    }
                }
                tmdbUrlMatch != null -> {
                    resolvedType = tmdbUrlMatch.groupValues[1]
                    resolvedId = tmdbUrlMatch.groupValues[2].toIntOrNull()
                }
                pureDigits != null -> {
                    resolvedId = pureDigits
                }
                else -> {
                    val searchJson = fetchJson("$BASE_URL/search/multi?api_key=${encode(apiKey)}&query=${encode(query)}")
                    val results = searchJson?.optJSONArray("results")
                    if (results != null) {
                        for (i in 0 until results.length()) {
                            val hit = results.optJSONObject(i) ?: continue
                            val mType = hit.optString("media_type")
                            if (mType == "movie" || mType == "tv") {
                                resolvedType = mType
                                resolvedId = hit.optInt("id")
                                break
                            }
                        }
                    }
                }
            }

            val finalId = resolvedId ?: return@withContext null
            var details = fetchJson("$BASE_URL/$resolvedType/$finalId?api_key=${encode(apiKey)}&append_to_response=credits,videos")
            if (details == null && pureDigits != null) {
                resolvedType = if (resolvedType == "movie") "tv" else "movie"
                details = fetchJson("$BASE_URL/$resolvedType/$finalId?api_key=${encode(apiKey)}&append_to_response=credits,videos")
            }
            val obj = details ?: return@withContext null

            val isSeries = resolvedType == "tv"
            val title = if (isSeries) {
                obj.optString("name").ifBlank { obj.optString("original_name") }
            } else {
                obj.optString("title").ifBlank { obj.optString("original_title") }
            }
            if (title.isBlank()) return@withContext null

            val synopsis = obj.optString("overview")
            val rating = obj.optDouble("vote_average", 8.0).coerceIn(1.0, 10.0)
            val dateStr = if (isSeries) obj.optString("first_air_date") else obj.optString("release_date")
            val year = dateStr.take(4).toIntOrNull() ?: 2026
            val seasons = if (isSeries) obj.optInt("number_of_seasons", 1).coerceAtLeast(1) else 1
            val episodes = if (isSeries) obj.optInt("number_of_episodes", 8) else 0

            val posterPath = obj.optString("poster_path")
            val backdropPath = obj.optString("backdrop_path")
            val posterUrl = if (posterPath.isNotBlank()) "$POSTER_BASE$posterPath" else ""
            val backdropUrl = if (backdropPath.isNotBlank()) "$BACKDROP_BASE$backdropPath" else posterUrl

            val castNames = ArrayList<String>()
            val credits = obj.optJSONObject("credits")
            val castArr = credits?.optJSONArray("cast")
            if (castArr != null) {
                for (i in 0 until minOf(castArr.length(), 6)) {
                    val n = castArr.optJSONObject(i)?.optString("name").orEmpty()
                    if (n.isNotBlank()) castNames.add(n)
                }
            }
            val crewArr = credits?.optJSONArray("crew")
            if (crewArr != null) {
                for (i in 0 until crewArr.length()) {
                    val c = crewArr.optJSONObject(i) ?: continue
                    if (c.optString("job").equals("Director", ignoreCase = true)) {
                        val d = c.optString("name")
                        if (d.isNotBlank()) {
                            castNames.add("Dir. $d")
                            break
                        }
                    }
                }
            }

            var trailerKey = ""
            val videosArr = obj.optJSONObject("videos")?.optJSONArray("results")
            if (videosArr != null) {
                for (i in 0 until videosArr.length()) {
                    val v = videosArr.optJSONObject(i) ?: continue
                    if (v.optString("site").equals("YouTube", ignoreCase = true)) {
                        val k = v.optString("key")
                        if (k.isNotBlank()) {
                            if (v.optString("type").equals("Trailer", ignoreCase = true)) {
                                trailerKey = k
                                break
                            } else if (trailerKey.isEmpty()) {
                                trailerKey = k
                            }
                        }
                    }
                }
            }

            val tags = ArrayList<String>()
            val genresArr = obj.optJSONArray("genres")
            if (genresArr != null) {
                for (i in 0 until genresArr.length()) {
                    val gName = genresArr.optJSONObject(i)?.optString("name").orEmpty()
                    if (gName.isNotBlank()) tags.add(gName)
                }
            }
            val origLang = obj.optString("original_language", "en").lowercase()
            val mappedLanguage = when (origLang) {
                "hi" -> {
                    tags.add("Bollywood")
                    "Hindi"
                }
                "ta" -> {
                    tags.add("South Indian")
                    "Tamil"
                }
                "te" -> {
                    tags.add("Tollywood")
                    "Telugu"
                }
                "bho" -> {
                    tags.add("Bhojpuri")
                    "Bhojpuri"
                }
                else -> {
                    tags.add("Hollywood")
                    "English"
                }
            }

            TmdbAutoFillResult(
                title = title,
                tmdbId = finalId.toString(),
                synopsis = synopsis,
                castCrew = castNames.joinToString(", "),
                rating = rating,
                releaseYear = year,
                seasonsCount = seasons,
                episodesCount = episodes,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                trailerYoutubeId = trailerKey,
                tags = tags.distinct(),
                language = mappedLanguage,
                isSeries = isSeries
            )
        }

    suspend fun validateStreamUrl(urlString: String): StreamValidationResult = withContext(Dispatchers.IO) {
        val clean = urlString.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            return@withContext StreamValidationResult(
                isReachable = false,
                statusCode = 0,
                contentType = "",
                message = "Invalid URL — must start with https://"
            )
        }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(clean).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = true
                connectTimeout = 7_000
                readTimeout = 7_000
                setRequestProperty("User-Agent", "SanFlix-Pro/1.0")
            }
            var code = connection.responseCode
            var contentType = connection.contentType.orEmpty()
            if (code == 405 || code == 403) {
                connection.disconnect()
                connection = (URL(clean).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 7_000
                    readTimeout = 7_000
                    setRequestProperty("Range", "bytes=0-1024")
                    setRequestProperty("User-Agent", "SanFlix-Pro/1.0")
                }
                code = connection.responseCode
                contentType = connection.contentType.orEmpty()
            }
            val ok = code in 200..399
            StreamValidationResult(
                isReachable = ok,
                statusCode = code,
                contentType = contentType,
                message = if (ok) "Active (HTTP $code)" else "Unreachable (HTTP $code)"
            )
        } catch (err: Exception) {
            StreamValidationResult(
                isReachable = false,
                statusCode = 0,
                contentType = "",
                message = "Error: ${err.message?.take(48) ?: "Connection failed"}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchJson(urlString: String): JSONObject? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 9_000
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                JSONObject(body)
            } else {
                Log.w(TAG, "TMDB request failed (${connection.responseCode}) for endpoint")
                null
            }
        } catch (err: Exception) {
            Log.w(TAG, "TMDB network error: ${err.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
