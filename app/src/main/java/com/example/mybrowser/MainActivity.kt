package com.example.mybrowser

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class MainActivity : ComponentActivity() {
    companion object { private var runtime: GeckoRuntime? = null }

    private val session = GeckoSession()
    private var canGoBack = false
    private lateinit var urlBar: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = runtime
            ?: GeckoRuntime.create(applicationContext).also { runtime = it }
        session.open(engine)

        val back = Button(this).apply { text = "<" }
        val forward = Button(this).apply { text = ">" }
        val reload = Button(this).apply { text = "R" }
        urlBar = EditText(this).apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_GO
            hint = "Search or type address"
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(back)
            addView(forward)
            addView(reload)
            addView(urlBar, LinearLayout.LayoutParams(0, -2, 1f))
        }

        val web = GeckoView(this)
        web.setSession(session)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(bar)
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)

        back.setOnClickListener { session.goBack() }
        forward.setOnClickListener { session.goForward() }
        reload.setOnClickListener { session.reload() }
        urlBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                session.loadUri(toAddress(urlBar.text.toString()))
                urlBar.clearFocus()
                true
            } else false
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (!urlBar.hasFocus()) urlBar.setText(url ?: "")
            }

            override fun onCanGoBack(session: GeckoSession, value: Boolean) {
                canGoBack = value
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (canGoBack) session.goBack() else finish()
            }
        })

        session.loadUri("https://www.wikipedia.org")
    }

    private fun toAddress(input: String): String {
        val text = input.trim()
        return when {
            text.startsWith("http://") || text.startsWith("https://") -> text
            text.contains(" ") || !text.contains(".") ->
                "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(text, "UTF-8")
            else -> "https://$text"
        }
    }

    override fun onDestroy() {
        session.close()
        super.onDestroy()
    }
}
