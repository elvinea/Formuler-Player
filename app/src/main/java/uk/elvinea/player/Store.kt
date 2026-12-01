package uk.elvinea.player

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Everything saved on the box: login, your category layout, favourites and resume points. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("player", Context.MODE_PRIVATE)

    var server: String
        get() = p.getString("server", "") ?: ""
        set(v) = p.edit().putString("server", v).apply()
    var user: String
        get() = p.getString("user", "") ?: ""
        set(v) = p.edit().putString("user", v).apply()
    var pass: String
        get() = p.getString("pass", "") ?: ""
        set(v) = p.edit().putString("pass", v).apply()
    var hls: Boolean
        get() = p.getBoolean("hls", false)
        set(v) = p.edit().putBoolean("hls", v).apply()

    val hasLogin get() = server.isNotBlank() && user.isNotBlank()

    fun signOut() = p.edit().remove("server").remove("user").remove("pass").apply()

    // ---- Category layout. type = "live" | "vod" | "series"
    fun hidden(type: String): Set<String> = p.getStringSet("hidden_$type", emptySet()) ?: emptySet()
    fun setHidden(type: String, id: String, hide: Boolean) {
        val s = hidden(type).toMutableSet()
        if (hide) s.add(id) else s.remove(id)
        p.edit().putStringSet("hidden_$type", s).apply()
    }
    fun setHiddenMany(type: String, ids: Collection<String>, hide: Boolean) {
        val s = hidden(type).toMutableSet()
        if (hide) s.addAll(ids) else s.removeAll(ids.toSet())
        p.edit().putStringSet("hidden_$type", s).apply()
    }

    fun renames(type: String): Map<String, String> {
        val o = JSONObject(p.getString("rename_$type", "{}") ?: "{}")
        return o.keys().asSequence().associateWith { o.optString(it) }
    }
    fun rename(type: String, id: String, name: String?) {
        val o = JSONObject(p.getString("rename_$type", "{}") ?: "{}")
        if (name.isNullOrBlank()) o.remove(id) else o.put(id, name.trim())
        p.edit().putString("rename_$type", o.toString()).apply()
    }

    fun order(type: String): List<String> = jsonList(p.getString("order_$type", "[]"))
    fun setOrder(type: String, ids: List<String>) =
        p.edit().putString("order_$type", JSONArray(ids).toString()).apply()

    // ---- Favourite and recent channels (stream ids, most recent first)
    fun favourites(): List<Int> = jsonList(p.getString("fav", "[]")).mapNotNull { it.toIntOrNull() }
    fun toggleFavourite(id: Int): Boolean {
        val l = favourites().toMutableList()
        val added = if (l.contains(id)) { l.remove(id); false } else { l.add(id); true }
        p.edit().putString("fav", JSONArray(l.map { it.toString() }).toString()).apply()
        return added
    }
    fun recent(): List<Int> = jsonList(p.getString("recent", "[]")).mapNotNull { it.toIntOrNull() }
    fun addRecent(id: Int) {
        val l = (listOf(id) + recent().filter { it != id }).take(12)
        p.edit().putString("recent", JSONArray(l.map { it.toString() }).toString()).apply()
    }

    // ---- My list (films "m:id", series "s:id")
    fun myList(): List<String> = jsonList(p.getString("mylist", "[]"))
    fun toggleMyList(key: String): Boolean {
        val l = myList().toMutableList()
        val added = if (l.contains(key)) { l.remove(key); false } else { l.add(0, key); true }
        p.edit().putString("mylist", JSONArray(l).toString()).apply()
        return added
    }

    // ---- Resume points. key = "movie:<id>" or "ep:<id>"
    data class Resume(val key: String, val pos: Long, val dur: Long, val title: String,
                      val subtitle: String, val image: String?, val seriesId: Int, val time: Long)

    private fun resumeJson() = JSONObject(p.getString("resume", "{}") ?: "{}")

    fun resumePos(key: String): Long = resumeJson().optJSONObject(key)?.optLong("pos") ?: 0L

    fun saveResume(key: String, pos: Long, dur: Long, title: String, subtitle: String, image: String?, seriesId: Int) {
        val o = resumeJson()
        if (dur > 0 && (pos < 30_000 || pos > dur - 120_000)) {
            o.remove(key) // barely started or basically finished
        } else {
            o.put(key, JSONObject()
                .put("pos", pos).put("dur", dur).put("title", title).put("sub", subtitle)
                .put("img", image ?: "").put("sid", seriesId).put("t", System.currentTimeMillis()))
        }
        // keep the 30 most recent
        val keys = o.keys().asSequence().toList()
        if (keys.size > 30) {
            keys.sortedBy { o.optJSONObject(it)?.optLong("t") ?: 0 }.take(keys.size - 30).forEach { o.remove(it) }
        }
        p.edit().putString("resume", o.toString()).apply()
    }

    fun resumeList(): List<Resume> {
        val o = resumeJson()
        return o.keys().asSequence().mapNotNull { k ->
            val r = o.optJSONObject(k) ?: return@mapNotNull null
            Resume(k, r.optLong("pos"), r.optLong("dur"), r.optString("title"), r.optString("sub"),
                r.optString("img").ifBlank { null }, r.optInt("sid"), r.optLong("t"))
        }.sortedByDescending { it.time }.toList()
    }

    private fun jsonList(s: String?): List<String> = try {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).map { a.optString(it) }
    } catch (e: Exception) { emptyList() }
}
