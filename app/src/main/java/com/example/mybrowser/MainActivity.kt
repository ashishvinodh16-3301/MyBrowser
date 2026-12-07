package com.example.mybrowser

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class MainActivity : ComponentActivity() {
    companion object { private var runtime: GeckoRuntime? = null }

    private val session = GeckoSession()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = runtime
            ?: GeckoRuntime.create(applicationContext).also { runtime = it }
        session.open(engine)

        val back = Button(this)
        back.text = "<"
        val forward = Button(this)
        forward.text = ">"
        val reload = Button(this)
        reload.text = "R"
        val urlBar = EditText(this)
        urlBar.setSingleLine()
        urlBar.imeOptions = EditorInfo.IME_ACTION_GO
        urlBar.hint = "Search or type address"

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.addView(back)
        bar.addView(forward)
        bar.addView(reload)
        bar.addView(urlBar, LinearLayout.LayoutParams(0, -2, 1f))

        val web = GeckoView(this)
        web.setSession(session)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.fitsSystemWindows = true
        root.addView(bar)
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        back.setOnClickListener { session.goBack() }
        forward.setOnClickListener { session.goForward() }
        reload.setOnClickListener { session.reload() }
        urlBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                session.loadUri(toAddress(urlBar.text.toString()))
                urlBar.clearFocus()
                true
            } else {
                false
            }
        }

        session.loadUri("https://www.wikipedia.org")
    }

    private fun toAddress(input: String): String {
        val text = input.trim()
        return if (text.startsWith("http://") || text.startsWith("https://")) {
            text
        } else if (text.contains(" ") || !text.contains(".")) {
            "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(text, "UTF-8")
        } else {
            "https://$text"
        }
    }

    override fun onDestroy() {
        session.close()
        super.onDestroy()
    }
}
