package uk.elvinea.player

import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

const val USER_AGENT = "FormulerPlayer/0.1"

data class Category(val id: String, val name: String)

data class LiveStream(
    val id: Int, val num: Int, val name: String, val icon: String?,
    val categoryId: String, val epgId: String?, val archive: Boolean, val archiveDays: Int
)

data class Vod(
    val id: Int, val name: String, val icon: String?, val categoryId: String,
    val rating: String, val ext: String, val added: Long
)

data class SeriesItem(
    val id: Int, val name: String, val cover: String?, val categoryId: String,
    val rating: String, val plot: String, val genre: String, val year: String, val modified: Long
)

data class Episode(
    val id: Int, val season: Int, val num: Int, val title: String, val ext: String,
    val duration: String, val image: String?, val plot: String
)

data class SeriesInfo(val plot: String, val genre: String, val year: String, val rating: String,
                      val cover: String?, val backdrop: String?, val trailer: String?,
                      val seasons: Map<Int, List<Episode>>)

data class VodInfo(val plot: String, val genre: String, val year: String, val rating: String,
                   val duration: String, val cast: String, val backdrop: String?, val trailer: String?,
                   val cover: String?)

data class Epg(val title: String, val start: Long, val end: Long, val description: String)

/** Talks to a standard Xtream Codes style server (player_api.php). */
class Xtream(val base: String, val user: String, val pass: String) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private fun get(action: String?, extra: String = ""): String {
        val url = buildString {
            append(base).append("/player_api.php?username=").append(enc(user))
            append("&password=").append(enc(pass))
            if (action != null) append("&action=").append(action)
            append(extra)
        }
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw Exception("Server replied ${r.code}")
            return r.body?.string() ?: ""
        }
    }

    fun auth() {
        val body = get(null)
        val o = try { JSONObject(body) } catch (e: Exception) { throw Exception("That doesn't look like an Xtream server") }
        val info = o.optJSONObject("user_info") ?: throw Exception("Login failed")
        if (info.optInt("auth", 0) != 1) throw Exception("Wrong username or password")
        val status = info.optString("status", "Active")
        if (!status.equals("Active", true)) throw Exception("Account status: $status")
    }

    fun categories(action: String): List<Category> = arr(get(action)).mapObjects { o ->
        Category(o.optString("category_id"), o.optString("category_name").trim())
    }

    fun liveStreams(): List<LiveStream> = arr(get("get_live_streams")).mapObjects { o ->
        LiveStream(
            id = o.optInt("stream_id"), num = o.optInt("num"), name = o.optString("name").trim(),
            icon = o.strOrNull("stream_icon"), categoryId = o.optString("category_id"),
            epgId = o.strOrNull("epg_channel_id"), archive = o.optString("tv_archive") == "1",
            archiveDays = o.optString("tv_archive_duration").toIntOrNull() ?: 0
        )
    }

    fun vodStreams(): List<Vod> = arr(get("get_vod_streams")).mapObjects { o ->
        Vod(
            id = o.optInt("stream_id"), name = o.optString("name").trim(), icon = o.strOrNull("stream_icon"),
            categoryId = o.optString("category_id"), rating = o.optString("rating").takeIf { it != "null" } ?: "",
            ext = o.strOrNull("container_extension") ?: "mp4", added = o.optString("added").toLongOrNull() ?: 0
        )
    }

    fun series(): List<SeriesItem> = arr(get("get_series")).mapObjects { o ->
        SeriesItem(
            id = o.optInt("series_id"), name = o.optString("name").trim(), cover = o.strOrNull("cover"),
            categoryId = o.optString("category_id"), rating = o.optString("rating").takeIf { it != "null" } ?: "",
            plot = o.strOrNull("plot") ?: "", genre = o.strOrNull("genre") ?: "",
            year = (o.strOrNull("releaseDate") ?: o.strOrNull("release_date") ?: "").take(4),
            modified = o.optString("last_modified").toLongOrNull() ?: 0
        )
    }

    fun vodInfo(id: Int): VodInfo {
        val o = JSONObject(get("get_vod_info", "&vod_id=$id"))
        val i = o.optJSONObject("info") ?: JSONObject()
        return VodInfo(
            plot = i.strOrNull("plot") ?: i.strOrNull("description") ?: "",
            genre = i.strOrNull("genre") ?: "",
            year = (i.strOrNull("releasedate") ?: i.strOrNull("release_date") ?: "").take(4),
            rating = i.strOrNull("rating") ?: "",
            duration = i.strOrNull("duration") ?: "",
            cast = i.strOrNull("cast") ?: i.strOrNull("actors") ?: "",
            backdrop = firstImage(i.opt("backdrop_path")),
            trailer = i.strOrNull("youtube_trailer"),
            cover = i.strOrNull("movie_image") ?: i.strOrNull("cover_big")
        )
    }

    fun seriesInfo(id: Int): SeriesInfo {
        val o = JSONObject(get("get_series_info", "&series_id=$id"))
        val i = o.optJSONObject("info") ?: JSONObject()
        val seasons = sortedMapOf<Int, List<Episode>>()
        val eps = o.opt("episodes")
        if (eps is JSONObject) {
            eps.keys().forEach { k ->
                val list = eps.optJSONArray(k) ?: return@forEach
                seasons[k.toIntOrNull() ?: 0] = list.mapObjects { e -> episode(e, k.toIntOrNull() ?: 0) }
                    .sortedBy { it.num }
            }
        } else if (eps is JSONArray) {
            for (n in 0 until eps.length()) {
                val list = eps.optJSONArray(n) ?: continue
                val eList = list.mapObjects { e -> episode(e, e.optInt("season", n + 1)) }
                if (eList.isNotEmpty()) seasons[eList.first().season] = eList.sortedBy { it.num }
            }
        }
        return SeriesInfo(
            plot = i.strOrNull("plot") ?: "", genre = i.strOrNull("genre") ?: "",
            year = (i.strOrNull("releaseDate") ?: i.strOrNull("release_date") ?: "").take(4),
            rating = i.strOrNull("rating") ?: "", cover = i.strOrNull("cover"),
            backdrop = firstImage(i.opt("backdrop_path")), trailer = i.strOrNull("youtube_trailer"),
            seasons = seasons
        )
    }

    private fun episode(e: JSONObject, season: Int): Episode {
        val info = e.optJSONObject("info") ?: JSONObject()
        return Episode(
            id = e.optString("id").toIntOrNull() ?: 0,
            season = e.optString("season").toIntOrNull() ?: season,
            num = e.optString("episode_num").toIntOrNull() ?: 0,
            title = e.optString("title").trim(),
            ext = e.strOrNull("container_extension") ?: "mp4",
            duration = info.strOrNull("duration") ?: "",
            image = info.strOrNull("movie_image"),
            plot = info.strOrNull("plot") ?: ""
        )
    }

    fun shortEpg(streamId: Int): List<Epg> {
        val o = JSONObject(get("get_short_epg", "&stream_id=$streamId&limit=3"))
        val list = o.optJSONArray("epg_listings") ?: return emptyList()
        return list.mapObjects { e ->
            Epg(
                title = b64(e.optString("title")),
                start = e.optString("start_timestamp").toLongOrNull() ?: 0,
                end = e.optString("stop_timestamp").toLongOrNull() ?: 0,
                description = b64(e.optString("description"))
            )
        }.filter { it.end > System.currentTimeMillis() / 1000 }
    }

    fun liveUrl(id: Int, hls: Boolean) = "$base/live/${enc(user)}/${enc(pass)}/$id.${if (hls) "m3u8" else "ts"}"
    fun movieUrl(v: Vod) = "$base/movie/${enc(user)}/${enc(pass)}/${v.id}.${v.ext}"
    fun episodeUrl(e: Episode) = "$base/series/${enc(user)}/${enc(pass)}/${e.id}.${e.ext}"

    /** Catch-up: play a programme from its start, if the channel keeps an archive. */
    fun catchupUrl(id: Int, startSec: Long, minutes: Int): String {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", java.util.Locale.UK)
        return "$base/timeshift/${enc(user)}/${enc(pass)}/$minutes/${f.format(java.util.Date(startSec * 1000))}/$id.ts"
    }

    companion object {
        /** Accepts "host:port", a full URL, or a pasted M3U link. Returns base URL only. */
        fun normaliseServer(input: String): String {
            var s = input.trim()
            if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
            val u = s.toHttpUrlOrNull() ?: return s.trimEnd('/')
            val port = if ((u.scheme == "http" && u.port == 80) || (u.scheme == "https" && u.port == 443)) "" else ":${u.port}"
            return "${u.scheme}://${u.host}$port"
        }

        /** Pulls username/password out of an M3U link like get.php?username=..&password=.. */
        fun parseM3u(link: String): Triple<String, String, String>? {
            var s = link.trim()
            if (!s.startsWith("http")) s = "http://$s"
            val u = s.toHttpUrlOrNull() ?: return null
            val user = u.queryParameter("username") ?: return null
            val pass = u.queryParameter("password") ?: return null
            return Triple(normaliseServer(s), user, pass)
        }

        private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
        private fun b64(s: String): String = try {
            String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
        } catch (e: Exception) { s }
    }
}

private fun arr(body: String): JSONArray = try {
    JSONArray(body)
} catch (e: Exception) {
    JSONArray()
}

private fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> {
    val out = ArrayList<T>(length())
    for (i in 0 until length()) {
        val o = optJSONObject(i) ?: continue
        try { out.add(f(o)) } catch (_: Exception) { }
    }
    return out
}

private fun JSONObject.strOrNull(k: String): String? {
    if (!has(k) || isNull(k)) return null
    val v = optString(k).trim()
    return if (v.isEmpty() || v == "null") null else v
}

private fun firstImage(v: Any?): String? = when (v) {
    is JSONArray -> if (v.length() > 0) v.optString(0).takeIf { it.isNotBlank() } else null
    is String -> v.takeIf { it.isNotBlank() }
    else -> null
}
