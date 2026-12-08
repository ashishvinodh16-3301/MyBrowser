package com.example.mybrowser

import android.app.DownloadManager
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.provider.MediaStore
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.URLUtil
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

class Tab(val session: GeckoSession, val isPrivate: Boolean) {
    var url: String = ""
    var title: String = ""
    var canGoBack = false
    var canGoForward = false
    var scrollY = 0
    var progress = 100
    var desktop = false
    var homeShown = true
    var needsSwitch = false
}

class Dl(val name: String, val total: Long) {
    @Volatile var read = 0L
    @Volatile var state = 0 // 0 running, 1 paused, 2 done, 3 failed, 4 cancelled
    var uri: Uri? = null
    var stream: java.io.InputStream? = null
    var onUpdate: (() -> Unit)? = null
}

class MainActivity : FragmentActivity() {
    companion object { private var runtime: GeckoRuntime? = null }

    // ---- Easy things to change ----
    private val appName = "DELTA"
    private val accent = Color.parseColor("#7C6CF0")
    private val engineNames = arrayOf("DuckDuckGo", "Google", "Bing", "Brave", "Ecosia")
    private val engineUrls = arrayOf(
        "https://duckduckgo.com/?q=",
        "https://www.google.com/search?q=",
        "https://www.bing.com/search?q=",
        "https://search.brave.com/search?q=",
        "https://www.ecosia.org/search?q="
    )
    private val fontFactors = floatArrayOf(0.85f, 1.0f, 1.3f)
    // -------------------------------

    private val tabs = mutableListOf<Tab>()
    private lateinit var cur: Tab
    private lateinit var gecko: GeckoRuntime
    private lateinit var prefs: SharedPreferences

    private var dark = true
    private var engine = 0
    private var jsOn = true
    private var track = 1
    private var gpcOn = false
    private var webTheme = true
    private var textSize = 1
    private var homeVisible = true
    private var adsOn = true
    private var lockPrivate = false
    private var unlocked = false
    private var authShowing = false
    private var inFull = false
    private var downloadsOpen = false
    private val dls = mutableListOf<Dl>()
    private lateinit var lockOverlay: FrameLayout

    private lateinit var root: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var findBar: LinearLayout
    private lateinit var findField: EditText
    private lateinit var content: FrameLayout
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var web: GeckoView
    private lateinit var progressBar: ProgressBar
    private lateinit var homeRoot: FrameLayout
    private lateinit var homeColumn: LinearLayout
    private lateinit var homeTitle: TextView
    private lateinit var homeHint: TextView
    private lateinit var homeSearch: EditText
    private lateinit var urlBar: EditText
    private lateinit var sheetRoot: FrameLayout
    private lateinit var backBtn: ImageView
    private lateinit var fwdBtn: ImageView
    private lateinit var icons: List<ImageView>
    private lateinit var tabButtons: List<TextView>

    // ---- Colours ----
    private fun isPriv(): Boolean = this::cur.isInitialized && cur.isPrivate
    private fun cBase(): Int = if (isPriv()) Color.parseColor("#140C26") else if (dark) Color.parseColor("#181825") else Color.WHITE
    private fun cCard(): Int = if (isPriv()) Color.parseColor("#1E1238") else if (dark) Color.parseColor("#1F1F30") else Color.WHITE
    private fun cField(): Int = if (isPriv()) Color.parseColor("#2E1F52") else if (dark) Color.parseColor("#2A2A3C") else Color.parseColor("#EDEDF2")
    private fun cSel(): Int = if (isPriv()) Color.parseColor("#44307A") else if (dark) Color.parseColor("#3A3560") else Color.parseColor("#E4E0FB")
    private fun cText(): Int = if (dark || isPriv()) Color.WHITE else Color.parseColor("#1B1B1F")
    private fun cHint(): Int = if (isPriv()) Color.parseColor("#A99BD0") else if (dark) Color.parseColor("#9A9AB0") else Color.parseColor("#6B6B78")

    // ---- Small helpers ----
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = radius.toFloat()
        return g
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // keep the app running if one call is refused
        }
    }

    private fun makeIcon(res: Int, desc: String): ImageView {
        val v = ImageView(this)
        v.setImageResource(res)
        v.contentDescription = desc
        v.setPadding(dp(10), dp(10), dp(10), dp(10))
        return v
    }

    private fun makeField(): EditText {
        val f = EditText(this)
        f.setSingleLine()
        f.imeOptions = EditorInfo.IME_ACTION_GO
        f.setSelectAllOnFocus(true)
        f.setPadding(dp(20), dp(8), dp(20), dp(8))
        return f
    }

    private fun makeTabButton(): TextView {
        val tv = TextView(this)
        tv.textSize = 12f
        tv.typeface = Typeface.DEFAULT_BOLD
        tv.gravity = Gravity.CENTER
        tv.contentDescription = "Tabs"
        tv.setOnClickListener { pop(it); openTabs(true) }
        return tv
    }

    private fun loadList(key: String): MutableList<String> {
        val raw = prefs.getString(key, "") ?: ""
        return if (raw.isEmpty()) mutableListOf() else raw.split("\n").toMutableList()
    }

    private fun saveList(key: String, list: List<String>) {
        prefs.edit().putString(key, list.joinToString("\n")).apply()
    }

    private fun addToList(key: String, value: String, max: Int) {
        val l = loadList(key)
        l.remove(value)
        l.add(0, value)
        while (l.size > max) {
            l.removeAt(l.size - 1)
        }
        saveList(key, l)
    }

    private fun hideKeyboard(v: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, 0)
    }

    // ---- Animations ----
    private fun nudge(v: View, dx: Float) {
        v.animate().translationX(dx).setDuration(80).withEndAction {
            v.animate().translationX(0f).setDuration(140).start()
        }.start()
    }

    private fun spin(v: View) {
        v.animate().rotationBy(360f).setDuration(600).start()
    }

    private fun pop(v: View) {
        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        v.animate().scaleX(0.8f).scaleY(0.8f).setDuration(80).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
    }

    private var breathing = false

    private fun breathe(up: Boolean) {
        if (!homeVisible) {
            breathing = false
            return
        }
        val k = if (up) 1.05f else 1f
        homeTitle.animate().scaleX(k).scaleY(k).setDuration(1800).withEndAction { breathe(!up) }.start()
    }

    private fun playHomeIntro() {
        if (!breathing) {
            breathing = true
            breathe(true)
        }
        homeColumn.alpha = 0f
        homeColumn.scaleX = 0.92f
        homeColumn.scaleY = 0.92f
        homeColumn.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
            .setInterpolator(OvershootInterpolator(0.8f)).start()
    }

    // ---- Engine settings ----
    private fun applyEngineSettings() {
        val s = gecko.settings
        safely { s.setJavaScriptEnabled(jsOn) }
        safely { s.setGlobalPrivacyControl(gpcOn) }
        safely {
            s.setAutomaticFontSizeAdjustment(false)
            s.setFontSizeFactor(fontFactors[textSize])
        }
        safely {
            val scheme = if (!webTheme) {
                GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            } else if (dark) {
                GeckoRuntimeSettings.COLOR_SCHEME_DARK
            } else {
                GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            }
            s.setPreferredColorScheme(scheme)
        }
        safely {
            val level = if (track == 0) {
                ContentBlocking.AntiTracking.NONE
            } else if (track == 2) {
                ContentBlocking.AntiTracking.STRICT
            } else {
                ContentBlocking.AntiTracking.DEFAULT
            }
            val ads = ContentBlocking.AntiTracking.AD or ContentBlocking.AntiTracking.ANALYTIC or ContentBlocking.AntiTracking.SOCIAL
            s.contentBlocking.setAntiTracking(if (adsOn) (level or ads) else level)
        }
    }

    // ---- Theme and chrome ----
    private fun applyTheme() {
        root.setBackgroundColor(cBase())
        content.setBackgroundColor(cBase())
        bar.setBackgroundColor(cBase())
        findBar.setBackgroundColor(cBase())
        homeRoot.setBackgroundColor(cBase())
        homeTitle.setTextColor(cText())
        homeHint.setTextColor(cHint())
        for (box in listOf(urlBar, homeSearch, findField)) {
            box.setTextColor(cText())
            box.setHintTextColor(cHint())
            box.background = rounded(cField(), dp(26))
        }
        for (icon in icons) {
            icon.setColorFilter(cText())
        }
        for (tb in tabButtons) {
            val g = GradientDrawable()
            g.setColor(Color.TRANSPARENT)
            g.setStroke(dp(2), cText())
            g.cornerRadius = dp(8).toFloat()
            tb.background = g
            tb.setTextColor(cText())
        }
        swipe.setProgressBackgroundColorSchemeColor(cField())
        updateNavButtons()
    }

    private fun updateHint() {
        val priv = this::cur.isInitialized && cur.isPrivate
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val hello = if (hr < 5) "Burning the midnight oil" else if (hr < 12) "Good morning" else if (hr < 17) "Good afternoon" else if (hr < 22) "Good evening" else "Late night browsing"
        homeTitle.text = if (priv) "$appName Private" else appName
        homeHint.text = if (priv) "Private tab: no history or cookies saved, screenshots blocked" else hello + "  ·  " + engineNames[engine]
        homeSearch.hint = "Search or type address"
        urlBar.hint = if (priv) "Private tab" else "Search or type address"
    }

    private fun updateTabCount() {
        val n = tabs.size.toString()
        for (tb in tabButtons) {
            if (tb.text.toString() != n) pop(tb)
            tb.text = n
        }
    }

    private fun updateNavButtons() {
        if (!this::cur.isInitialized) return
        backBtn.alpha = if (cur.canGoBack) 1f else 0.4f
        fwdBtn.alpha = if (cur.canGoForward) 1f else 0.4f
    }

    private fun updateProgress(t: Tab) {
        if (t !== cur) return
        if (t.homeShown || t.progress >= 100 || t.progress <= 0) {
            progressBar.visibility = View.GONE
        } else {
            progressBar.visibility = View.VISIBLE
            progressBar.progress = t.progress
        }
    }

    private fun applyHomeState(animate: Boolean) {
        val show = cur.homeShown
        homeVisible = show
        swipe.isEnabled = !show
        homeRoot.animate().cancel()
        if (show) {
            bar.visibility = View.GONE
            progressBar.visibility = View.GONE
            findBar.visibility = View.GONE
            homeRoot.visibility = View.VISIBLE
            if (animate) {
                homeRoot.alpha = 0f
                homeRoot.animate().alpha(1f).setDuration(220).start()
                playHomeIntro()
            } else {
                homeRoot.alpha = 1f
            }
        } else {
            bar.visibility = View.VISIBLE
            if (animate) {
                homeRoot.animate().alpha(0f).setDuration(180).withEndAction {
                    homeRoot.visibility = View.GONE
                }.start()
            } else {
                homeRoot.visibility = View.GONE
            }
        }
    }

    private fun refreshChrome() {
        applyTheme()
        if (cur.isPrivate) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        urlBar.setText(cur.url)
        applyHomeState(false)
        updateTabCount()
        updateNavButtons()
        updateProgress(cur)
        updateHint()
        swipe.isRefreshing = false
        updateLock()
    }

    private fun showHome(show: Boolean) {
        cur.homeShown = show
        applyHomeState(true)
    }

    // ---- Tabs ----
    private fun createTab(priv: Boolean): Tab {
        val settings = GeckoSessionSettings.Builder().usePrivateMode(priv).build()
        val s = GeckoSession(settings)
        val t = Tab(s, priv)
        s.setNavigationDelegate(navDelegateFor(t))
        s.setContentDelegate(contentDelegateFor(t))
        s.setProgressDelegate(progressDelegateFor(t))
        s.setScrollDelegate(scrollDelegateFor(t))
        return t
    }

    private fun switchTo(t: Tab) {
        if (inFull) {
            safely { cur.session.exitFullScreen() }
            setFullscreen(false)
        }
        if (this::cur.isInitialized && cur !== t) safely { cur.session.setActive(false) }
        cur = t
        web.releaseSession()
        web.setSession(t.session)
        safely { t.session.setActive(true) }
        refreshChrome()
    }

    private fun openNewTab(priv: Boolean, address: String?) {
        val t = createTab(priv)
        t.session.open(gecko)
        tabs.add(t)
        switchTo(t)
        if (address != null) loadInTab(t, address)
    }

    private fun closeTab(t: Tab) {
        if (!t.isPrivate && t.url.isNotEmpty()) addToList("closed", t.url, 15)
        val idx = tabs.indexOf(t)
        if (t === cur) web.releaseSession()
        tabs.remove(t)
        if (t.session.isOpen) t.session.close()
        if (tabs.isEmpty()) {
            openNewTab(false, null)
        } else if (t === cur) {
            switchTo(tabs[minOf(idx, tabs.size - 1)])
        }
        updateTabCount()
    }

    private fun loadInTab(t: Tab, address: String) {
        t.url = address
        t.homeShown = false
        t.progress = 5
        t.session.loadUri(address)
        if (t === cur) {
            urlBar.setText(address)
            applyHomeState(true)
            updateProgress(t)
        }
    }

    private fun adoptUrl(t: Tab, u: String, record: Boolean) {
        if (u.startsWith("data:")) return
        t.url = u
        if (u.isNotEmpty() && u != "about:blank") {
            t.homeShown = false
            if (record && !t.isPrivate && u.startsWith("http")) addToList("history", u, 100)
        }
    }

    private fun tabChanged(t: Tab) {
        if (t.needsSwitch) {
            if (!t.homeShown) {
                t.needsSwitch = false
                switchTo(t)
            }
            return
        }
        updateTabCount()
        if (t === cur) {
            if (!urlBar.hasFocus()) urlBar.setText(t.url)
            if (t.homeShown != homeVisible) applyHomeState(true)
            updateNavButtons()
        }
    }

    // ---- GeckoView delegates (one set per tab) ----
    private fun navDelegateFor(t: Tab): GeckoSession.NavigationDelegate {
        return object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                adoptUrl(t, url ?: "", true)
                tabChanged(t)
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                t.canGoBack = canGoBack
                if (t === cur) updateNavButtons()
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                t.canGoForward = canGoForward
                if (t === cur) updateNavButtons()
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                t.progress = 100
                return GeckoResult.fromValue(errorPage(uri))
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val nt = createTab(t.isPrivate)
                nt.needsSwitch = true
                tabs.add(nt)
                updateTabCount()
                return GeckoResult.fromValue(nt.session)
            }
        }
    }

    private fun contentDelegateFor(t: Tab): GeckoSession.ContentDelegate {
        return object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                t.title = title ?: ""
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                startDownload(response)
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                if (t === cur) setFullscreen(fullScreen)
            }
        }
    }

    private fun progressDelegateFor(t: Tab): GeckoSession.ProgressDelegate {
        return object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                t.progress = 5
                adoptUrl(t, url, false)
                tabChanged(t)
                updateProgress(t)
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                t.progress = 100
                if (t === cur) swipe.isRefreshing = false
                updateProgress(t)
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                t.progress = progress
                updateProgress(t)
            }
        }
    }

    private fun scrollDelegateFor(t: Tab): GeckoSession.ScrollDelegate {
        return object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                t.scrollY = scrollY
            }
        }
    }

    // ---- Custom error page ----
    private fun errorPage(uri: String?): String {
        val bg = if (dark) "#181825" else "#FFFFFF"
        val fg = if (dark) "#FFFFFF" else "#1B1B1F"
        val sub = if (dark) "#9A9AB0" else "#6B6B78"
        val safe = (uri ?: "")
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
        val html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>" +
            "<body style='margin:0;background:$bg;color:$fg;font-family:sans-serif;text-align:center'>" +
            "<div style='padding:96px 28px'>" +
            "<div style='font-size:64px;font-weight:700;color:#7C6CF0'>$appName</div>" +
            "<h2 style='margin:14px 0 6px'>Can&#39;t reach this page</h2>" +
            "<p style='color:$sub;word-break:break-all'>$safe</p>" +
            "<p style='color:$sub'>Check your internet connection or the address, then try again.</p>" +
            "<a href='$safe' style='display:inline-block;margin-top:18px;padding:14px 32px;border-radius:30px;background:#7C6CF0;color:#fff;text-decoration:none;font-weight:600'>Try again</a>" +
            "</div></body></html>"
        return "data:text/html;charset=utf-8," + Uri.encode(html)
    }

    // ---- Address handling ----
    private fun toAddress(input: String): String {
        val text = input.trim()
        return if (text.startsWith("http://") || text.startsWith("https://")) {
            text
        } else if (text.contains(" ") || !text.contains(".")) {
            engineUrls[engine] + java.net.URLEncoder.encode(text, "UTF-8")
        } else {
            "https://$text"
        }
    }

    private fun go(input: String, from: View) {
        val text = input.trim()
        if (text.isEmpty()) return
        loadInTab(cur, toAddress(text))
        homeSearch.setText("")
        from.clearFocus()
        hideKeyboard(from)
    }

    private fun onGo(box: EditText) {
        box.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                go(box.text.toString(), box)
                true
            } else {
                false
            }
        }
    }

    // ---- Page actions ----
    private fun addBookmark() {
        if (cur.url.isEmpty()) {
            toast("Open a page first")
            return
        }
        addToList("bookmarks", cur.url, 500)
        closeSheet()
        toast("Bookmark added")
    }

    private fun sharePage() {
        if (cur.url.isEmpty()) {
            toast("Open a page first")
            return
        }
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_TEXT, cur.url)
        closeSheet()
        startActivity(Intent.createChooser(send, "Share page"))
    }

    private fun copyLink() {
        if (cur.url.isEmpty()) {
            toast("Open a page first")
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("link", cur.url))
        closeSheet()
        toast("Link copied")
    }

    private fun setDesktop(on: Boolean) {
        cur.desktop = on
        safely {
            val mode = if (on) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            cur.session.settings.setUserAgentMode(mode)
        }
        if (!cur.homeShown) cur.session.reload()
    }

    private fun startFind() {
        closeSheet()
        if (cur.homeShown) {
            toast("Open a page first")
            return
        }
        findBar.visibility = View.VISIBLE
        findField.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(findField, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeFind() {
        safely { cur.session.finder.clear() }
        findBar.visibility = View.GONE
        findField.setText("")
        hideKeyboard(findField)
    }

    private fun doFind(forward: Boolean) {
        val q = findField.text.toString()
        if (q.isEmpty()) return
        safely {
            val dir = if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS
            cur.session.finder.find(q, dir or GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL)
        }
    }

    // ---- Downloads ----
    private fun hdr(r: WebResponse, key: String): String? {
        return r.headers.entries.firstOrNull { it.key.equals(key, true) }?.value
    }

    private fun startDownload(response: WebResponse) {
        val stream = response.body
        if (stream == null) {
            toast("This file can't be downloaded")
            return
        }
        val type = hdr(response, "Content-Type")
        val disp = hdr(response, "Content-Disposition")
        val len = hdr(response, "Content-Length")?.trim()?.toLongOrNull() ?: -1L
        val name = URLUtil.guessFileName(response.uri, disp, type)
        val mime = type?.substringBefore(";")?.trim() ?: "application/octet-stream"
        val d = Dl(name, len)
        d.stream = stream
        dls.add(0, d)
        toast("Downloading $name")
        Thread {
            var item: Uri? = null
            var out: java.io.OutputStream? = null
            try {
                val cv = ContentValues()
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime)
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1)
                val target = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                    ?: throw java.io.IOException("no file")
                item = target
                val os = contentResolver.openOutputStream(target)
                    ?: throw java.io.IOException("cannot write")
                out = os
                val buf = ByteArray(32768)
                var last = 0L
                while (true) {
                    while (d.state == 1) Thread.sleep(200)
                    if (d.state == 4) break
                    val n = stream.read(buf)
                    if (n < 0) break
                    os.write(buf, 0, n)
                    d.read += n
                    val now = System.currentTimeMillis()
                    if (now - last > 300) {
                        last = now
                        runOnUiThread { tickDownload(d) }
                    }
                }
                os.close()
                if (d.state == 4) {
                    contentResolver.delete(target, null, null)
                } else {
                    val done = ContentValues()
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    contentResolver.update(target, done, null, null)
                    d.uri = target
                    d.state = 2
                }
            } catch (e: Exception) {
                if (d.state != 4) d.state = 3
                try {
                    out?.close()
                } catch (x: Exception) {
                    // ignore
                }
                try {
                    val it2 = item
                    if (it2 != null) contentResolver.delete(it2, null, null)
                } catch (x: Exception) {
                    // ignore
                }
            }
            try {
                stream.close()
            } catch (x: Exception) {
                // ignore
            }
            runOnUiThread {
                if (d.state == 2) {
                    dls.remove(d)
                    addToList("downloads", d.uri.toString() + "|" + name, 100)
                    toast("Downloaded $name")
                } else if (d.state == 4) {
                    dls.remove(d)
                } else {
                    toast("Download failed: $name")
                }
                dlChanged()
            }
        }.start()
    }

    private fun tickDownload(d: Dl) {
        if (downloadsOpen) d.onUpdate?.invoke()
    }

    private fun dlChanged() {
        if (downloadsOpen) openDownloads(false)
    }

    private fun toggleDl(d: Dl) {
        if (d.state == 0) {
            d.state = 1
        } else if (d.state == 1) {
            d.state = 0
        }
        openDownloads(false)
    }

    private fun cancelDl(d: Dl) {
        if (d.state == 0 || d.state == 1) {
            d.state = 4
            safely { d.stream?.close() }
        }
        dls.remove(d)
        openDownloads(false)
    }

    private fun openDownloaded(uri: Uri) {
        try {
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(uri, contentResolver.getType(uri))
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        } catch (e: Exception) {
            toast("No app can open this file")
        }
    }

    private fun renderDl(d: Dl, pb: ProgressBar, status: TextView) {
        if (d.total > 0) {
            pb.isIndeterminate = false
            pb.progress = (d.read * 1000 / d.total).toInt().coerceAtMost(1000)
        } else {
            pb.isIndeterminate = d.state == 0
        }
        val got = android.text.format.Formatter.formatShortFileSize(this, d.read)
        val more = if (d.total > 0) {
            " of " + android.text.format.Formatter.formatShortFileSize(this, d.total) +
                " (" + (d.read * 100 / d.total).coerceAtMost(100L) + "%)"
        } else {
            ""
        }
        status.text = when (d.state) {
            1 -> "Paused  ·  " + got + more
            3 -> "Failed"
            else -> got + more
        }
    }

    private fun downloadRow(d: Dl): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(10), dp(4), dp(12))
        card.background = rounded(cField(), dp(16))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = d.name
        title.textSize = 15f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setSingleLine()
        title.ellipsize = TextUtils.TruncateAt.END
        title.setTextColor(cText())
        top.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        if (d.state == 0 || d.state == 1) {
            val pp = makeIcon(if (d.state == 1) R.drawable.ic_play else R.drawable.ic_pause, "Pause or resume")
            pp.setColorFilter(cText())
            pp.setOnClickListener { toggleDl(d) }
            top.addView(pp, LinearLayout.LayoutParams(dp(40), dp(40)))
        }
        val x = makeIcon(R.drawable.ic_close, "Cancel")
        x.setColorFilter(cHint())
        x.setOnClickListener { cancelDl(d) }
        top.addView(x, LinearLayout.LayoutParams(dp(40), dp(40)))
        card.addView(top)

        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        pb.max = 1000
        pb.progressTintList = ColorStateList.valueOf(accent)
        val pbLp = LinearLayout.LayoutParams(-1, dp(6))
        pbLp.setMargins(0, dp(4), dp(12), dp(6))
        card.addView(pb, pbLp)

        val status = TextView(this)
        status.textSize = 12f
        status.setTextColor(cHint())
        card.addView(status)

        d.onUpdate = { renderDl(d, pb, status) }
        renderDl(d, pb, status)

        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(4), 0, dp(4))
        card.layoutParams = lp
        return card
    }

    // ---- Fullscreen video ----
    private fun setFullscreen(on: Boolean) {
        inFull = on
        val c = WindowInsetsControllerCompat(window, window.decorView)
        if (on) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bar.visibility = View.GONE
            findBar.visibility = View.GONE
            progressBar.visibility = View.GONE
            swipe.isEnabled = false
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            applyHomeState(false)
            updateProgress(cur)
            swipe.isEnabled = !cur.homeShown
        }
    }

    // ---- Private tab lock ----
    private fun authFlags(): Int {
        val bm = BiometricManager.from(this)
        val combo = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (bm.canAuthenticate(combo) == BiometricManager.BIOMETRIC_SUCCESS) return combo
        val weak = BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (bm.canAuthenticate(weak) == BiometricManager.BIOMETRIC_SUCCESS) return weak
        return 0
    }

    private fun askUnlock() {
        if (authShowing) return
        val flags = authFlags()
        if (flags == 0) {
            toast("Set up a fingerprint or screen lock in phone settings")
            return
        }
        authShowing = true
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authShowing = false
                unlocked = true
                updateLock()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authShowing = false
            }
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock private tabs")
            .setAllowedAuthenticators(flags)
        if ((flags and BiometricManager.Authenticators.DEVICE_CREDENTIAL) == 0) {
            info.setNegativeButtonText("Cancel")
        }
        prompt.authenticate(info.build())
    }

    private fun updateLock() {
        val locked = lockPrivate && cur.isPrivate && !unlocked
        if (locked) {
            lockOverlay.visibility = View.VISIBLE
            bar.visibility = View.GONE
            findBar.visibility = View.GONE
            if (sheetRoot.visibility == View.VISIBLE) {
                sheetRoot.visibility = View.GONE
                sheetRoot.removeAllViews()
            }
            askUnlock()
        } else if (lockOverlay.visibility == View.VISIBLE) {
            lockOverlay.visibility = View.GONE
            applyHomeState(false)
        }
    }

    private fun leavePrivate() {
        val normal = tabs.firstOrNull { !it.isPrivate }
        if (normal != null) switchTo(normal) else openNewTab(false, null)
    }

    // ---- Links from other apps ----
    private fun handleIntent(i: Intent?) {
        val data = i?.data ?: return
        val sch = data.scheme ?: return
        if (sch == "http" || sch == "https") {
            openNewTab(false, data.toString())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (this::cur.isInitialized) updateLock()
    }

    override fun onStop() {
        unlocked = false
        super.onStop()
    }

    // ---- Pop-up sheet ----
    private fun openSheet(title: String, animate: Boolean, build: (LinearLayout) -> Unit) {
        downloadsOpen = false
        sheetRoot.removeAllViews()

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.isClickable = true
        card.setPadding(dp(20), dp(14), dp(20), dp(14))
        card.background = rounded(cCard(), dp(28))

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val heading = TextView(this)
        heading.text = title
        heading.textSize = 22f
        heading.typeface = Typeface.DEFAULT_BOLD
        heading.setTextColor(cText())
        val close = makeIcon(R.drawable.ic_close, "Close")
        close.setColorFilter(cText())
        close.setOnClickListener { closeSheet() }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        card.addView(header, LinearLayout.LayoutParams(-1, -2))

        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        build(body)
        if (animate) {
            for (i in 0 until minOf(body.childCount, 14)) {
                val c = body.getChildAt(i)
                c.alpha = 0f
                c.translationY = dp(18).toFloat()
                c.animate().alpha(1f).translationY(0f).setStartDelay(80L + i * 35L).setDuration(280).start()
            }
        }
        val scroll = ScrollView(this)
        scroll.addView(body, FrameLayout.LayoutParams(-1, -2))
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val height = (resources.displayMetrics.heightPixels * 0.82f).toInt()
        val lp = FrameLayout.LayoutParams(-1, height, Gravity.CENTER)
        lp.setMargins(dp(12), dp(12), dp(12), dp(12))
        sheetRoot.addView(card, lp)

        sheetRoot.visibility = View.VISIBLE
        if (animate) {
            sheetRoot.alpha = 0f
            card.scaleX = 0.9f
            card.scaleY = 0.9f
            card.translationY = dp(40).toFloat()
            sheetRoot.animate().alpha(1f).setDuration(180).start()
            card.animate().scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(280).setInterpolator(OvershootInterpolator(0.9f)).start()
        } else {
            sheetRoot.alpha = 1f
        }
    }

    private fun closeSheet() {
        downloadsOpen = false
        sheetRoot.animate().alpha(0f).setDuration(160).withEndAction {
            sheetRoot.visibility = View.GONE
            sheetRoot.removeAllViews()
        }.start()
    }

    // ---- Sheet building blocks ----
    private fun sectionLabel(text: String): TextView {
        val t = TextView(this)
        t.text = text.uppercase()
        t.textSize = 12f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(cHint())
        t.setPadding(dp(4), dp(20), 0, dp(8))
        return t
    }

    private fun emptyNote(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 15f
        t.setTextColor(cHint())
        t.setPadding(dp(4), dp(12), 0, 0)
        return t
    }

    private fun pillButton(label: String, filled: Boolean, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = label
        b.textSize = 15f
        b.typeface = Typeface.DEFAULT_BOLD
        b.gravity = Gravity.CENTER
        b.setTextColor(if (filled) Color.WHITE else cText())
        b.background = rounded(if (filled) accent else cField(), dp(24))
        b.setOnClickListener { pop(it); onClick() }
        return b
    }

    private fun segmented(
        labels: List<String>,
        iconRes: List<Int>?,
        selected: Int,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.background = rounded(cField(), dp(24))
        row.setPadding(dp(4), dp(4), dp(4), dp(4))
        for (i in labels.indices) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.HORIZONTAL
            item.gravity = Gravity.CENTER
            val sel = i == selected
            if (sel) item.background = rounded(accent, dp(20))
            val fg = if (sel) Color.WHITE else cText()
            if (iconRes != null) {
                val iv = ImageView(this)
                iv.setImageResource(iconRes[i])
                iv.setColorFilter(fg)
                item.addView(iv, LinearLayout.LayoutParams(dp(20), dp(20)))
            }
            val tv = TextView(this)
            tv.text = labels[i]
            tv.textSize = 14f
            tv.setTextColor(fg)
            if (iconRes != null) tv.setPadding(dp(8), 0, 0, 0)
            item.addView(tv)
            item.setOnClickListener { pop(it); onPick(i) }
            row.addView(item, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        return row
    }

    private fun toggleRow(
        label: String,
        sub: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(4), dp(10), dp(4), dp(10))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val t = TextView(this)
        t.text = label
        t.textSize = 16f
        t.setTextColor(cText())
        val s = TextView(this)
        s.text = sub
        s.textSize = 12f
        s.setTextColor(cHint())
        col.addView(t)
        col.addView(s)
        val sw = Switch(this)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(sw)
        return row
    }

    private fun actionRow(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(14), dp(16), dp(14))
        row.background = rounded(cField(), dp(16))
        val iv = ImageView(this)
        iv.setImageResource(iconRes)
        iv.setColorFilter(cText())
        row.addView(iv, LinearLayout.LayoutParams(dp(22), dp(22)))
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(cText())
        tv.setPadding(dp(14), 0, 0, 0)
        row.addView(tv)
        row.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(5), 0, dp(5))
        row.layoutParams = lp
        return row
    }

    private fun optionRow(label: String, selected: Boolean, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(14), dp(16), dp(14))
        row.background = rounded(cField(), dp(16))
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(if (selected) accent else cText())
        if (selected) tv.typeface = Typeface.DEFAULT_BOLD
        row.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
        if (selected) {
            val iv = ImageView(this)
            iv.setImageResource(R.drawable.ic_check)
            iv.setColorFilter(accent)
            row.addView(iv, LinearLayout.LayoutParams(dp(22), dp(22)))
        }
        row.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(4), 0, dp(4))
        row.layoutParams = lp
        return row
    }

    // a row with two text lines, a click action and a small icon button on the right
    private fun listRow(
        line1: String,
        line2: String,
        selected: Boolean,
        iconRes: Int,
        onClick: () -> Unit,
        onIcon: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(6), dp(4), dp(6))
        row.background = rounded(if (selected) cSel() else cField(), dp(16))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val a = TextView(this)
        a.text = line1
        a.textSize = 15f
        a.typeface = Typeface.DEFAULT_BOLD
        a.setSingleLine()
        a.ellipsize = TextUtils.TruncateAt.END
        a.setTextColor(cText())
        col.addView(a)
        if (line2.isNotEmpty()) {
            val b = TextView(this)
            b.text = line2
            b.textSize = 12f
            b.setSingleLine()
            b.ellipsize = TextUtils.TruncateAt.END
            b.setTextColor(cHint())
            col.addView(b)
        }
        val ic = makeIcon(iconRes, "Action")
        ic.setColorFilter(cHint())
        ic.setOnClickListener { onIcon() }
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(ic, LinearLayout.LayoutParams(dp(40), dp(40)))
        row.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(4), 0, dp(4))
        row.layoutParams = lp
        return row
    }

    // ---- Sheets ----
    private fun openMenu() {
        openSheet("Menu", true) { body ->
            body.addView(sectionLabel("Tabs"))
            body.addView(actionRow(R.drawable.ic_plus, "New tab") { closeSheet(); openNewTab(false, null) })
            body.addView(actionRow(R.drawable.ic_lock, "New private tab") { closeSheet(); openNewTab(true, null) })
            body.addView(actionRow(R.drawable.ic_home, "Home page") { closeSheet(); showHome(true) })
            body.addView(sectionLabel("This page"))
            body.addView(actionRow(R.drawable.ic_star, "Add bookmark") { addBookmark() })
            body.addView(actionRow(R.drawable.ic_search, "Find in page") { startFind() })
            body.addView(toggleRow("Desktop site", "Ask for the full computer version", cur.desktop) { v -> setDesktop(v) })
            body.addView(actionRow(R.drawable.ic_share, "Share page") { sharePage() })
            body.addView(actionRow(R.drawable.ic_copy, "Copy link") { copyLink() })
            body.addView(sectionLabel("Library"))
            body.addView(actionRow(R.drawable.ic_list, "Bookmarks") { openList("Bookmarks", "bookmarks", true) })
            body.addView(actionRow(R.drawable.ic_clock, "History") { openList("History", "history", true) })
            body.addView(actionRow(R.drawable.ic_download, "Downloads") { openDownloads(true) })
            body.addView(actionRow(R.drawable.ic_sliders, "Settings") { openSettings(true) })
        }
    }

    private fun openTabs(animate: Boolean) {
        openSheet("Tabs", animate) { body ->
            val buttons = LinearLayout(this)
            buttons.orientation = LinearLayout.HORIZONTAL
            val newBtn = pillButton("New tab", true) { closeSheet(); openNewTab(false, null) }
            val privBtn = pillButton("Private tab", false) { closeSheet(); openNewTab(true, null) }
            val lp1 = LinearLayout.LayoutParams(0, dp(48), 1f)
            lp1.setMargins(0, dp(10), dp(6), dp(6))
            val lp2 = LinearLayout.LayoutParams(0, dp(48), 1f)
            lp2.setMargins(dp(6), dp(10), 0, dp(6))
            buttons.addView(newBtn, lp1)
            buttons.addView(privBtn, lp2)
            body.addView(buttons)

            body.addView(sectionLabel("Open tabs (" + tabs.size + ")"))
            for (t in tabs) {
                val name = if (t.title.isNotEmpty()) t.title else if (t.url.isNotEmpty()) t.url else "New tab"
                val sub = (if (t.isPrivate) "Private  " else "") + t.url
                body.addView(
                    listRow(name, sub, t === cur, R.drawable.ic_close,
                        { closeSheet(); switchTo(t) },
                        { closeTab(t); openTabs(false) })
                )
            }

            val closed = loadList("closed")
            if (closed.isNotEmpty()) {
                body.addView(sectionLabel("Recently closed"))
                for (url in closed.take(10)) {
                    body.addView(
                        listRow(url, "", false, R.drawable.ic_trash,
                            {
                                val l = loadList("closed")
                                l.remove(url)
                                saveList("closed", l)
                                closeSheet()
                                openNewTab(false, url)
                            },
                            {
                                val l = loadList("closed")
                                l.remove(url)
                                saveList("closed", l)
                                openTabs(false)
                            })
                    )
                }
            }
        }
    }

    private fun openList(title: String, key: String, animate: Boolean) {
        openSheet(title, animate) { body ->
            val items = loadList(key)
            if (items.isEmpty()) body.addView(emptyNote("Nothing here yet"))
            for (url in items) {
                body.addView(
                    listRow(url, "", false, R.drawable.ic_trash,
                        { closeSheet(); loadInTab(cur, url) },
                        {
                            val l = loadList(key)
                            l.remove(url)
                            saveList(key, l)
                            openList(title, key, false)
                        })
                )
            }
        }
    }

    private fun openDownloads(animate: Boolean) {
        openSheet("Downloads", animate) { body ->
            body.addView(actionRow(R.drawable.ic_download, "Open Downloads app") {
                try {
                    startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                } catch (e: Exception) {
                    toast("Can't open Downloads")
                }
            })
            val saved = loadList("downloads")
            if (dls.isEmpty() && saved.isEmpty()) body.addView(emptyNote("No downloads yet"))
            for (d in dls) {
                body.addView(downloadRow(d))
            }
            for (entry in saved) {
                val u = entry.substringBefore("|")
                val name = entry.substringAfter("|")
                if (!u.startsWith("content:")) continue
                body.addView(
                    listRow(name, "Done. Tap to open", false, R.drawable.ic_trash,
                        { openDownloaded(Uri.parse(u)) },
                        {
                            val l = loadList("downloads")
                            l.remove(entry)
                            saveList("downloads", l)
                            openDownloads(false)
                        })
                )
            }
        }
        downloadsOpen = true
    }

    private fun openSettings(animate: Boolean) {
        openSheet("Settings", animate) { body ->
            body.addView(sectionLabel("Appearance"))
            body.addView(
                segmented(
                    listOf("Light", "Dark"),
                    listOf(R.drawable.ic_sun, R.drawable.ic_moon),
                    if (dark) 1 else 0
                ) { pick ->
                    dark = pick == 1
                    prefs.edit().putBoolean("dark", dark).apply()
                    applyTheme()
                    applyEngineSettings()
                    openSettings(false)
                }
            )
            body.addView(
                toggleRow("Web pages follow theme", "Ask sites for their dark or light version", webTheme) { v ->
                    webTheme = v
                    prefs.edit().putBoolean("webTheme", v).apply()
                    applyEngineSettings()
                }
            )

            body.addView(sectionLabel("Search engine"))
            for (i in engineNames.indices) {
                body.addView(
                    optionRow(engineNames[i], i == engine) {
                        engine = i
                        prefs.edit().putInt("engine", i).apply()
                        updateHint()
                        openSettings(false)
                    }
                )
            }

            body.addView(sectionLabel("Privacy"))
            body.addView(
                toggleRow("JavaScript", "Turn off to block scripts. Some sites may break.", jsOn) { v ->
                    jsOn = v
                    prefs.edit().putBoolean("js", v).apply()
                    applyEngineSettings()
                    if (!cur.homeShown) cur.session.reload()
                }
            )
            body.addView(
                toggleRow("Do Not Track signal", "Ask sites not to sell or share your data", gpcOn) { v ->
                    gpcOn = v
                    prefs.edit().putBoolean("gpc", v).apply()
                    applyEngineSettings()
                }
            )
            body.addView(
                toggleRow("Ad blocker", "Blocks known ad, analytics and social trackers. Pages load faster.", adsOn) { v ->
                    adsOn = v
                    prefs.edit().putBoolean("ads", v).apply()
                    applyEngineSettings()
                    if (!cur.homeShown) cur.session.reload()
                }
            )
            body.addView(
                toggleRow("Lock private tabs", "Ask for fingerprint or screen lock to open them", lockPrivate) { v ->
                    if (v && authFlags() == 0) {
                        toast("Set up a fingerprint or screen lock in phone settings first")
                        openSettings(false)
                    } else {
                        lockPrivate = v
                        unlocked = true
                        prefs.edit().putBoolean("lockPrivate", v).apply()
                        updateLock()
                    }
                }
            )
            body.addView(sectionLabel("Tracker blocking"))
            body.addView(
                segmented(listOf("Off", "Standard", "Strict"), null, track) { pick ->
                    track = pick
                    prefs.edit().putInt("track", pick).apply()
                    applyEngineSettings()
                    openSettings(false)
                }
            )

            body.addView(sectionLabel("Text size"))
            body.addView(
                segmented(listOf("Small", "Normal", "Large"), null, textSize) { pick ->
                    textSize = pick
                    prefs.edit().putInt("textSize", pick).apply()
                    applyEngineSettings()
                    openSettings(false)
                }
            )

            body.addView(sectionLabel("Data"))
            body.addView(actionRow(R.drawable.ic_trash, "Clear history") {
                saveList("history", emptyList())
                toast("History cleared")
            })
            body.addView(actionRow(R.drawable.ic_trash, "Clear bookmarks") {
                saveList("bookmarks", emptyList())
                toast("Bookmarks cleared")
            })
            body.addView(actionRow(R.drawable.ic_trash, "Clear recently closed tabs") {
                saveList("closed", emptyList())
                toast("Cleared")
            })
            body.addView(actionRow(R.drawable.ic_trash, "Clear downloads list") {
                saveList("downloads", emptyList())
                toast("Cleared")
            })
        }
    }

    // ---- Back button ----
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (inFull) {
            safely { cur.session.exitFullScreen() }
        } else if (lockOverlay.visibility == View.VISIBLE) {
            moveTaskToBack(true)
        } else if (sheetRoot.visibility == View.VISIBLE) {
            closeSheet()
        } else if (findBar.visibility == View.VISIBLE) {
            closeFind()
        } else if (!cur.homeShown && cur.canGoBack) {
            cur.session.goBack()
        } else if (!cur.homeShown) {
            showHome(true)
        } else {
            super.onBackPressed()
        }
    }

    // ---- Start ----
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        dark = prefs.getBoolean("dark", true)
        engine = prefs.getInt("engine", 0)
        jsOn = prefs.getBoolean("js", true)
        track = prefs.getInt("track", 1)
        gpcOn = prefs.getBoolean("gpc", false)
        webTheme = prefs.getBoolean("webTheme", true)
        textSize = prefs.getInt("textSize", 1)
        adsOn = prefs.getBoolean("ads", true)
        lockPrivate = prefs.getBoolean("lockPrivate", false)
        if (engine < 0 || engine >= engineNames.size) engine = 0
        if (track < 0 || track > 2) track = 1
        if (textSize < 0 || textSize > 2) textSize = 1

        gecko = runtime ?: GeckoRuntime.create(applicationContext).also { runtime = it }
        applyEngineSettings()

        backBtn = makeIcon(R.drawable.ic_back, "Back")
        fwdBtn = makeIcon(R.drawable.ic_forward, "Forward")
        val reloadBtn = makeIcon(R.drawable.ic_reload, "Reload")
        val menuBtn = makeIcon(R.drawable.ic_menu, "Menu")
        val homeMenu = makeIcon(R.drawable.ic_menu, "Menu")
        val findUp = makeIcon(R.drawable.ic_up, "Previous match")
        val findDown = makeIcon(R.drawable.ic_down, "Next match")
        val findClose = makeIcon(R.drawable.ic_close, "Close find")
        icons = listOf(backBtn, fwdBtn, reloadBtn, menuBtn, homeMenu, findUp, findDown, findClose)

        val tabBtn = makeTabButton()
        val homeTabBtn = makeTabButton()
        tabButtons = listOf(tabBtn, homeTabBtn)

        urlBar = makeField()
        homeSearch = makeField()

        // Top bar
        bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(4), dp(6), dp(4), dp(6))
        bar.addView(backBtn, LinearLayout.LayoutParams(dp(40), dp(44)))
        bar.addView(fwdBtn, LinearLayout.LayoutParams(dp(40), dp(44)))
        bar.addView(reloadBtn, LinearLayout.LayoutParams(dp(40), dp(44)))
        val fieldLp = LinearLayout.LayoutParams(0, dp(44), 1f)
        fieldLp.setMargins(dp(4), 0, dp(4), 0)
        bar.addView(urlBar, fieldLp)
        val tbLp = LinearLayout.LayoutParams(dp(30), dp(30))
        tbLp.setMargins(dp(6), 0, dp(6), 0)
        bar.addView(tabBtn, tbLp)
        bar.addView(menuBtn, LinearLayout.LayoutParams(dp(40), dp(44)))
        bar.visibility = View.GONE

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progressBar.max = 100
        progressBar.progressTintList = ColorStateList.valueOf(accent)
        progressBar.visibility = View.GONE

        // Find in page bar
        findField = makeField()
        findField.imeOptions = EditorInfo.IME_ACTION_SEARCH
        findField.hint = "Find in page"
        findBar = LinearLayout(this)
        findBar.orientation = LinearLayout.HORIZONTAL
        findBar.gravity = Gravity.CENTER_VERTICAL
        findBar.setPadding(dp(8), dp(4), dp(4), dp(6))
        val findLp = LinearLayout.LayoutParams(0, dp(40), 1f)
        findLp.setMargins(dp(4), 0, dp(4), 0)
        findBar.addView(findField, findLp)
        findBar.addView(findUp, LinearLayout.LayoutParams(dp(40), dp(40)))
        findBar.addView(findDown, LinearLayout.LayoutParams(dp(40), dp(40)))
        findBar.addView(findClose, LinearLayout.LayoutParams(dp(40), dp(40)))
        findBar.visibility = View.GONE

        // Home page
        homeTitle = TextView(this)
        homeTitle.text = appName
        homeTitle.textSize = 40f
        homeTitle.typeface = Typeface.DEFAULT_BOLD
        homeTitle.gravity = Gravity.CENTER

        homeHint = TextView(this)
        homeHint.textSize = 13f
        homeHint.gravity = Gravity.CENTER

        homeColumn = LinearLayout(this)
        homeColumn.orientation = LinearLayout.VERTICAL
        homeColumn.gravity = Gravity.CENTER
        homeColumn.addView(homeTitle, LinearLayout.LayoutParams(-2, -2))
        val searchLp = LinearLayout.LayoutParams(-1, dp(52))
        searchLp.setMargins(dp(28), dp(28), dp(28), dp(10))
        homeColumn.addView(homeSearch, searchLp)
        homeColumn.addView(homeHint, LinearLayout.LayoutParams(-2, -2))
        val privPill = pillButton("Private tab", false) { openNewTab(true, null) }
        val ppLp = LinearLayout.LayoutParams(dp(170), dp(44))
        ppLp.setMargins(0, dp(22), 0, 0)
        homeColumn.addView(privPill, ppLp)

        homeRoot = FrameLayout(this)
        homeRoot.isClickable = true
        homeRoot.addView(homeColumn, FrameLayout.LayoutParams(-1, -1))
        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        val htLp = LinearLayout.LayoutParams(dp(30), dp(30))
        htLp.setMargins(dp(6), 0, dp(6), 0)
        topRow.addView(homeTabBtn, htLp)
        topRow.addView(homeMenu, LinearLayout.LayoutParams(dp(44), dp(44)))
        val topLp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        topLp.setMargins(0, dp(8), dp(8), 0)
        homeRoot.addView(topRow, topLp)

        // Web view inside pull-to-refresh
        web = GeckoView(this)
        swipe = SwipeRefreshLayout(this)
        swipe.addView(web)
        swipe.setColorSchemeColors(accent)
        swipe.setOnRefreshListener {
            cur.session.reload()
            swipe.postDelayed({ swipe.isRefreshing = false }, 8000)
        }
        swipe.setOnChildScrollUpCallback { _, _ -> cur.scrollY > 0 }

        sheetRoot = FrameLayout(this)
        sheetRoot.setBackgroundColor(Color.argb(150, 0, 0, 0))
        sheetRoot.visibility = View.GONE
        sheetRoot.setOnClickListener { closeSheet() }

        content = FrameLayout(this)
        content.addView(swipe, FrameLayout.LayoutParams(-1, -1))
        content.addView(homeRoot, FrameLayout.LayoutParams(-1, -1))
        content.addView(sheetRoot, FrameLayout.LayoutParams(-1, -1))

        lockOverlay = FrameLayout(this)
        lockOverlay.setBackgroundColor(Color.parseColor("#140C26"))
        lockOverlay.isClickable = true
        lockOverlay.visibility = View.GONE
        val lockCol = LinearLayout(this)
        lockCol.orientation = LinearLayout.VERTICAL
        lockCol.gravity = Gravity.CENTER
        val lockIcon = ImageView(this)
        lockIcon.setImageResource(R.drawable.ic_lock)
        lockIcon.setColorFilter(Color.WHITE)
        lockCol.addView(lockIcon, LinearLayout.LayoutParams(dp(56), dp(56)))
        val lockText = TextView(this)
        lockText.text = "Private tab locked"
        lockText.textSize = 20f
        lockText.typeface = Typeface.DEFAULT_BOLD
        lockText.setTextColor(Color.WHITE)
        lockText.gravity = Gravity.CENTER
        lockText.setPadding(0, dp(16), 0, dp(20))
        lockCol.addView(lockText)
        lockCol.addView(pillButton("Unlock", true) { askUnlock() }, LinearLayout.LayoutParams(dp(190), dp(48)))
        val leaveLp = LinearLayout.LayoutParams(dp(190), dp(48))
        leaveLp.setMargins(0, dp(12), 0, 0)
        lockCol.addView(pillButton("Go to normal tab", false) { leavePrivate() }, leaveLp)
        lockOverlay.addView(lockCol, FrameLayout.LayoutParams(-1, -1))
        content.addView(lockOverlay, FrameLayout.LayoutParams(-1, -1))

        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.fitsSystemWindows = true
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(3)))
        root.addView(findBar, LinearLayout.LayoutParams(-1, -2))
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        // First tab
        val first = createTab(false)
        first.session.open(gecko)
        tabs.add(first)
        switchTo(first)
        applyTheme()
        updateHint()
        playHomeIntro()

        backBtn.setOnClickListener { nudge(it, -14f); cur.session.goBack() }
        fwdBtn.setOnClickListener { nudge(it, 14f); cur.session.goForward() }
        reloadBtn.setOnClickListener { spin(it); cur.session.reload() }
        menuBtn.setOnClickListener { pop(it); openMenu() }
        homeMenu.setOnClickListener { pop(it); openMenu() }
        findUp.setOnClickListener { pop(it); doFind(false) }
        findDown.setOnClickListener { pop(it); doFind(true) }
        findClose.setOnClickListener { pop(it); closeFind() }
        findField.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                doFind(true)
                true
            } else {
                false
            }
        }
        onGo(urlBar)
        onGo(homeSearch)
        handleIntent(intent)
    }

    override fun onDestroy() {
        web.releaseSession()
        for (t in tabs) {
            if (t.session.isOpen) t.session.close()
        }
        super.onDestroy()
    }
}
