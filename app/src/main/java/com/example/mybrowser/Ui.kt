package com.example.mybrowser

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

class Ui(private val ctx: Context, var pal: Palette) {

    fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    fun dpf(v: Int): Float = v * ctx.resources.displayMetrics.density

    fun text(s: String, size: Float, bold: Boolean = false, color: Int = pal.text): TextView {
        val t = TextView(ctx)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    fun icon(res: Int, desc: String, tint: Int = pal.text): ImageView {
        val v = ImageView(ctx)
        v.setImageResource(res)
        v.contentDescription = desc
        v.setColorFilter(tint)
        v.setPadding(dp(12), dp(12), dp(12), dp(12))
        v.background = Theme.ripple(ctx, 0, dpf(24), pal.accent)
        v.isClickable = true
        v.isFocusable = true
        return v
    }

    fun row(title: String, sub: String?, iconRes: Int?, onClick: () -> Unit): View {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        row.background = Theme.ripple(ctx, pal.card, dpf(16), pal.accent)
        row.isClickable = true
        row.setOnClickListener { press(it); onClick() }
        if (iconRes != null) {
            val ic = ImageView(ctx)
            ic.setImageResource(iconRes)
            ic.setColorFilter(pal.accent)
            row.addView(ic, LinearLayout.LayoutParams(dp(22), dp(22)).also { it.rightMargin = dp(14) })
        }
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.addView(text(title, 15f, true))
        if (sub != null) {
            val s = text(sub, 12.5f, false, pal.hint)
            s.maxLines = 1
            s.ellipsize = android.text.TextUtils.TruncateAt.END
            col.addView(s)
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(6)
        row.layoutParams = lp
        return row
    }

    fun toggle(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(10), dp(14), dp(10))
        row.background = Theme.round(pal.card, dpf(16))
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.addView(text(title, 15f, true))
        if (sub != null) col.addView(text(sub, 12.5f, false, pal.hint))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(ctx)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { v, b -> press(v); onChange(b) }
        row.addView(sw)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(6)
        row.layoutParams = lp
        return row
    }

    fun header(s: String): TextView {
        val t = text(s.uppercase(), 11.5f, true, pal.hint)
        t.letterSpacing = 0.08f
        t.setPadding(dp(6), dp(14), dp(6), dp(8))
        return t
    }

    fun chip(s: String, selected: Boolean, onClick: () -> Unit): TextView {
        val t = text(s, 13f, true, if (selected) pal.base else pal.text)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(14), dp(8), dp(14), dp(8))
        t.background = Theme.round(if (selected) pal.accent else pal.field, dpf(20))
        t.setOnClickListener { press(it); onClick() }
        return t
    }

    // ---- animations ----
    fun press(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(70).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(OvershootInterpolator(2f)).start()
        }.start()
    }

    fun fadeIn(v: View, delay: Long = 0, fromY: Float = dpf(14)) {
        v.alpha = 0f
        v.translationY = fromY
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(260)
            .setInterpolator(DecelerateInterpolator(2f)).start()
    }

    fun fadeOut(v: View, end: () -> Unit) {
        v.animate().alpha(0f).translationY(dpf(10)).setDuration(160).withEndAction(end).start()
    }

    fun slideUp(v: View) {
        v.translationY = dpf(400)
        v.alpha = 0f
        v.animate().translationY(0f).alpha(1f).setDuration(300).setInterpolator(DecelerateInterpolator(2.2f)).start()
    }

    fun slideDown(v: View, end: () -> Unit) {
        v.animate().translationY(dpf(400)).alpha(0f).setDuration(200).withEndAction(end).start()
    }

    fun shake(v: View) {
        v.animate().translationX(dpf(-8)).setDuration(50).withEndAction {
            v.animate().translationX(dpf(8)).setDuration(50).withEndAction {
                v.animate().translationX(0f).setDuration(80).start()
            }.start()
        }.start()
    }

    fun spin(v: View) {
        v.animate().rotationBy(360f).setDuration(500).setInterpolator(DecelerateInterpolator()).start()
    }

    fun countUp(t: TextView, from: Int, to: Int, suffix: String = "") {
        val a = ValueAnimator.ofInt(from, to)
        a.duration = 500
        a.addUpdateListener { t.text = "${it.animatedValue}$suffix" }
        a.start()
    }

    fun stagger(parent: ViewGroup) {
        for (i in 0 until parent.childCount) fadeIn(parent.getChildAt(i), (i * 28).toLong())
    }

    fun frame(): FrameLayout = FrameLayout(ctx)
}
