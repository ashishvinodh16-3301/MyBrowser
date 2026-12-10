package com.example.mybrowser

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList

enum class Mode { LIGHT, DARK, OLED }

class Palette(
    val base: Int, val card: Int, val field: Int, val sel: Int,
    val text: Int, val hint: Int, val accent: Int, val line: Int
)

object Theme {
    fun of(mode: Mode, private: Boolean): Palette {
        if (private) return Palette(
            base = Color.parseColor("#0E0A1C"), card = Color.parseColor("#17112B"),
            field = Color.parseColor("#201842"), sel = Color.parseColor("#33286A"),
            text = Color.parseColor("#F4F0FF"), hint = Color.parseColor("#A79AD3"),
            accent = Color.parseColor("#B79CFF"), line = Color.parseColor("#2C2352")
        )
        return when (mode) {
            Mode.LIGHT -> Palette(
                base = Color.parseColor("#F7F7FA"), card = Color.WHITE,
                field = Color.parseColor("#ECECF2"), sel = Color.parseColor("#E1E6FF"),
                text = Color.parseColor("#15161C"), hint = Color.parseColor("#6B6E7C"),
                accent = Color.parseColor("#3D5AFE"), line = Color.parseColor("#DCDDE5")
            )
            Mode.DARK -> Palette(
                base = Color.parseColor("#0F1117"), card = Color.parseColor("#171A23"),
                field = Color.parseColor("#1F232E"), sel = Color.parseColor("#2A3147"),
                text = Color.parseColor("#F2F3F7"), hint = Color.parseColor("#9A9FB3"),
                accent = Color.parseColor("#7C9BFF"), line = Color.parseColor("#262A36")
            )
            Mode.OLED -> Palette(
                base = Color.BLACK, card = Color.parseColor("#0B0B0F"),
                field = Color.parseColor("#141418"), sel = Color.parseColor("#202029"),
                text = Color.parseColor("#F5F5F7"), hint = Color.parseColor("#8E8F9C"),
                accent = Color.parseColor("#8FA8FF"), line = Color.parseColor("#1C1C22")
            )
        }
    }

    fun round(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = radius
        if (strokeW > 0) g.setStroke(strokeW, stroke)
        return g
    }

    fun ripple(ctx: Context, color: Int, radius: Float, rippleColor: Int): RippleDrawable {
        val mask = round(Color.WHITE, radius)
        val content = round(color, radius)
        return RippleDrawable(ColorStateList.valueOf(rippleColor and 0x40FFFFFF.toInt() or 0x40000000), content, mask)
    }
}
