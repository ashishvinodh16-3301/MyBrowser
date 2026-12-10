package com.example.mybrowser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class Entry(val title: String, val url: String, val time: Long = System.currentTimeMillis(), val folder: String = "")

class Store(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("delta2", Context.MODE_PRIVATE)

    // ---- settings ----
    var mode: Mode
        get() = Mode.values().getOrElse(p.getInt("mode", 1)) { Mode.DARK }
        set(v) = p.edit().putInt("mode", v.ordinal).apply()
    var followSystem: Boolean get() = p.getBoolean("followSystem", true); set(v) = p.edit().putBoolean("followSystem", v).apply()
    var engine: Int get() = p.getInt("engine", 0); set(v) = p.edit().putInt("engine", v).apply()
    var js: Boolean get() = p.getBoolean("js", true); set(v) = p.edit().putBoolean("js", v).apply()
    var tracking: Int get() = p.getInt("tracking", 2); set(v) = p.edit().putInt("tracking", v).apply()
    var ads: Boolean get() = p.getBoolean("ads", true); set(v) = p.edit().putBoolean("ads", v).apply()
    var gpc: Boolean get() = p.getBoolean("gpc", true); set(v) = p.edit().putBoolean("gpc", v).apply()
    var httpsOnly: Boolean get() = p.getBoolean("httpsOnly", true); set(v) = p.edit().putBoolean("httpsOnly", v).apply()
    var fingerprint: Boolean get() = p.getBoolean("fingerprint", true); set(v) = p.edit().putBoolean("fingerprint", v).apply()
    var cookieBanners: Boolean get() = p.getBoolean("cookieBanners", true); set(v) = p.edit().putBoolean("cookieBanners", v).apply()
    var webDark: Boolean get() = p.getBoolean("webDark", true); set(v) = p.edit().putBoolean("webDark", v).apply()
    var textSize: Int get() = p.getInt("textSize", 1); set(v) = p.edit().putInt("textSize", v).apply()
    var lockPrivate: Boolean get() = p.getBoolean("lockPrivate", false); set(v) = p.edit().putBoolean("lockPrivate", v).apply()
    var clearOnExit: Boolean get() = p.getBoolean("clearOnExit", false); set(v) = p.edit().putBoolean("clearOnExit", v).apply()
    var restoreTabs: Boolean get() = p.getBoolean("restoreTabs", true); set(v) = p.edit().putBoolean("restoreTabs", v).apply()
    var saveHistory: Boolean get() = p.getBoolean("saveHistory", true); set(v) = p.edit().putBoolean("saveHistory", v).apply()
    var autoplay: Boolean get() = p.getBoolean("autoplay", false); set(v) = p.edit().putBoolean("autoplay", v).apply()
    var swipeNav: Boolean get() = p.getBoolean("swipeNav", true); set(v) = p.edit().putBoolean("swipeNav", v).apply()
    var customEngine: String get() = p.getString("customEngine", "") ?: ""; set(v) = p.edit().putString("customEngine", v).apply()
    var visitsBlocked: Long get() = p.getLong("blockedTotal", 0L); set(v) = p.edit().putLong("blockedTotal", v).apply()

    // ---- lists ----
    fun list(key: String): MutableList<Entry> {
        val out = mutableListOf<Entry>()
        try {
            val arr = JSONArray(p.getString(key, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Entry(o.optString("t"), o.optString("u"), o.optLong("ts"), o.optString("f")))
            }
        } catch (_: Exception) {}
        return out
    }

    fun save(key: String, items: List<Entry>) {
        val arr = JSONArray()
        for (e in items) {
            arr.put(JSONObject().put("t", e.title).put("u", e.url).put("ts", e.time).put("f", e.folder))
        }
        p.edit().putString(key, arr.toString()).apply()
    }

    fun push(key: String, e: Entry, max: Int) {
        val l = list(key)
        l.removeAll { it.url == e.url }
        l.add(0, e)
        while (l.size > max) l.removeAt(l.size - 1)
        save(key, l)
    }

    fun remove(key: String, url: String) {
        val l = list(key)
        l.removeAll { it.url == url }
        save(key, l)
    }

    fun has(key: String, url: String): Boolean = list(key).any { it.url == url }
    fun clear(key: String) = p.edit().remove(key).apply()

    // ---- per-site rules ----
    fun siteJs(host: String): Boolean? = when (p.getInt("js:$host", -1)) { 1 -> true; 0 -> false; else -> null }
    fun setSiteJs(host: String, v: Boolean?) {
        if (v == null) p.edit().remove("js:$host").apply() else p.edit().putInt("js:$host", if (v) 1 else 0).apply()
    }
    fun siteDesktop(host: String): Boolean = p.getBoolean("desk:$host", false)
    fun setSiteDesktop(host: String, v: Boolean) = p.edit().putBoolean("desk:$host", v).apply()
    fun siteShieldOff(host: String): Boolean = p.getBoolean("shieldoff:$host", false)
    fun setSiteShieldOff(host: String, v: Boolean) = p.edit().putBoolean("shieldoff:$host", v).apply()

    // ---- session ----
    fun saveSession(urls: List<String>, active: Int) {
        p.edit().putString("session", urls.joinToString("\n")).putInt("sessionActive", active).apply()
    }
    fun session(): Pair<List<String>, Int> {
        val raw = p.getString("session", "") ?: ""
        val l = if (raw.isEmpty()) emptyList() else raw.split("\n").filter { it.isNotBlank() }
        return Pair(l, p.getInt("sessionActive", 0))
    }

    fun wipeAll() {
        val keep = mapOf(
            "mode" to mode.ordinal, "engine" to engine, "tracking" to tracking
        )
        p.edit().clear().apply()
        p.edit().putInt("mode", keep["mode"]!!).putInt("engine", keep["engine"]!!).putInt("tracking", keep["tracking"]!!).apply()
    }
}
