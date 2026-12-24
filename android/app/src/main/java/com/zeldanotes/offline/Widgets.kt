package com.zeldanotes.offline

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator

/** Rounded, gradient-filled, smoothly animated startup progress bar. */
class ProgressBarView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.PARCHMENT }
    private val rect = RectF()
    private var value = 0f
    private var animator: ValueAnimator? = null
    var failed: Boolean = false
        set(value) {
            field = value
            updateShader()
            invalidate()
        }
    private val green = intArrayOf(Pal.FOREST_MID, Pal.LEAF, Pal.GOLD)
    private val red = intArrayOf(Pal.DANGER, Color.parseColor("#D98A6F"))
    private var shader: LinearGradient? = null
    var onValue: ((Float) -> Unit)? = null

    init {
        minimumHeight = context.dpI(14f)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShader()
    }

    private fun updateShader() {
        if (width <= 0) return
        val colors = if (failed) red else green
        shader = LinearGradient(0f, 0f, width.toFloat(), 0f, colors, null, Shader.TileMode.CLAMP)
    }

    fun setProgress(p: Int, animate: Boolean = true) {
        val target = p.coerceIn(0, 100).toFloat()
        animator?.cancel()
        if (!animate) {
            value = target
            onValue?.invoke(value)
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(value, target).apply {
            duration = 520
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                value = it.animatedValue as Float
                onValue?.invoke(value)
                invalidate()
            }
            start()
        }
    }

    fun snap(p: Int) {
        animator?.cancel()
        value = p.coerceIn(0, 100).toFloat()
        onValue?.invoke(value)
        invalidate()
    }

    fun current(): Float = value

    override fun onDraw(canvas: Canvas) {
        val h = context.dp(10f)
        val top = (height - h) / 2f
        val radius = h / 2f
        rect.set(0f, top, width.toFloat(), top + h)
        canvas.drawRoundRect(rect, radius, radius, trackPaint)
        val fw = width * (value / 100f)
        if (fw <= 0.5f) return
        canvas.save()
        rect.set(0f, top, fw, top + h)
        val r = minOf(radius, fw / 2f)
        val path = android.graphics.Path()
        path.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
        canvas.clipPath(path)
        if (failed) {
            paint.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, red, null, Shader.TileMode.CLAMP)
        } else {
            if (shader == null) updateShader()
            paint.shader = shader
        }
        paint.alpha = 255
        canvas.drawRect(0f, top, fw, top + h, paint)
        // soft highlight along the top edge
        paint.shader = null
        paint.color = Color.argb(48, 255, 255, 255)
        canvas.drawRect(0f, top + h * 0.16f, fw, top + h * 0.42f, paint)
        canvas.restore()
        // glowing knob at the end
        if (fw > radius) {
            paint.shader = null
            paint.color = Color.argb(55, if (failed) 180 else 127, if (failed) 84 else 166, if (failed) 62 else 81)
            canvas.drawCircle(fw - radius, top + radius, radius * 1.55f, paint)
            paint.color = if (failed) Pal.DANGER else Pal.GOLD_LIGHT
            canvas.drawCircle(fw - radius, top + radius, radius * 0.55f, paint)
        }
    }
}

/** Small state icon for the startup checklist. */
class StepIconView(context: Context) : View(context) {
    var state: Int = 0
        set(value) { field = value; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = this@StepIconView.context.dp(1.8f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val r = width.coerceAtMost(height) / 2f - context.dp(1.5f)
        val cx = width / 2f
        val cy = height / 2f
        when (state) {
            2 -> { // done
                p.color = Pal.FOREST_MID
                canvas.drawCircle(cx, cy, r, p)
                stroke.color = Color.WHITE
                val path = android.graphics.Path()
                path.moveTo(cx - r * 0.42f, cy + r * 0.02f)
                path.lineTo(cx - r * 0.08f, cy + r * 0.36f)
                path.lineTo(cx + r * 0.48f, cy - r * 0.34f)
                canvas.drawPath(path, stroke)
            }
            1 -> { // active
                stroke.color = Pal.GOLD
                canvas.drawCircle(cx, cy, r, stroke)
                p.color = Pal.GOLD
                canvas.drawCircle(cx, cy, r * 0.42f, p)
            }
            3 -> { // failed
                p.color = Pal.DANGER
                canvas.drawCircle(cx, cy, r, p)
                stroke.color = Color.WHITE
                canvas.drawLine(cx, cy - r * 0.42f, cx, cy + r * 0.12f, stroke)
                canvas.drawPoint(cx, cy + r * 0.45f, stroke)
            }
            else -> { // pending
                stroke.color = Pal.INK_FAINT
                canvas.drawCircle(cx, cy, r, stroke)
            }
        }
    }
}

fun View.startPulse(active: Boolean) {
    if (active) {
        if (tag as? Boolean == true) return
        tag = true
        animate().alpha(0.35f).setDuration(620).withEndAction {
            if (tag as? Boolean == true) {
                animate().alpha(1f).setDuration(620).withEndAction {
                    if (tag as? Boolean == true) startPulse(true)
                }.start()
            }
        }.start()
    } else {
        tag = false
        animate().cancel()
        alpha = 1f
    }
}
