package com.example.mybrowser

import org.mozilla.geckoview.GeckoSession

class Tab(val session: GeckoSession, val isPrivate: Boolean) {
    var url: String = ""
    var title: String = ""
    var canGoBack = false
    var canGoForward = false
    var progress = 100
    var desktop = false
    var home = true
    var secure = false
    var blocked = 0
    var readerable = false
    var groupName: String = ""
    var lastActive = System.currentTimeMillis()

    fun host(): String {
        return try {
            val h = java.net.URI(url).host ?: ""
            h.removePrefix("www.")
        } catch (_: Exception) { "" }
    }

    fun label(): String {
        if (home) return if (isPrivate) "Private tab" else "New tab"
        if (title.isNotBlank() && !title.startsWith("http")) return title
        val h = host()
        return if (h.isNotBlank()) h else (url.ifBlank { "New tab" })
    }
}

class Download(val name: String, val total: Long) {
    @Volatile var read = 0L
    @Volatile var state = 0 // 0 running, 1 paused, 2 done, 3 failed, 4 cancelled
    var uri: android.net.Uri? = null
    var stream: java.io.InputStream? = null
    var onUpdate: (() -> Unit)? = null
}
