package com.example.mybrowser

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.URLUtil
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {

    companion object {
        private var runtime: GeckoRuntime? = null
        const val APP = "DELTA"
        val ENGINE_NAMES = arrayOf("DuckDuckGo", "Brave", "Startpage", "Google", "Bing", "Ecosia", "Custom")
        val ENGINE_URLS = arrayOf(
            "https://duckduckgo.com/?q=",
            "https://search.brave.com/search?q=",
            "https://www.startpage.com/do/search?q=",
            "https://www.google.com/search?q=",
            "https://www.bing.com/search?q=",
            "https://www.ecosia.org/search?q=",
            ""
        )
        val FONT = floatArrayOf(0.85f, 1.0f, 1.15f, 1.35f)
        val FONT_NAMES = arrayOf("Small", "Normal", "Large", "Huge")
        val TRACK_NAMES = arrayOf("Off", "Standard", "Strict")
    }

    private lateinit var store: Store
    private lateinit var ui: Ui
    private lateinit var gecko: GeckoRuntime
    private var pal: Palette = Theme.of(Mode.DARK, false)

    private val tabs = mutableListOf<Tab>()
    private val closed = mutableListOf<Entry>()
    private var cur: Tab? = null
    private val downloads = mutableListOf<Download>()

    private var unlocked = false
    private var authShowing = false
    private var inFull = false
    private var sheetOpen = false
    private var findOpen = false

    private lateinit var root: FrameLayout
    private lateinit var column: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var web: GeckoView
    private lateinit var progress: ProgressBar
    private lateinit var homeRoot: ScrollView
    private lateinit var homeColumn: LinearLayout
    private lateinit var homeTitle: TextView
    private lateinit var homeHint: TextView
    private lateinit var homeSearch: EditText
    private lateinit var homeStats: TextView
    private lateinit var bar: LinearLayout
    private lateinit var urlField: EditText
    private lateinit var lockIcon: ImageView
    private lateinit var shieldIcon: ImageView
    private lateinit var shieldCount: TextView
    private lateinit var tabCount: TextView
    private lateinit var backBtn: ImageView
    private lateinit var fwdBtn: ImageView
    private lateinit var homeBtn: ImageView
    private lateinit var menuBtn: ImageView
    private lateinit var findBar: LinearLayout
    private lateinit var findField: EditText
    private lateinit var findLabel: TextView
    private lateinit var sheetRoot: FrameLayout
    private lateinit var lockOverlay: FrameLayout
    private lateinit var suggest: LinearLayout

    // ================================================================ lifecycle
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        pal = palette(false)
        ui = Ui(this, pal)
        WindowCompat.setDecorFitsSystemWindows(window, true)

        gecko = runtime ?: GeckoRuntime.create(
            this,
            GeckoRuntimeSettings.Builder()
                .consoleOutput(false)
                .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                .contentBlocking(
                    ContentBlocking.Settings.Builder()
                        .antiTracking(ContentBlocking.AntiTracking.STRICT or ContentBlocking.AntiTracking.AD or ContentBlocking.AntiTracking.ANALYTIC or ContentBlocking.AntiTracking.SOCIAL)
                        .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                        .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                        .cookieBannerHandlingMode(ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT)
                        .cookieBannerHandlingModePrivateBrowsing(ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT)
                        .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                        .build()
                )
                .build()
        ).also { runtime = it }

        applyEngineSettings()
        buildUi()
        applyTheme()

        val incoming = incomingUrl(intent)
        if (store.restoreTabs && incoming == null) {
            val (urls, active) = store.session()
            if (urls.isNotEmpty()) {
                for (u in urls) newTab(false, u, switch = false)
                switchTo(tabs.getOrElse(active) { tabs[0] })
            }
        }
        if (tabs.isEmpty()) newTab(false, incoming)
        else if (incoming != null) newTab(false, incoming)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingUrl(intent)?.let { newTab(false, it) }
    }

    private fun incomingUrl(i: Intent?): String? {
        if (i == null) return null
        i.data?.let { return it.toString() }
        if (i.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT)?.let { return it.trim() }
        if (i.action == Intent.ACTION_WEB_SEARCH) i.getStringExtra("query")?.let { return it }
        return null
    }

    override fun onResume() {
        super.onResume()
        cur?.session?.setActive(true)
        if (cur?.isPrivate == true && store.lockPrivate && !unlocked) showLock()
    }

    override fun onPause() {
        super.onPause()
        saveSession()
        if (store.lockPrivate) unlocked = false
    }

    override fun onDestroy() {
        if (store.clearOnExit) wipeData(silent = true)
        for (t in tabs) t.session.close()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (store.followSystem) applyTheme()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            sheetOpen -> closeSheet()
            findOpen -> closeFind()
            inFull -> cur?.session?.exitFullScreen()
            cur?.canGoBack == true && cur?.home == false -> cur?.session?.goBack()
            cur?.home == false -> showHome()
            tabs.size > 1 -> closeTab(cur!!)
            else -> moveTaskToBack(true)
        }
    }

    private fun saveSession() {
        val urls = tabs.filter { !it.isPrivate && !it.home && it.url.isNotBlank() }.map { it.url }
        val idx = tabs.filter { !it.isPrivate && !it.home && it.url.isNotBlank() }.indexOf(cur)
        store.saveSession(urls, if (idx < 0) 0 else idx)
    }

    // ================================================================ theme
    private fun palette(private: Boolean): Palette {
        val mode = if (store.followSystem) {
            val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            if (night) (if (store.mode == Mode.OLED) Mode.OLED else Mode.DARK) else Mode.LIGHT
        } else store.mode
        return Theme.of(mode, private)
    }

    private fun applyTheme() {
        pal = palette(cur?.isPrivate == true)
        ui.pal = pal
        window.statusBarColor = pal.base
        window.navigationBarColor = pal.base
        val light = pal.base == Theme.of(Mode.LIGHT, false).base
        WindowInsetsControllerCompat(window, root).isAppearanceLightStatusBars = light
        WindowInsetsControllerCompat(window, root).isAppearanceLightNavigationBars = light

        root.setBackgroundColor(pal.base)
        content.setBackgroundColor(pal.base)
        bar.setBackgroundColor(pal.base)
        findBar.setBackgroundColor(pal.card)
        homeRoot.setBackgroundColor(pal.base)
        homeTitle.setTextColor(pal.text)
        homeHint.setTextColor(pal.hint)
        homeStats.setTextColor(pal.hint)
        for (f in listOf(urlField, homeSearch, findField)) {
            f.setTextColor(pal.text)
            f.setHintTextColor(pal.hint)
            f.background = Theme.round(pal.field, ui.dpf(24))
        }
        for (ic in listOf(backBtn, fwdBtn, homeBtn, menuBtn, lockIcon, shieldIcon)) ic.setColorFilter(pal.text)
        tabCount.setTextColor(pal.text)
        tabCount.background = Theme.round(Color.TRANSPARENT, ui.dpf(8), pal.text, ui.dp(2))
        shieldCount.setTextColor(pal.base)
        shieldCount.background = Theme.round(pal.accent, ui.dpf(10))
        progress.progressTintList = android.content.res.ColorStateList.valueOf(pal.accent)
        swipe.setColorSchemeColors(pal.accent)
        swipe.setProgressBackgroundColorSchemeColor(pal.card)
        updateNav()
        rebuildHome()
        applyEngineSettings()
    }

    private fun applyEngineSettings() {
        val s = gecko.settings
        try { s.javaScriptEnabled = store.js } catch (_: Throwable) {}
        try { s.globalPrivacyControl = store.gpc } catch (_: Throwable) {}
        try { s.automaticFontSizeAdjustment = false; s.fontSizeFactor = FONT[store.textSize] } catch (_: Throwable) {}
        try { s.fingerprintingProtection = store.fingerprint; s.fingerprintingProtectionPrivateBrowsing = true } catch (_: Throwable) {}
        try { s.allowInsecureConnections = if (store.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL } catch (_: Throwable) {}
        try {
            s.preferredColorScheme = if (!store.webDark) GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            else if (pal.base == Theme.of(Mode.LIGHT, false).base) GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            else GeckoRuntimeSettings.COLOR_SCHEME_DARK
        } catch (_: Throwable) {}
        try {
            val level = when (store.tracking) { 0 -> ContentBlocking.AntiTracking.NONE; 1 -> ContentBlocking.AntiTracking.DEFAULT; else -> ContentBlocking.AntiTracking.STRICT }
            val ads = ContentBlocking.AntiTracking.AD or ContentBlocking.AntiTracking.ANALYTIC or ContentBlocking.AntiTracking.SOCIAL or ContentBlocking.AntiTracking.CRYPTOMINING
            s.contentBlocking.setAntiTracking(if (store.ads) (level or ads) else level)
            s.contentBlocking.cookieBannerMode = if (store.cookieBanners) ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT else ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
        } catch (_: Throwable) {}
    }

    // ================================================================ UI build
    private fun buildUi() {
        root = FrameLayout(this)
        column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL

        // ----- content area
        content = FrameLayout(this)
        web = GeckoView(this)
        swipe = SwipeRefreshLayout(this)
        swipe.addView(web, FrameLayout.LayoutParams(-1, -1))
        swipe.setOnRefreshListener { cur?.session?.reload(); swipe.postDelayed({ swipe.isRefreshing = false }, 900) }
        content.addView(swipe, FrameLayout.LayoutParams(-1, -1))

        homeRoot = ScrollView(this)
        homeRoot.isFillViewport = true
        homeRoot.isVerticalScrollBarEnabled = false
        homeColumn = LinearLayout(this)
        homeColumn.orientation = LinearLayout.VERTICAL
        homeColumn.gravity = Gravity.CENTER_HORIZONTAL
        homeColumn.setPadding(ui.dp(20), ui.dp(48), ui.dp(20), ui.dp(24))
        homeTitle = ui.text(APP, 46f, true)
        homeTitle.letterSpacing = 0.18f
        homeHint = ui.text("", 14f)
        homeStats = ui.text("", 12.5f)
        homeSearch = field("Search or type address")
        homeSearch.textSize = 16f
        homeSearch.setOnEditorActionListener { v, _, _ -> go(homeSearch.text.toString()); hideKb(v); true }
        homeRoot.addView(homeColumn)
        content.addView(homeRoot, FrameLayout.LayoutParams(-1, -1))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.visibility = View.GONE
        content.addView(progress, FrameLayout.LayoutParams(-1, ui.dp(3), Gravity.TOP))

        // ----- find bar
        findBar = LinearLayout(this)
        findBar.orientation = LinearLayout.HORIZONTAL
        findBar.gravity = Gravity.CENTER_VERTICAL
        findBar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6))
        findBar.visibility = View.GONE
        findField = field("Find in page")
        findField.imeOptions = EditorInfo.IME_ACTION_SEARCH
        findField.setOnEditorActionListener { _, _, _ -> doFind(true); true }
        findLabel = ui.text("", 12f, false, pal.hint)
        findLabel.setPadding(ui.dp(8), 0, ui.dp(8), 0)
        val up = ui.icon(R.drawable.ic_up, "Previous"); up.setOnClickListener { doFind(false) }
        val down = ui.icon(R.drawable.ic_down, "Next"); down.setOnClickListener { doFind(true) }
        val close = ui.icon(R.drawable.ic_close, "Close"); close.setOnClickListener { closeFind() }
        findBar.addView(findField, LinearLayout.LayoutParams(0, ui.dp(42), 1f))
        findBar.addView(findLabel)
        findBar.addView(up); findBar.addView(down); findBar.addView(close)

        // ----- bottom bar
        bar = LinearLayout(this)
        bar.orientation = LinearLayout.VERTICAL
        bar.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8))

        suggest = LinearLayout(this)
        suggest.orientation = LinearLayout.VERTICAL
        suggest.visibility = View.GONE

        val addr = LinearLayout(this)
        addr.orientation = LinearLayout.HORIZONTAL
        addr.gravity = Gravity.CENTER_VERTICAL

        lockIcon = ui.icon(R.drawable.ic_lock, "Site info")
        lockIcon.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        lockIcon.setOnClickListener { ui.press(it); siteSheet() }

        urlField = field("Search or type address")
        urlField.setOnEditorActionListener { v, _, _ -> go(urlField.text.toString()); hideKb(v); urlField.clearFocus(); true }
        urlField.setOnFocusChangeListener { _, has ->
            if (has) { urlField.setText(cur?.url ?: ""); urlField.selectAll(); showSuggest(urlField.text.toString()) }
            else { renderUrl(); hideSuggest() }
        }
        urlField.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { if (urlField.hasFocus()) showSuggest(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        val shieldWrap = FrameLayout(this)
        shieldIcon = ui.icon(R.drawable.ic_shield, "Shields")
        shieldIcon.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        shieldIcon.setOnClickListener { ui.press(it); shieldSheet() }
        shieldCount = ui.text("0", 9f, true)
        shieldCount.gravity = Gravity.CENTER
        shieldCount.setPadding(ui.dp(5), ui.dp(1), ui.dp(5), ui.dp(1))
        shieldCount.visibility = View.GONE
        shieldWrap.addView(shieldIcon, FrameLayout.LayoutParams(-2, -2))
        shieldWrap.addView(shieldCount, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))

        addr.addView(lockIcon)
        addr.addView(urlField, LinearLayout.LayoutParams(0, ui.dp(46), 1f))
        addr.addView(shieldWrap)

        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.gravity = Gravity.CENTER_VERTICAL
        nav.setPadding(0, ui.dp(2), 0, 0)
        backBtn = ui.icon(R.drawable.ic_back, "Back"); backBtn.setOnClickListener { ui.press(it); if (cur?.canGoBack == true) cur?.session?.goBack() else ui.shake(it) }
        backBtn.setOnLongClickListener { historySheet(); true }
        fwdBtn = ui.icon(R.drawable.ic_forward, "Forward"); fwdBtn.setOnClickListener { ui.press(it); if (cur?.canGoForward == true) cur?.session?.goForward() else ui.shake(it) }
        homeBtn = ui.icon(R.drawable.ic_home, "Home"); homeBtn.setOnClickListener { ui.press(it); showHome() }
        homeBtn.setOnLongClickListener { newTab(false, null); true }
        tabCount = ui.text("1", 12f, true)
        tabCount.gravity = Gravity.CENTER
        tabCount.contentDescription = "Tabs"
        tabCount.setOnClickListener { ui.press(it); tabsSheet() }
        tabCount.setOnLongClickListener { newTab(cur?.isPrivate == true, null); true }
        val tabWrap = FrameLayout(this)
        tabWrap.addView(tabCount, FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER))
        menuBtn = ui.icon(R.drawable.ic_menu, "Menu"); menuBtn.setOnClickListener { ui.press(it); menuSheet() }
        val w = LinearLayout.LayoutParams(0, ui.dp(48), 1f)
        nav.addView(backBtn, w); nav.addView(fwdBtn, w); nav.addView(homeBtn, w); nav.addView(tabWrap, w); nav.addView(menuBtn, w)

        bar.addView(suggest)
        bar.addView(addr)
        bar.addView(nav)

        column.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        column.addView(findBar, LinearLayout.LayoutParams(-1, -2))
        column.addView(bar, LinearLayout.LayoutParams(-1, -2))

        sheetRoot = FrameLayout(this)
        sheetRoot.visibility = View.GONE
        sheetRoot.setBackgroundColor(0x99000000.toInt())
        sheetRoot.setOnClickListener { closeSheet() }

        lockOverlay = FrameLayout(this)
        lockOverlay.visibility = View.GONE

        root.addView(column, FrameLayout.LayoutParams(-1, -1))
        root.addView(sheetRoot, FrameLayout.LayoutParams(-1, -1))
        root.addView(lockOverlay, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        setupSwipeNav()
    }

    private fun field(hint: String): EditText {
        val f = EditText(this)
        f.hint = hint
        f.setSingleLine()
        f.textSize = 15f
        f.imeOptions = EditorInfo.IME_ACTION_GO
        f.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        f.setSelectAllOnFocus(true)
        f.setPadding(ui.dp(18), 0, ui.dp(18), 0)
        return f
    }

    private var touchX = 0f
    private fun setupSwipeNav() {
        bar.setOnTouchListener { v, e ->
            if (!store.swipeNav) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> touchX = e.x
                MotionEvent.ACTION_UP -> {
                    val dx = e.x - touchX
                    if (dx > ui.dp(120)) { cycleTab(-1); return@setOnTouchListener true }
                    if (dx < -ui.dp(120)) { cycleTab(1); return@setOnTouchListener true }
                }
            }
            false
        }
    }

    private fun cycleTab(dir: Int) {
        if (tabs.size < 2) return
        val i = tabs.indexOf(cur)
        val n = (i + dir + tabs.size) % tabs.size
        column.animate().translationX(if (dir > 0) -ui.dpf(24) else ui.dpf(24)).alpha(0.6f).setDuration(90).withEndAction {
            switchTo(tabs[n])
            column.translationX = if (dir > 0) ui.dpf(24) else -ui.dpf(24)
            column.animate().translationX(0f).alpha(1f).setDuration(180).start()
        }.start()
    }

    // ================================================================ home
    private fun rebuildHome() {
        homeColumn.removeAllViews()
        val priv = cur?.isPrivate == true
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val hello = when { hr < 5 -> "Late night"; hr < 12 -> "Good morning"; hr < 17 -> "Good afternoon"; hr < 22 -> "Good evening"; else -> "Late night" }
        homeTitle.text = if (priv) "$APP ·" else APP
        homeHint.text = if (priv) "Private tab. Nothing is saved, screenshots are blocked." else "$hello · ${ENGINE_NAMES[store.engine]}"
        homeHint.gravity = Gravity.CENTER
        homeSearch.hint = if (priv) "Search privately" else "Search or type address"

        homeColumn.addView(homeTitle, LinearLayout.LayoutParams(-2, -2))
        homeColumn.addView(homeHint, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = ui.dp(6); it.bottomMargin = ui.dp(22) })
        homeColumn.addView(homeSearch, LinearLayout.LayoutParams(-1, ui.dp(54)))

        // stats pill
        val total = store.visitsBlocked
        homeStats.text = "${TRACK_NAMES[store.tracking]} shields · $total trackers blocked all time"
        homeStats.gravity = Gravity.CENTER
        homeColumn.addView(homeStats, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = ui.dp(12) })

        // quick actions
        val quick = LinearLayout(this)
        quick.orientation = LinearLayout.HORIZONTAL
        quick.gravity = Gravity.CENTER
        val qlp = LinearLayout.LayoutParams(0, -2, 1f).also { it.leftMargin = ui.dp(4); it.rightMargin = ui.dp(4) }
        quick.addView(quickTile(R.drawable.ic_eye_off, "Private") { newTab(true, null) }, qlp)
        quick.addView(quickTile(R.drawable.ic_star, "Bookmarks") { bookmarksSheet() }, qlp)
        quick.addView(quickTile(R.drawable.ic_clock, "History") { historySheet() }, qlp)
        quick.addView(quickTile(R.drawable.ic_download, "Downloads") { downloadsSheet() }, qlp)
        homeColumn.addView(quick, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = ui.dp(22) })

        // shortcuts: bookmarks first, else top sites from history
        val items = if (!priv) {
            val b = store.list("bookmarks").take(8)
            if (b.size >= 4) b else (b + store.list("history").filter { h -> b.none { it.url == h.url } }).take(8)
        } else emptyList()
        if (items.isNotEmpty()) {
            homeColumn.addView(ui.header("Shortcuts").also { it.gravity = Gravity.START }, LinearLayout.LayoutParams(-1, -2))
            val grid = LinearLayout(this)
            grid.orientation = LinearLayout.VERTICAL
            var rowL: LinearLayout? = null
            items.forEachIndexed { i, e ->
                if (i % 4 == 0) { rowL = LinearLayout(this); rowL!!.orientation = LinearLayout.HORIZONTAL; grid.addView(rowL, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = ui.dp(8) }) }
                rowL!!.addView(shortcut(e), qlp)
            }
            homeColumn.addView(grid, LinearLayout.LayoutParams(-1, -2))
        }
        ui.stagger(homeColumn)
    }

    private fun quickTile(res: Int, label: String, onClick: () -> Unit): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(0, ui.dp(12), 0, ui.dp(10))
        col.background = Theme.ripple(this, pal.card, ui.dpf(18), pal.accent)
        col.isClickable = true
        val ic = ImageView(this); ic.setImageResource(res); ic.setColorFilter(pal.accent)
        col.addView(ic, LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)))
        col.addView(ui.text(label, 11.5f, true).also { it.setPadding(0, ui.dp(6), 0, 0) })
        col.setOnClickListener { ui.press(it); onClick() }
        return col
    }

    private fun shortcut(e: Entry): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.isClickable = true
        val letter = ui.text(e.title.trim().take(1).uppercase().ifBlank { "•" }, 18f, true, pal.base)
        letter.gravity = Gravity.CENTER
        letter.background = Theme.round(pal.accent, ui.dpf(16))
        col.addView(letter, LinearLayout.LayoutParams(ui.dp(50), ui.dp(50)))
        val name = ui.text(hostOf(e.url).ifBlank { e.title }, 11f, false, pal.hint)
        name.maxLines = 1; name.ellipsize = TextUtils.TruncateAt.END; name.gravity = Gravity.CENTER
        name.setPadding(0, ui.dp(6), 0, 0)
        col.addView(name, LinearLayout.LayoutParams(-1, -2))
        col.setOnClickListener { ui.press(it); go(e.url) }
        col.setOnLongClickListener { store.remove("bookmarks", e.url); rebuildHome(); toast("Removed"); true }
        return col
    }

    private fun showHome() {
        val t = cur ?: return
        t.home = true
        t.url = ""
        t.title = ""
        t.secure = false
        homeRoot.visibility = View.VISIBLE
        homeRoot.alpha = 0f
        homeRoot.scaleX = 0.96f; homeRoot.scaleY = 0.96f
        homeRoot.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).start()
        swipe.visibility = View.INVISIBLE
        progress.visibility = View.GONE
        rebuildHome()
        updateNav()
        renderUrl()
        homeSearch.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(homeSearch, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun showWeb() {
        if (homeRoot.visibility == View.VISIBLE) {
            homeRoot.animate().alpha(0f).setDuration(140).withEndAction { homeRoot.visibility = View.GONE }.start()
        }
        swipe.visibility = View.VISIBLE
        hideKb(urlField)
    }

    // ================================================================ tabs
    private fun newTab(private: Boolean, url: String?, switch: Boolean = true): Tab {
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(private)
            .useTrackingProtection(true)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .build()
        val session = GeckoSession(settings)
        val t = Tab(session, private)
        attach(t)
        session.open(gecko)
        tabs.add(t)
        if (switch) switchTo(t)
        if (!url.isNullOrBlank()) { if (switch) go(url) else { t.home = false; t.url = url; session.loadUri(url) } }
        else if (switch) showHome()
        updateTabCount()
        return t
    }

    private fun switchTo(t: Tab) {
        if (cur === t && web.session === t.session) return
        cur?.session?.setActive(false)
        cur = t
        t.lastActive = System.currentTimeMillis()
        try { web.releaseSession() } catch (_: Throwable) {}
        web.setSession(t.session)
        t.session.setActive(true)
        if (t.isPrivate) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        applyTheme()
        if (t.home) { homeRoot.visibility = View.VISIBLE; swipe.visibility = View.INVISIBLE; rebuildHome() } else showWeb()
        progress.visibility = if (t.progress in 1..99) View.VISIBLE else View.GONE
        progress.progress = t.progress
        updateNav(); renderUrl(); updateTabCount(); updateShield()
        if (t.isPrivate && store.lockPrivate && !unlocked) showLock()
    }

    private fun closeTab(t: Tab) {
        val i = tabs.indexOf(t)
        if (i < 0) return
        if (!t.isPrivate && t.url.isNotBlank() && !t.home) { closed.add(0, Entry(t.label(), t.url)); if (closed.size > 20) closed.removeAt(closed.size - 1) }
        tabs.removeAt(i)
        if (web.session === t.session) { try { web.releaseSession() } catch (_: Throwable) {} }
        t.session.close()
        if (tabs.isEmpty()) { cur = null; newTab(false, null) }
        else if (cur === t) switchTo(tabs[minOf(i, tabs.size - 1)])
        updateTabCount()
    }

    private fun closeAllTabs(privateOnly: Boolean) {
        val victims = tabs.filter { !privateOnly || it.isPrivate }
        for (t in victims) { if (web.session === t.session) { try { web.releaseSession() } catch (_: Throwable) {} }; tabs.remove(t); t.session.close() }
        if (tabs.isEmpty()) { cur = null; newTab(false, null) } else if (cur == null || !tabs.contains(cur)) switchTo(tabs[0])
        updateTabCount()
    }

    private fun updateTabCount() {
        tabCount.text = if (tabs.size > 99) "∞" else tabs.size.toString()
        val priv = cur?.isPrivate == true
        tabCount.background = Theme.round(if (priv) pal.accent else Color.TRANSPARENT, ui.dpf(8), pal.text, ui.dp(2))
        tabCount.setTextColor(if (priv) pal.base else pal.text)
    }

    private fun updateNav() {
        val t = cur
        backBtn.alpha = if (t?.canGoBack == true && t.home == false) 1f else 0.35f
        fwdBtn.alpha = if (t?.canGoForward == true) 1f else 0.35f
    }

    private fun updateShield() {
        val t = cur ?: return
        if (t.blocked > 0 && !t.home) {
            shieldCount.text = if (t.blocked > 99) "99+" else t.blocked.toString()
            if (shieldCount.visibility != View.VISIBLE) { shieldCount.visibility = View.VISIBLE; ui.fadeIn(shieldCount, 0, 0f) }
        } else shieldCount.visibility = View.GONE
        val off = t.host().isNotBlank() && store.siteShieldOff(t.host())
        shieldIcon.alpha = if (off) 0.4f else 1f
    }

    private fun renderUrl() {
        val t = cur ?: return
        if (urlField.hasFocus()) return
        if (t.home) { urlField.setText(""); urlField.hint = if (t.isPrivate) "Private tab" else "Search or type address"; lockIcon.setImageResource(R.drawable.ic_search); return }
        val host = t.host()
        urlField.setText(if (host.isNotBlank()) host else t.url)
        lockIcon.setImageResource(if (t.secure) R.drawable.ic_lock else R.drawable.ic_globe)
        lockIcon.setColorFilter(if (t.secure) pal.text else Color.parseColor("#F59E0B"))
    }

    // ================================================================ navigation
    private fun go(raw: String) {
        val input = raw.trim()
        if (input.isEmpty()) return
        val t = cur ?: newTab(false, null)
        val url = normalize(input)
        t.home = false
        t.url = url
        t.blocked = 0
        showWeb()
        t.session.loadUri(url)
        updateShield()
        renderUrl()
    }

    private fun normalize(input: String): String {
        val lower = input.lowercase(Locale.US)
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:") || lower.startsWith("file://") || lower.startsWith("data:")) return input
        if (lower.startsWith("localhost") || Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$").matches(lower)) return "http://$input"
        val looksHost = !input.contains(" ") && input.contains(".") && !input.endsWith(".") && Regex("^[a-z0-9\\-.]+(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE).matches(input)
        if (looksHost) return "https://$input"
        return searchUrl() + URLEncoder.encode(input, "UTF-8")
    }

    private fun searchUrl(): String {
        val e = store.engine
        if (e == 6) { val c = store.customEngine; if (c.contains("%s")) return c.substringBefore("%s"); if (c.isNotBlank()) return c }
        return ENGINE_URLS[if (e in 0..5) e else 0]
    }

    private fun hostOf(u: String): String = try { (java.net.URI(u).host ?: "").removePrefix("www.") } catch (_: Exception) { "" }

    // ================================================================ suggestions
    private fun showSuggest(q: String) {
        suggest.removeAllViews()
        val query = q.trim().lowercase(Locale.US)
        if (query.isEmpty() || cur?.isPrivate == true) { hideSuggest(); return }
        val pool = (store.list("bookmarks") + store.list("history"))
        val hits = pool.filter { it.url.lowercase(Locale.US).contains(query) || it.title.lowercase(Locale.US).contains(query) }.distinctBy { it.url }.take(4)
        if (hits.isEmpty()) { hideSuggest(); return }
        for (h in hits) {
            val r = ui.row(h.title.ifBlank { hostOf(h.url) }, h.url, R.drawable.ic_globe) { go(h.url); urlField.clearFocus(); hideKb(urlField) }
            suggest.addView(r)
        }
        if (suggest.visibility != View.VISIBLE) { suggest.visibility = View.VISIBLE; ui.fadeIn(suggest) }
    }

    private fun hideSuggest() { suggest.visibility = View.GONE; suggest.removeAllViews() }

    // ================================================================ gecko delegates
    private fun attach(t: Tab) {
        val s = t.session

        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?, perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) {
                if (url == null || url == "about:blank") return
                t.url = url
                t.home = false
                if (t === cur) { showWeb(); renderUrl(); updateNav() }
            }
            override fun onCanGoBack(session: GeckoSession, v: Boolean) { t.canGoBack = v; if (t === cur) updateNav() }
            override fun onCanGoForward(session: GeckoSession, v: Boolean) { t.canGoForward = v; if (t === cur) updateNav() }
            override fun onLoadRequest(session: GeckoSession, req: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny>? {
                val u = req.uri
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("data:") || u.startsWith("blob:")) return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                if (u.startsWith("intent:") || u.startsWith("tel:") || u.startsWith("mailto:") || u.startsWith("sms:") || u.startsWith("geo:") || u.startsWith("market:")) {
                    runOnUiThread { externalSheet(u) }
                }
                return GeckoResult.fromValue(AllowOrDeny.DENY)
            }
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val nt = newTab(t.isPrivate, null, switch = true)
                nt.home = false; nt.url = uri
                showWeb()
                return GeckoResult.fromValue(nt.session)
            }
            override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
                val msg = when (error.category) {
                    WebRequestError.ERROR_CATEGORY_SECURITY -> "This connection is not secure. DELTA refused to load it."
                    WebRequestError.ERROR_CATEGORY_NETWORK -> "You are offline or the site is unreachable."
                    WebRequestError.ERROR_CATEGORY_URI -> "This address could not be found."
                    WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "This site is flagged as dangerous."
                    else -> "The page could not be loaded."
                }
                val dark = pal.base != Theme.of(Mode.LIGHT, false).base
                val html = """<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>
<style>body{margin:0;font-family:sans-serif;background:${if (dark) "#0F1117" else "#F7F7FA"};color:${if (dark) "#F2F3F7" else "#15161C"};display:flex;min-height:100vh;align-items:center;justify-content:center}
.c{max-width:420px;padding:32px;text-align:center}.i{font-size:52px;margin-bottom:8px}h1{font-size:22px;margin:0 0 10px}p{color:${if (dark) "#9A9FB3" else "#6B6E7C"};line-height:1.5}
a{display:inline-block;margin-top:18px;padding:12px 22px;border-radius:999px;background:${if (dark) "#7C9BFF" else "#3D5AFE"};color:#fff;text-decoration:none;font-weight:600}</style></head>
<body><div class=c><div class=i>Δ</div><h1>Can't reach this page</h1><p>$msg</p><p style='font-size:12px;opacity:.7;word-break:break-all'>${uri ?: ""}</p><a href='${uri ?: "about:blank"}'>Try again</a></div></body></html>"""
                return GeckoResult.fromValue("data:text/html;charset=utf-8," + Uri.encode(html))
            }
        }

        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                t.progress = 5; t.blocked = 0; t.readerable = false
                if (t === cur) { progress.visibility = View.VISIBLE; progress.progress = 5; updateShield() }
            }
            override fun onProgressChange(session: GeckoSession, p: Int) {
                t.progress = p
                if (t === cur) { progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE; progress.progress = p }
            }
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                t.progress = 100
                if (t === cur) { progress.animate().alpha(0f).setDuration(200).withEndAction { progress.visibility = View.GONE; progress.alpha = 1f }.start(); swipe.isRefreshing = false }
                if (success && !t.isPrivate && store.saveHistory && t.url.startsWith("http")) store.push("history", Entry(t.label(), t.url), 500)
            }
            override fun onSecurityChange(session: GeckoSession, info: GeckoSession.ProgressDelegate.SecurityInformation) {
                t.secure = info.isSecure
                if (t === cur) renderUrl()
            }
        }

        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) { t.title = title ?: ""; if (t === cur) renderUrl() }
            override fun onFullScreen(session: GeckoSession, full: Boolean) {
                inFull = full
                bar.visibility = if (full) View.GONE else View.VISIBLE
                val c = WindowInsetsControllerCompat(window, root)
                if (full) { c.hide(WindowInsetsCompat.Type.systemBars()); c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
                else c.show(WindowInsetsCompat.Type.systemBars())
                requestedOrientation = if (full) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) { startDownload(response) }
            override fun onContextMenu(session: GeckoSession, x: Int, y: Int, el: GeckoSession.ContentDelegate.ContextElement) { runOnUiThread { contextSheet(el) } }
            override fun onCrash(session: GeckoSession) { toast("Tab crashed, reloading"); session.close(); session.open(gecko); if (t.url.isNotBlank()) session.loadUri(t.url) }
            override fun onKill(session: GeckoSession) { session.close(); session.open(gecko); if (t.url.isNotBlank()) session.loadUri(t.url) }
        }

        s.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                t.blocked++
                store.visitsBlocked = store.visitsBlocked + 1
                if (t === cur) runOnUiThread { updateShield() }
            }
        }

        s.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(session: GeckoSession, perm: GeckoSession.PermissionDelegate.ContentPermission): GeckoResult<Int>? {
                val res = GeckoResult<Int>()
                val what = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "your location"
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "send notifications"
                    GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "store data permanently"
                    GeckoSession.PermissionDelegate.PERMISSION_XR -> "use VR/AR"
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE, GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> {
                        res.complete(if (store.autoplay) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY); return res
                    }
                    else -> "a permission"
                }
                runOnUiThread { permissionSheet(perm.uri, what) { ok -> res.complete(if (ok) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY) } }
                return res
            }
            override fun onMediaPermissionRequest(session: GeckoSession, uri: String, video: Array<out GeckoSession.PermissionDelegate.MediaSource>?, audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?, cb: GeckoSession.PermissionDelegate.MediaCallback) {
                runOnUiThread { permissionSheet(uri, "use your camera or microphone") { ok -> if (ok) cb.grant(video?.firstOrNull(), audio?.firstOrNull()) else cb.reject() } }
            }
        }

    }

    // ================================================================ sheets
    private fun sheetBox(title: String): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(22))
        box.background = Theme.round(pal.base, ui.dpf(26))
        val handle = View(this)
        handle.background = Theme.round(pal.line, ui.dpf(3))
        val handleWrap = FrameLayout(this)
        handleWrap.addView(handle, FrameLayout.LayoutParams(ui.dp(42), ui.dp(5), Gravity.CENTER))
        box.addView(handleWrap, LinearLayout.LayoutParams(-1, ui.dp(20)))
        val head = ui.text(title, 23f, true)
        head.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(14))
        box.addView(head)
        return box
    }

    private fun openSheet(box: LinearLayout, onDismiss: (() -> Unit)? = null) {
        if (sheetOpen) closeSheet()
        sheetOpen = true
        sheetRoot.removeAllViews()
        sheetRoot.visibility = View.VISIBLE
        sheetRoot.alpha = 0f

        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(box)
        scroll.setOnClickListener { }

        val lp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        lp.leftMargin = ui.dp(8)
        lp.rightMargin = ui.dp(8)
        lp.bottomMargin = ui.dp(8)
        sheetRoot.addView(scroll, lp)
        sheetRoot.tag = onDismiss
        sheetRoot.animate().alpha(1f).setDuration(160).start()
        ui.slideUp(scroll)
    }

    @Suppress("UNCHECKED_CAST")
    private fun closeSheet() {
        if (!sheetOpen) return
        val child = if (sheetRoot.childCount > 0) sheetRoot.getChildAt(0) else null
        val done = {
            sheetOpen = false
            sheetRoot.visibility = View.GONE
            sheetRoot.removeAllViews()
            (sheetRoot.tag as? (() -> Unit))?.invoke()
            sheetRoot.tag = null
        }
        if (child != null) ui.slideDown(child, done) else done()
    }

    private fun menuSheet() {
        val t = cur ?: return
        val box = sheetBox(if (t.isPrivate) "Private menu" else "Browser menu")

        val hero = LinearLayout(this)
        hero.orientation = LinearLayout.HORIZONTAL
        hero.gravity = Gravity.CENTER
        hero.setPadding(0, 0, 0, ui.dp(10))
        hero.addView(menuAction(R.drawable.ic_plus, "New tab") {
            closeSheet()
            newTab(false, null)
        })
        hero.addView(menuAction(R.drawable.ic_eye_off, "Private") {
            closeSheet()
            newTab(true, null)
        })
        hero.addView(menuAction(R.drawable.ic_share, "Share") {
            closeSheet()
            sharePage()
        })
        hero.addView(menuAction(R.drawable.ic_reload, "Reload") {
            closeSheet()
            ui.spin(menuBtn)
            t.session.reload()
        })
        box.addView(hero)

        box.addView(ui.header("Page"))
        box.addView(ui.row(
            if (store.has("bookmarks", t.url)) "Remove bookmark" else "Add bookmark",
            t.label(),
            R.drawable.ic_star
        ) {
            toggleBookmark()
            closeSheet()
        })
        box.addView(ui.row("Find in page", "Search text on this page", R.drawable.ic_search) {
            closeSheet()
            openFind()
        })
        box.addView(ui.row("Reader mode", "Remove clutter and focus on the article", R.drawable.ic_reader) {
            closeSheet()
            readerMode()
        })
        box.addView(ui.row(
            if (t.desktop) "Use mobile site" else "Use desktop site",
            "Change this site's layout",
            R.drawable.ic_desktop
        ) {
            closeSheet()
            toggleDesktop()
        })
        box.addView(ui.row("Text size", FONT_NAMES[store.textSize], R.drawable.ic_text) {
            closeSheet()
            textSizeSheet()
        })
        box.addView(ui.row("Open externally", "Use another installed app", R.drawable.ic_globe) {
            closeSheet()
            openExternal(t.url)
        })
        box.addView(ui.row("Print or save PDF", "Android print service", R.drawable.ic_download) {
            closeSheet()
            printPage()
        })

        box.addView(ui.header("Library"))
        box.addView(ui.row("Bookmarks", "${store.list("bookmarks").size} saved pages", R.drawable.ic_star) {
            closeSheet()
            bookmarksSheet()
        })
        box.addView(ui.row("History", "${store.list("history").size} recent pages", R.drawable.ic_clock) {
            closeSheet()
            historySheet()
        })
        box.addView(ui.row("Downloads", "${downloads.size} this session", R.drawable.ic_download) {
            closeSheet()
            downloadsSheet()
        })
        if (closed.isNotEmpty()) {
            box.addView(ui.row("Recently closed", closed.first().title, R.drawable.ic_restore) {
                closeSheet()
                recentlyClosedSheet()
            })
        }

        box.addView(ui.header("Browser"))
        box.addView(ui.row("Privacy and shields", TRACK_NAMES[store.tracking], R.drawable.ic_shield) {
            closeSheet()
            privacySheet()
        })
        box.addView(ui.row("Settings", "Appearance, search and behaviour", R.drawable.ic_sliders) {
            closeSheet()
            settingsSheet()
        })
        box.addView(ui.row("About DELTA", "Version 2.0 · GeckoView", R.drawable.ic_zap) {
            closeSheet()
            aboutSheet()
        })
        openSheet(box)
    }

    private fun menuAction(res: Int, label: String, action: () -> Unit): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8))
        col.background = Theme.ripple(this, pal.card, ui.dpf(18), pal.accent)
        val icon = ImageView(this)
        icon.setImageResource(res)
        icon.setColorFilter(pal.accent)
        col.addView(icon, LinearLayout.LayoutParams(ui.dp(23), ui.dp(23)))
        val text = ui.text(label, 11f, true)
        text.gravity = Gravity.CENTER
        text.setPadding(0, ui.dp(6), 0, 0)
        col.addView(text)
        col.setOnClickListener {
            ui.press(it)
            action()
        }
        col.layoutParams = LinearLayout.LayoutParams(0, ui.dp(78), 1f).also {
            it.leftMargin = ui.dp(3)
            it.rightMargin = ui.dp(3)
        }
        return col
    }

    private fun tabsSheet() {
        val box = sheetBox("${tabs.size} tab${if (tabs.size == 1) "" else "s"}")

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.addView(ui.chip("New tab", false) {
            closeSheet()
            newTab(false, null)
        }, LinearLayout.LayoutParams(0, -2, 1f).also { it.rightMargin = ui.dp(4) })
        actions.addView(ui.chip("Private", false) {
            closeSheet()
            newTab(true, null)
        }, LinearLayout.LayoutParams(0, -2, 1f).also { it.leftMargin = ui.dp(4) })
        box.addView(actions, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = ui.dp(12) })

        for (t in tabs.sortedByDescending { it.lastActive }) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.setPadding(ui.dp(14), ui.dp(12), ui.dp(8), ui.dp(12))
            card.background = Theme.round(
                if (t === cur) pal.sel else pal.card,
                ui.dpf(18),
                if (t === cur) pal.accent else pal.line,
                ui.dp(1)
            )

            val badge = ui.text(if (t.isPrivate) "◉" else t.label().take(1).uppercase(), 17f, true)
            badge.gravity = Gravity.CENTER
            badge.setTextColor(if (t.isPrivate) pal.base else pal.text)
            badge.background = Theme.round(if (t.isPrivate) pal.accent else pal.field, ui.dpf(15))
            card.addView(badge, LinearLayout.LayoutParams(ui.dp(42), ui.dp(42)).also { it.rightMargin = ui.dp(12) })

            val words = LinearLayout(this)
            words.orientation = LinearLayout.VERTICAL
            val name = ui.text(t.label(), 14.5f, true)
            name.maxLines = 1
            name.ellipsize = TextUtils.TruncateAt.END
            val sub = ui.text(
                if (t.home) "Home" else "${if (t.secure) "Secure · " else ""}${t.host()}",
                12f,
                false,
                pal.hint
            )
            sub.maxLines = 1
            sub.ellipsize = TextUtils.TruncateAt.END
            words.addView(name)
            words.addView(sub)
            card.addView(words, LinearLayout.LayoutParams(0, -2, 1f))

            val close = ui.icon(R.drawable.ic_close, "Close tab", pal.hint)
            close.setOnClickListener {
                ui.press(it)
                closeTab(t)
                closeSheet()
                tabsSheet()
            }
            card.addView(close, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
            card.setOnClickListener {
                ui.press(it)
                closeSheet()
                switchTo(t)
            }
            box.addView(card, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = ui.dp(7) })
        }

        box.addView(ui.row("Close private tabs", "Immediately destroys every private session", R.drawable.ic_eye_off) {
            closeSheet()
            closeAllTabs(true)
        })
        if (tabs.size > 1) {
            box.addView(ui.row("Close all tabs", "Keep one fresh normal tab", R.drawable.ic_trash) {
                closeSheet()
                closeAllTabs(false)
            })
        }
        openSheet(box)
    }

    private fun shieldSheet() {
        val t = cur ?: return
        val host = t.host()
        val off = host.isNotBlank() && store.siteShieldOff(host)
        val box = sheetBox(if (host.isBlank()) "Privacy shields" else host)

        val score = LinearLayout(this)
        score.orientation = LinearLayout.VERTICAL
        score.gravity = Gravity.CENTER
        score.setPadding(0, ui.dp(4), 0, ui.dp(18))
        val number = ui.text("0", 40f, true, pal.accent)
        number.gravity = Gravity.CENTER
        val detail = ui.text(
            if (off) "Shields are disabled for this site" else "tracker requests blocked on this page",
            13f,
            false,
            pal.hint
        )
        detail.gravity = Gravity.CENTER
        score.addView(number)
        score.addView(detail)
        box.addView(score)
        ui.countUp(number, 0, t.blocked)

        if (host.isNotBlank()) {
            box.addView(ui.toggle(
                "Shields for this site",
                if (off) "Protection is disabled" else "Tracker and cookie protection is active",
                !off
            ) { enabled ->
                store.setSiteShieldOff(host, !enabled)
                updateShield()
                t.session.reload()
            })

            val siteJs = store.siteJs(host)
            box.addView(ui.toggle(
                "JavaScript for this site",
                when (siteJs) {
                    null -> "Using global setting"
                    true -> "Explicitly allowed"
                    false -> "Explicitly blocked"
                },
                siteJs ?: store.js
            ) { enabled ->
                store.setSiteJs(host, enabled)
                try { t.session.settings.javaScriptEnabled = enabled } catch (_: Throwable) {}
                t.session.reload()
            })

            box.addView(ui.toggle(
                "Desktop site",
                "Remembered for $host",
                store.siteDesktop(host)
            ) { enabled ->
                store.setSiteDesktop(host, enabled)
                t.desktop = enabled
                applyDesktop(t)
                t.session.reload()
            })
        }

        box.addView(ui.header("Protection"))
        box.addView(ui.row("Tracking protection", TRACK_NAMES[store.tracking], R.drawable.ic_shield) {
            closeSheet()
            trackingSheet()
        })
        box.addView(ui.row(
            "HTTPS-only mode",
            if (store.httpsOnly) "Unsafe HTTP connections are upgraded or blocked" else "Disabled",
            R.drawable.ic_lock
        ) {
            store.httpsOnly = !store.httpsOnly
            applyEngineSettings()
            closeSheet()
            shieldSheet()
        })
        box.addView(ui.row(
            "Global Privacy Control",
            if (store.gpc) "Tells sites not to sell or share your data" else "Disabled",
            R.drawable.ic_eye_off
        ) {
            store.gpc = !store.gpc
            applyEngineSettings()
            closeSheet()
            shieldSheet()
        })
        openSheet(box)
    }

    private fun siteSheet() {
        val t = cur ?: return
        if (t.home) {
            privacySheet()
            return
        }
        val box = sheetBox(t.host().ifBlank { "Site information" })
        val state = if (t.secure) "Connection encrypted" else "Connection is not secure"
        box.addView(ui.row(state, t.url, if (t.secure) R.drawable.ic_lock else R.drawable.ic_globe) {})
        box.addView(ui.row("Copy address", t.url, R.drawable.ic_copy) {
            copy(t.url)
            closeSheet()
        })
        box.addView(ui.row("Share page", t.label(), R.drawable.ic_share) {
            closeSheet()
            sharePage()
        })
        box.addView(ui.row("Open externally", "Choose another app", R.drawable.ic_globe) {
            closeSheet()
            openExternal(t.url)
        })
        box.addView(ui.row("Site settings", "JavaScript, shields and desktop mode", R.drawable.ic_sliders) {
            closeSheet()
            shieldSheet()
        })
        openSheet(box)
    }

    private fun privacySheet() {
        val box = sheetBox("Privacy")

        box.addView(ui.toggle(
            "Global Privacy Control",
            "Ask sites not to sell or share your data",
            store.gpc
        ) {
            store.gpc = it
            applyEngineSettings()
        })
        box.addView(ui.toggle(
            "HTTPS-only mode",
            "Upgrade or block insecure connections",
            store.httpsOnly
        ) {
            store.httpsOnly = it
            applyEngineSettings()
        })
        box.addView(ui.toggle(
            "Fingerprinting protection",
            "Reduce identifying browser signals",
            store.fingerprint
        ) {
            store.fingerprint = it
            applyEngineSettings()
        })
        box.addView(ui.toggle(
            "Reject cookie banners",
            "Gecko attempts to reject supported consent dialogs",
            store.cookieBanners
        ) {
            store.cookieBanners = it
            applyEngineSettings()
        })
        box.addView(ui.toggle(
            "Block ads and analytics",
            "Adds advertising, analytics and social trackers",
            store.ads
        ) {
            store.ads = it
            applyEngineSettings()
            cur?.session?.reload()
        })
        box.addView(ui.toggle(
            "Save browsing history",
            "Private tabs never save history",
            store.saveHistory
        ) {
            store.saveHistory = it
        })
        box.addView(ui.toggle(
            "Clear data on exit",
            "Remove cookies, cache, history and storage",
            store.clearOnExit
        ) {
            store.clearOnExit = it
        })
        box.addView(ui.toggle(
            "Lock private tabs",
            "Require device biometrics after leaving DELTA",
            store.lockPrivate
        ) {
            store.lockPrivate = it
            if (it) unlocked = false
        })
        box.addView(ui.row("Tracking protection", TRACK_NAMES[store.tracking], R.drawable.ic_shield) {
            closeSheet()
            trackingSheet()
        })
        box.addView(ui.row("Clear browsing data", "Cookies, cache, storage and history", R.drawable.ic_trash) {
            closeSheet()
            confirmClearData()
        })
        openSheet(box)
    }

    private fun trackingSheet() {
        val box = sheetBox("Tracking protection")
        val descriptions = arrayOf(
            "Disable Gecko anti-tracking. Unsafe for everyday use.",
            "Balanced protection with fewer site compatibility problems.",
            "Blocks known trackers, social trackers, analytics, ads and cryptomining."
        )
        for (i in TRACK_NAMES.indices) {
            box.addView(ui.row(
                TRACK_NAMES[i],
                descriptions[i],
                if (i == store.tracking) R.drawable.ic_check else R.drawable.ic_shield
            ) {
                store.tracking = i
                applyEngineSettings()
                cur?.session?.reload()
                closeSheet()
            })
        }
        openSheet(box)
    }

    private fun settingsSheet() {
        val box = sheetBox("Settings")
        box.addView(ui.header("Appearance"))
        box.addView(ui.toggle("Follow system theme", "Match Android light and dark mode", store.followSystem) {
            store.followSystem = it
            applyTheme()
        })
        box.addView(ui.row("Theme", store.mode.name.lowercase().replaceFirstChar { it.uppercase() }, R.drawable.ic_moon) {
            closeSheet()
            themeSheet()
        })
        box.addView(ui.toggle("Dark web content", "Ask websites to use their dark colour scheme", store.webDark) {
            store.webDark = it
            applyEngineSettings()
        })
        box.addView(ui.row("Text size", FONT_NAMES[store.textSize], R.drawable.ic_text) {
            closeSheet()
            textSizeSheet()
        })

        box.addView(ui.header("Search"))
        box.addView(ui.row("Search engine", ENGINE_NAMES[store.engine], R.drawable.ic_search) {
            closeSheet()
            engineSheet()
        })

        box.addView(ui.header("Browsing"))
        box.addView(ui.toggle("JavaScript", "Required by most interactive websites", store.js) {
            store.js = it
            applyEngineSettings()
            cur?.session?.reload()
        })
        box.addView(ui.toggle("Restore tabs", "Reopen normal tabs after restarting", store.restoreTabs) {
            store.restoreTabs = it
        })
        box.addView(ui.toggle("Swipe between tabs", "Swipe left or right on the bottom toolbar", store.swipeNav) {
            store.swipeNav = it
        })
        box.addView(ui.toggle("Allow autoplay", "Permit sites to start media automatically", store.autoplay) {
            store.autoplay = it
        })

        box.addView(ui.header("Privacy"))
        box.addView(ui.row("Privacy settings", "Shields, GPC, HTTPS and deletion", R.drawable.ic_shield) {
            closeSheet()
            privacySheet()
        })
        openSheet(box)
    }

    private fun themeSheet() {
        val box = sheetBox("Theme")
        val values = arrayOf(Mode.LIGHT, Mode.DARK, Mode.OLED)
        val subs = arrayOf(
            "Bright surfaces for daylight",
            "Low-glare charcoal surfaces",
            "Pure black for OLED displays"
        )
        for (i in values.indices) {
            box.addView(ui.row(
                values[i].name.lowercase().replaceFirstChar { it.uppercase() },
                subs[i],
                if (store.mode == values[i]) R.drawable.ic_check else if (values[i] == Mode.LIGHT) R.drawable.ic_sun else R.drawable.ic_moon
            ) {
                store.mode = values[i]
                store.followSystem = false
                closeSheet()
                applyTheme()
            })
        }
        openSheet(box)
    }

    private fun engineSheet() {
        val box = sheetBox("Search engine")
        for (i in ENGINE_NAMES.indices) {
            box.addView(ui.row(
                ENGINE_NAMES[i],
                if (i == 6) "Use a URL containing %s" else ENGINE_URLS[i],
                if (store.engine == i) R.drawable.ic_check else R.drawable.ic_search
            ) {
                if (i == 6) {
                    closeSheet()
                    customEngineSheet()
                } else {
                    store.engine = i
                    closeSheet()
                    rebuildHome()
                }
            })
        }
        openSheet(box)
    }

    private fun customEngineSheet() {
        val box = sheetBox("Custom search engine")
        box.addView(ui.text("Enter a search URL. Use %s where the search query belongs.", 13.5f, false, pal.hint).also {
            it.setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(10))
        })
        val field = field("https://example.com/search?q=%s")
        field.setText(store.customEngine)
        box.addView(field, LinearLayout.LayoutParams(-1, ui.dp(48)).also { it.bottomMargin = ui.dp(8) })
        box.addView(ui.row("Save custom engine", null, R.drawable.ic_check) {
            val value = field.text.toString().trim()
            if (!value.startsWith("https://") || !value.contains("%s")) {
                toast("Use an HTTPS URL containing %s")
                ui.shake(field)
            } else {
                store.customEngine = value
                store.engine = 6
                closeSheet()
                rebuildHome()
            }
        })
        openSheet(box)
    }

    private fun textSizeSheet() {
        val box = sheetBox("Text size")
        for (i in FONT_NAMES.indices) {
            box.addView(ui.row(
                FONT_NAMES[i],
                "${(FONT[i] * 100).toInt()}%",
                if (store.textSize == i) R.drawable.ic_check else R.drawable.ic_text
            ) {
                store.textSize = i
                applyEngineSettings()
                cur?.session?.reload()
                closeSheet()
            })
        }
        openSheet(box)
    }

    private fun bookmarksSheet() {
        librarySheet("Bookmarks", "bookmarks", store.list("bookmarks"))
    }

    private fun historySheet() {
        librarySheet("History", "history", store.list("history"))
    }

    private fun librarySheet(title: String, key: String, entries: List<Entry>) {
        val box = sheetBox(title)
        if (entries.isEmpty()) {
            val empty = ui.text("Nothing here yet.", 15f, false, pal.hint)
            empty.gravity = Gravity.CENTER
            empty.setPadding(0, ui.dp(30), 0, ui.dp(34))
            box.addView(empty)
        } else {
            val search = field("Search $title")
            box.addView(search, LinearLayout.LayoutParams(-1, ui.dp(46)).also { it.bottomMargin = ui.dp(10) })

            val results = LinearLayout(this)
            results.orientation = LinearLayout.VERTICAL
            box.addView(results)

            fun render(q: String) {
                results.removeAllViews()
                val filtered = entries.filter {
                    q.isBlank() || it.title.contains(q, true) || it.url.contains(q, true)
                }.take(150)
                for (e in filtered) {
                    val row = ui.row(e.title.ifBlank { hostOf(e.url) }, e.url, if (key == "bookmarks") R.drawable.ic_star else R.drawable.ic_clock) {
                        closeSheet()
                        go(e.url)
                    }
                    row.setOnLongClickListener {
                        store.remove(key, e.url)
                        results.removeView(row)
                        toast("Removed")
                        true
                    }
                    results.addView(row)
                }
            }
            render("")
            search.addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) = render(s.toString())
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })

            box.addView(ui.row("Clear $title", "Long-press one item to remove only that item", R.drawable.ic_trash) {
                store.clear(key)
                closeSheet()
                if (key == "bookmarks") rebuildHome()
                toast("$title cleared")
            })
        }
        openSheet(box)
    }

    private fun recentlyClosedSheet() {
        val box = sheetBox("Recently closed")
        if (closed.isEmpty()) {
            box.addView(ui.text("No recently closed tabs.", 15f, false, pal.hint).also {
                it.gravity = Gravity.CENTER
                it.setPadding(0, ui.dp(24), 0, ui.dp(30))
            })
        } else {
            for (e in closed.toList()) {
                box.addView(ui.row(e.title, e.url, R.drawable.ic_restore) {
                    closed.remove(e)
                    closeSheet()
                    newTab(false, e.url)
                })
            }
        }
        openSheet(box)
    }

    private fun downloadsSheet() {
        val box = sheetBox("Downloads")
        if (downloads.isEmpty()) {
            box.addView(ui.text("No downloads this session.", 15f, false, pal.hint).also {
                it.gravity = Gravity.CENTER
                it.setPadding(0, ui.dp(28), 0, ui.dp(34))
            })
        } else {
            for (d in downloads.reversed()) {
                val state = when (d.state) {
                    0 -> "${formatBytes(d.read)} of ${formatBytes(d.total)}"
                    1 -> "Paused"
                    2 -> "Complete"
                    3 -> "Failed"
                    else -> "Cancelled"
                }
                box.addView(ui.row(d.name, state, R.drawable.ic_download) {
                    if (d.state == 2 && d.uri != null) {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, d.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (_: Exception) {
                            toast("No app can open this file")
                        }
                    }
                })
            }
        }
        openSheet(box)
    }

    private fun aboutSheet() {
        val box = sheetBox("About DELTA")
        val logo = ui.text("Δ", 56f, true, pal.accent)
        logo.gravity = Gravity.CENTER
        box.addView(logo, LinearLayout.LayoutParams(-1, -2))
        val desc = ui.text(
            "DELTA 2.0\nA privacy-focused Android browser powered by Mozilla GeckoView.\n\n" +
                "Private sessions, Gecko tracking protection, cookie isolation, HTTPS-only mode, " +
                "Global Privacy Control, biometric locking and no browser analytics.",
            14f,
            false,
            pal.hint
        )
        desc.gravity = Gravity.CENTER
        desc.setLineSpacing(0f, 1.25f)
        desc.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(18))
        box.addView(desc)
        box.addView(ui.row("Project on GitHub", "ashishvinodh16-3301/MyBrowser", R.drawable.ic_globe) {
            closeSheet()
            newTab(false, "https://github.com/ashishvinodh16-3301/MyBrowser")
        })
        openSheet(box)
    }

    private fun permissionSheet(origin: String, what: String, done: (Boolean) -> Unit) {
        val box = sheetBox("Site permission")
        box.addView(ui.text(hostOf(origin).ifBlank { origin }, 15f, true).also {
            it.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(5))
        })
        box.addView(ui.text("This site wants to $what.", 14f, false, pal.hint).also {
            it.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(14))
        })
        box.addView(ui.row("Allow once", "Permission ends with this session", R.drawable.ic_check) {
            closeSheet()
            done(true)
        })
        box.addView(ui.row("Block", "Do not grant this request", R.drawable.ic_close) {
            closeSheet()
            done(false)
        })
        openSheet(box) { done(false) }
    }

    private fun externalSheet(uri: String) {
        val box = sheetBox("Open another app?")
        box.addView(ui.text(uri.take(220), 13f, false, pal.hint).also {
            it.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(14))
        })
        box.addView(ui.row("Open", "Leave DELTA and continue in another app", R.drawable.ic_globe) {
            closeSheet()
            openExternal(uri)
        })
        box.addView(ui.row("Cancel", "Stay in DELTA", R.drawable.ic_close) {
            closeSheet()
        })
        openSheet(box)
    }

    private fun contextSheet(el: GeckoSession.ContentDelegate.ContextElement) {
        val box = sheetBox("Page action")
        val link = el.linkUri
        val src = el.srcUri
        if (!link.isNullOrBlank()) {
            box.addView(ui.row("Open link", link, R.drawable.ic_globe) {
                closeSheet()
                go(link)
            })
            box.addView(ui.row("Open in new tab", link, R.drawable.ic_plus) {
                closeSheet()
                newTab(cur?.isPrivate == true, link)
            })
            box.addView(ui.row("Open in private tab", link, R.drawable.ic_eye_off) {
                closeSheet()
                newTab(true, link)
            })
            box.addView(ui.row("Copy link", link, R.drawable.ic_copy) {
                copy(link)
                closeSheet()
            })
            box.addView(ui.row("Share link", link, R.drawable.ic_share) {
                closeSheet()
                shareText(link)
            })
        }
        if (!src.isNullOrBlank()) {
            box.addView(ui.row("Open media", src, R.drawable.ic_globe) {
                closeSheet()
                newTab(cur?.isPrivate == true, src)
            })
            box.addView(ui.row("Copy media address", src, R.drawable.ic_copy) {
                copy(src)
                closeSheet()
            })
        }
        if (link.isNullOrBlank() && src.isNullOrBlank()) {
            box.addView(ui.text("No actions are available for this element.", 14f, false, pal.hint).also {
                it.setPadding(0, ui.dp(10), 0, ui.dp(20))
            })
        }
        openSheet(box)
    }

    private fun confirmClearData() {
        val box = sheetBox("Clear browsing data?")
        box.addView(ui.text(
            "This removes history, cookies, cached files and site storage. Bookmarks and settings remain.",
            14f,
            false,
            pal.hint
        ).also { it.setPadding(ui.dp(5), 0, ui.dp(5), ui.dp(14)) })
        box.addView(ui.row("Clear now", "This cannot be undone", R.drawable.ic_trash) {
            closeSheet()
            wipeData()
        })
        box.addView(ui.row("Cancel", null, R.drawable.ic_close) { closeSheet() })
        openSheet(box)
    }

    // ================================================================ page tools
    private fun toggleBookmark() {
        val t = cur ?: return
        if (t.url.isBlank() || t.home) {
            toast("Open a page first")
            return
        }
        if (store.has("bookmarks", t.url)) {
            store.remove("bookmarks", t.url)
            toast("Bookmark removed")
        } else {
            store.push("bookmarks", Entry(t.label(), t.url), 500)
            toast("Bookmarked")
        }
        rebuildHome()
    }

    private fun sharePage() {
        val t = cur ?: return
        if (t.url.isBlank()) return
        shareText("${t.label()}\n${t.url}")
    }

    private fun shareText(value: String) {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "text/plain"
        i.putExtra(Intent.EXTRA_TEXT, value)
        startActivity(Intent.createChooser(i, "Share"))
    }

    private fun copy(value: String) {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("DELTA", value))
        toast("Copied")
    }

    private fun openExternal(value: String) {
        if (value.isBlank()) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value)))
        } catch (_: Exception) {
            toast("No app can open this")
        }
    }

    private fun toggleDesktop() {
        val t = cur ?: return
        t.desktop = !t.desktop
        val host = t.host()
        if (host.isNotBlank()) store.setSiteDesktop(host, t.desktop)
        applyDesktop(t)
        t.session.reload()
        toast(if (t.desktop) "Desktop site on" else "Mobile site on")
    }

    private fun applyDesktop(t: Tab) {
        try {
            t.session.settings.userAgentMode =
                if (t.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        } catch (_: Throwable) {}
    }

    private fun readerMode() {
        val t = cur ?: return
        if (t.url.isBlank() || t.home) {
            toast("Open an article first")
            return
        }
        val encoded = Uri.encode(t.url)
        newTab(t.isPrivate, "about:reader?url=$encoded")
    }

    private fun openFind() {
        if (cur?.home != false) {
            toast("Open a page first")
            return
        }
        findOpen = true
        findBar.visibility = View.VISIBLE
        ui.fadeIn(findBar)
        findField.setText("")
        findLabel.text = ""
        findField.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .showSoftInput(findField, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun doFind(forward: Boolean) {
        val text = findField.text.toString()
        if (text.isBlank()) return
        try {
            cur?.session?.findInPage(
                text,
                if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS
            )
            findLabel.text = if (forward) "Next" else "Previous"
        } catch (_: Throwable) {
            toast("Find is unavailable")
        }
    }

    private fun closeFind() {
        findOpen = false
        findBar.visibility = View.GONE
        hideKb(findField)
    }

    private fun printPage() {
        toast("Print support depends on the installed Android print service")
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(cur?.url ?: return))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            startActivity(i)
        } catch (_: Exception) {
            toast("Unable to open print preview")
        }
    }

    // ================================================================ downloads
    private fun startDownload(response: WebResponse) {
        val url = response.uri
        val mime = response.headers["Content-Type"]
        val disposition = response.headers["Content-Disposition"]
        val name = URLUtil.guessFileName(url, disposition, mime)
        val length = response.headers["Content-Length"]?.toLongOrNull() ?: -1L
        val d = Download(name, length)
        downloads.add(d)

        try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime ?: "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create file")
            d.uri = uri
            d.stream = response.body
            d.state = 0
            toast("Downloading $name")

            Thread {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        response.body.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (d.state == 4) throw InterruptedException()
                                while (d.state == 1) Thread.sleep(120)
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                d.read += n
                                runOnUiThread { d.onUpdate?.invoke() }
                            }
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                    d.state = 2
                    runOnUiThread {
                        toast("$name downloaded")
                        d.onUpdate?.invoke()
                    }
                } catch (_: Throwable) {
                    d.state = if (d.state == 4) 4 else 3
                    try { contentResolver.delete(uri, null, null) } catch (_: Throwable) {}
                    runOnUiThread {
                        toast(if (d.state == 4) "Download cancelled" else "Download failed")
                        d.onUpdate?.invoke()
                    }
                }
            }.start()
        } catch (_: Throwable) {
            d.state = 3
            toast("Unable to start download")
        }
    }

    private fun formatBytes(v: Long): String {
        if (v < 0) return "Unknown size"
        if (v < 1024) return "$v B"
        if (v < 1024 * 1024) return String.format(Locale.US, "%.1f KB", v / 1024.0)
        if (v < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", v / 1048576.0)
        return String.format(Locale.US, "%.1f GB", v / 1073741824.0)
    }

    // ================================================================ private lock
    private fun showLock() {
        if (authShowing || unlocked || cur?.isPrivate != true) return
        authShowing = true
        lockOverlay.removeAllViews()
        lockOverlay.setBackgroundColor(Color.parseColor("#0E0A1C"))
        lockOverlay.visibility = View.VISIBLE

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(ui.dp(32), ui.dp(32), ui.dp(32), ui.dp(32))
        val icon = ImageView(this)
        icon.setImageResource(R.drawable.ic_lock)
        icon.setColorFilter(Color.parseColor("#B79CFF"))
        col.addView(icon, LinearLayout.LayoutParams(ui.dp(54), ui.dp(54)))
        val title = ui.text("Private tabs locked", 25f, true, Color.WHITE)
        title.gravity = Gravity.CENTER
        title.setPadding(0, ui.dp(18), 0, ui.dp(8))
        col.addView(title)
        val sub = ui.text("Authenticate to continue your private session.", 14f, false, Color.parseColor("#A79AD3"))
        sub.gravity = Gravity.CENTER
        col.addView(sub)
        lockOverlay.addView(col, FrameLayout.LayoutParams(-1, -1))
        ui.fadeIn(col)

        val manager = BiometricManager.from(this)
        if (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) != BiometricManager.BIOMETRIC_SUCCESS) {
            authShowing = false
            unlocked = true
            lockOverlay.visibility = View.GONE
            toast("Set a screen lock to protect private tabs")
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authShowing = false
                unlocked = true
                lockOverlay.animate().alpha(0f).setDuration(180).withEndAction {
                    lockOverlay.visibility = View.GONE
                    lockOverlay.alpha = 1f
                }.start()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authShowing = false
                if (!unlocked) moveTaskToBack(true)
            }
        })

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock DELTA Private")
            .setSubtitle("Confirm your identity")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    // ================================================================ data
    private fun wipeData(silent: Boolean = false) {
        store.clear("history")
        try {
            gecko.storageController.clearData(
                StorageController.ClearFlags.ALL
            )
        } catch (_: Throwable) {}
        if (!silent) {
            toast("Browsing data cleared")
            rebuildHome()
        }
    }

    // ================================================================ small helpers
    private fun hideKb(v: View) {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(v.windowToken, 0)
        } catch (_: Exception) {}
    }

    private fun toast(value: String) {
        Toast.makeText(this, value, Toast.LENGTH_SHORT).show()
    }
}
