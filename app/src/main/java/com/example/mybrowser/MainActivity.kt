package com.example.mybrowser

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class MainActivity : ComponentActivity() {
    companion object { private var runtime: GeckoRuntime? = null }

    // Change the name shown on the home page here
    private val appName = "MyBrowser"

    private val engineNames = arrayOf("DuckDuckGo", "Google", "Bing", "Brave", "Ecosia")
    private val engineUrls = arrayOf(
        "https://duckduckgo.com/?q=",
        "https://www.google.com/search?q=",
        "https://www.bing.com/search?q=",
        "https://search.brave.com/search?q=",
        "https://www.ecosia.org/search?q="
    )

    private val session = GeckoSession()
    private lateinit var prefs: SharedPreferences
    private var dark = true
    private var engine = 0
    private var onHome = true

    private lateinit var root: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var homeRoot: FrameLayout
    private lateinit var homeColumn: LinearLayout
    private lateinit var homeTitle: TextView
    private lateinit var homeHint: TextView
    private lateinit var homeSearch: EditText
    private lateinit var urlBar: EditText
    private lateinit var icons: List<ImageView>

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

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
        f.setPadding(dp(20), dp(8), dp(20), dp(8))
        return f
    }

    // ---- Icon animations ----
    private fun nudge(v: View, dx: Float) {
        v.animate().translationX(dx).setDuration(80).withEndAction {
            v.animate().translationX(0f).setDuration(140).start()
        }.start()
    }

    private fun spin(v: View) {
        v.animate().rotationBy(360f).setDuration(600).start()
    }

    private fun pop(v: View) {
        v.animate().scaleX(0.8f).scaleY(0.8f).setDuration(80).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
    }

    // ---- Theme ----
    private fun applyTheme() {
        val base = if (dark) Color.parseColor("#181825") else Color.WHITE
        val fieldBg = if (dark) Color.parseColor("#2A2A3C") else Color.parseColor("#EDEDF2")
        val text = if (dark) Color.WHITE else Color.parseColor("#1B1B1F")
        val hint = if (dark) Color.parseColor("#9A9AB0") else Color.parseColor("#6B6B78")

        root.setBackgroundColor(base)
        content.setBackgroundColor(base)
        bar.setBackgroundColor(base)
        homeRoot.setBackgroundColor(base)
        homeTitle.setTextColor(text)
        homeHint.setTextColor(hint)
        for (box in listOf(urlBar, homeSearch)) {
            box.setTextColor(text)
            box.setHintTextColor(hint)
            val shape = GradientDrawable()
            shape.setColor(fieldBg)
            shape.cornerRadius = dp(26).toFloat()
            box.background = shape
        }
        for (icon in icons) {
            icon.setColorFilter(text)
        }
    }

    private fun updateHint() {
        homeHint.text = "Searching with " + engineNames[engine]
        homeSearch.hint = "Search or type address"
        urlBar.hint = "Search or type address"
    }

    // ---- Home page / navigation ----
    private fun showHome(show: Boolean) {
        onHome = show
        if (show) {
            bar.visibility = View.GONE
            homeRoot.alpha = 0f
            homeRoot.visibility = View.VISIBLE
            homeRoot.animate().alpha(1f).setDuration(220).start()
        } else {
            bar.visibility = View.VISIBLE
            homeRoot.animate().alpha(0f).setDuration(180).withEndAction {
                homeRoot.visibility = View.GONE
            }.start()
        }
    }

    private fun hideKeyboard(v: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun go(input: String, from: View) {
        val text = input.trim()
        if (text.isEmpty()) return
        val address = toAddress(text)
        session.loadUri(address)
        urlBar.setText(address)
        homeSearch.setText("")
        from.clearFocus()
        hideKeyboard(from)
        if (onHome) showHome(false)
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

    // ---- Settings ----
    private fun openSettings() {
        val themeLabel = if (dark) "Switch to light theme" else "Switch to dark theme"
        val items = arrayOf(themeLabel, "Search engine: " + engineNames[engine])
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(items) { _, which ->
                if (which == 0) {
                    dark = !dark
                    prefs.edit().putBoolean("dark", dark).apply()
                    applyTheme()
                } else {
                    chooseEngine()
                }
            }
            .show()
    }

    private fun chooseEngine() {
        AlertDialog.Builder(this)
            .setTitle("Search engine")
            .setSingleChoiceItems(engineNames, engine) { dialog, which ->
                engine = which
                prefs.edit().putInt("engine", engine).apply()
                updateHint()
                dialog.dismiss()
            }
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        dark = prefs.getBoolean("dark", true)
        engine = prefs.getInt("engine", 0)
        if (engine < 0 || engine >= engineNames.size) engine = 0

        val gecko = runtime
            ?: GeckoRuntime.create(applicationContext).also { runtime = it }
        session.open(gecko)

        val back = makeIcon(R.drawable.ic_back, "Back")
        val forward = makeIcon(R.drawable.ic_forward, "Forward")
        val reload = makeIcon(R.drawable.ic_reload, "Reload")
        val homeBtn = makeIcon(R.drawable.ic_home, "Home")
        val menu = makeIcon(R.drawable.ic_menu, "Menu")
        val homeMenu = makeIcon(R.drawable.ic_menu, "Menu")
        icons = listOf(back, forward, reload, homeBtn, menu, homeMenu)

        urlBar = makeField()
        homeSearch = makeField()

        // Top bar (shown while browsing)
        bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(4), dp(6), dp(4), dp(6))
        bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(forward, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(reload, LinearLayout.LayoutParams(dp(44), dp(44)))
        val fieldLp = LinearLayout.LayoutParams(0, dp(44), 1f)
        fieldLp.setMargins(dp(4), 0, dp(4), 0)
        bar.addView(urlBar, fieldLp)
        bar.addView(homeBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(menu, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.visibility = View.GONE

        // Home page with centred search
        homeTitle = TextView(this)
        homeTitle.text = appName
        homeTitle.textSize = 34f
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

        homeRoot = FrameLayout(this)
        homeRoot.addView(homeColumn, FrameLayout.LayoutParams(-1, -1))
        val menuLp = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.END)
        menuLp.setMargins(0, dp(8), dp(8), 0)
        homeRoot.addView(homeMenu, menuLp)

        // The web page sits under the home page
        val web = GeckoView(this)
        web.setSession(session)

        content = FrameLayout(this)
        content.addView(web, FrameLayout.LayoutParams(-1, -1))
        content.addView(homeRoot, FrameLayout.LayoutParams(-1, -1))

        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.fitsSystemWindows = true
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        applyTheme()
        updateHint()

        back.setOnClickListener { nudge(it, -14f); session.goBack() }
        forward.setOnClickListener { nudge(it, 14f); session.goForward() }
        reload.setOnClickListener { spin(it); session.reload() }
        homeBtn.setOnClickListener { pop(it); showHome(true) }
        menu.setOnClickListener { pop(it); openSettings() }
        homeMenu.setOnClickListener { pop(it); openSettings() }
        onGo(urlBar)
        onGo(homeSearch)
    }

    override fun onDestroy() {
        session.close()
        super.onDestroy()
    }
}
