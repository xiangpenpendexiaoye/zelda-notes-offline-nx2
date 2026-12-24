package com.zeldanotes.offline

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

object Pal {
    val FOREST_DEEP = Color.parseColor("#173323")
    val FOREST = Color.parseColor("#2F5D3A")
    val FOREST_MID = Color.parseColor("#4F7D46")
    val LEAF = Color.parseColor("#7FA651")
    val GOLD = Color.parseColor("#C79A4B")
    val GOLD_LIGHT = Color.parseColor("#E8C783")
    val GOLD_PALE = Color.parseColor("#F4E4BF")
    val CREAM_BG = Color.parseColor("#F6F0E2")
    val CARD = Color.parseColor("#FFFCF5")
    val PARCHMENT = Color.parseColor("#F1E7D2")
    val INK = Color.parseColor("#2A241C")
    val INK_SOFT = Color.parseColor("#6F6354")
    val INK_FAINT = Color.parseColor("#9B917F")
    val LINE = Color.parseColor("#E8DECA")
    val DANGER = Color.parseColor("#B4543E")
    val DANGER_BG = Color.parseColor("#FBEBE5")
    val SUCCESS_BG = Color.parseColor("#EAF2E2")
    val SUCCESS_INK = Color.parseColor("#2F5D3A")
    val AMBER_BG = Color.parseColor("#FAF0D8")
    val WHITE_SOFT = Color.parseColor("#E9F2E4")
    val CREAM_TEXT = Color.parseColor("#F7F0DF")
}

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
fun Context.dpI(v: Number): Int = (v.toFloat() * resources.displayMetrics.density).toInt()

fun defaultTypeface(serif: Boolean = false, bold: Boolean = false, medium: Boolean = false): Typeface {
    return when {
        serif -> Typeface.create("serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        medium -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
        bold -> Typeface.create("sans-serif", Typeface.BOLD)
        else -> Typeface.create("sans-serif", Typeface.NORMAL)
    }
}

fun roundRect(color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 1f): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadius = radiusDp * 3.0f // overwritten by caller via dp? use raw px helper below
    if (strokeColor != null) g.setStroke((strokeDp * 2.5f).toInt().coerceAtLeast(1), strokeColor)
    return g
}

fun Context.rRect(color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 1f): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadius = dp(radiusDp)
    if (strokeColor != null) g.setStroke(dpI(strokeDp).coerceAtLeast(1), strokeColor)
    return g
}

fun Context.rGradient(colors: IntArray, radiusDp: Float, orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.LEFT_RIGHT): GradientDrawable {
    val g = GradientDrawable(orientation, colors)
    g.shape = GradientDrawable.RECTANGLE
    g.cornerRadius = dp(radiusDp)
    return g
}

fun Context.ripple(bg: Drawable, rippleColor: Int = 0x262A241C): Drawable {
    return RippleDrawable(ColorStateList.valueOf(rippleColor), bg, null)
}

fun Context.cardBg(radiusDp: Float = 24f, color: Int = Pal.CARD): Drawable {
    return ripple(rRect(color, radiusDp, Pal.LINE, 1f))
}

fun Context.textView(text: String, sizeSp: Float, color: Int, serif: Boolean = false, bold: Boolean = false,
                     medium: Boolean = false, gravity: Int = Gravity.START): TextView {
    val tv = TextView(this)
    tv.text = text
    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    tv.setTextColor(color)
    tv.typeface = defaultTypeface(serif, bold, medium)
    tv.gravity = gravity
    tv.includeFontPadding = false
    tv.setLineSpacing(dp(2f), 1.0f)
    return tv
}

fun Context.icon(res: Int, sizeDp: Float, tint: Int, paddingDp: Float = 0f): ImageView {
    val iv = ImageView(this)
    iv.setImageResource(res)
    iv.setColorFilter(tint)
    iv.scaleType = ImageView.ScaleType.FIT_CENTER
    if (paddingDp > 0f) iv.setPadding(dpI(paddingDp), dpI(paddingDp), dpI(paddingDp), dpI(paddingDp))
    return iv
}

fun Context.iconButton(res: Int, tint: Int, bgColor: Int, sizeDp: Float = 38f, desc: String = ""): ImageView {
    val iv = icon(res, sizeDp - 18f, tint)
    iv.contentDescription = desc
    iv.background = ripple(rRect(bgColor, sizeDp / 2f, Pal.LINE, 1f))
    iv.setPadding(dpI(9f), dpI(9f), dpI(9f), dpI(9f))
    val lp = LinearLayout.LayoutParams(dpI(sizeDp), dpI(sizeDp))
    iv.layoutParams = lp
    return iv
}

fun Context.sectionTitle(text: String): TextView {
    val tv = textView(text, 12f, Pal.INK_SOFT, bold = true)
    tv.letterSpacing = 0.06f
    return tv
}

fun Context.card(radiusDp: Float = 24f, color: Int = Pal.CARD): LinearLayout {
    val ll = LinearLayout(this)
    ll.orientation = LinearLayout.VERTICAL
    ll.background = cardBg(radiusDp, color)
    ll.elevation = dp(1.5f)
    ll.clipToOutline = true
    return ll
}

fun View.setMargins(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) {
    val lp = layoutParams
    if (lp is ViewGroup.MarginLayoutParams) {
        lp.setMargins(l, t, r, b)
        layoutParams = lp
    }
}

fun LinearLayout.addV(child: View, width: Int = ViewGroup.LayoutParams.MATCH_PARENT, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
                      weight: Float = 0f, ml: Int = 0, mt: Int = 0, mr: Int = 0, mb: Int = 0) {
    val lp = LinearLayout.LayoutParams(width, height, weight)
    lp.setMargins(ml, mt, mr, mb)
    addView(child, lp)
}

fun Context.pill(text: String, textColor: Int, bgColor: Int, sizeSp: Float = 11.5f): TextView {
    val tv = textView(text, sizeSp, textColor, medium = true, gravity = Gravity.CENTER)
    tv.background = rRect(bgColor, 20f)
    tv.setPadding(dpI(11f), dpI(5f), dpI(11f), dpI(5f))
    return tv
}

fun Context.hairline(): View {
    val v = View(this)
    v.setBackgroundColor(Pal.LINE)
    v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpI(1f))
    return v
}

fun Context.setViewBg(v: View, drawable: Drawable) { v.background = drawable }
