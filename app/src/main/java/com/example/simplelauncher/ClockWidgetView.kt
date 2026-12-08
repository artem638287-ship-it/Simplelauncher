package com.example.simplelauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.View
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Часы в стиле iOS 26: стеклянная карточка и крупные цифры.
 * Размер берётся из размера виджета, поэтому часы растягиваются вместе с ним.
 */
class ClockWidgetView(context: Context) : View(context) {

    private var styleIndex = 0
    private var fontIndex = 0
    private var colorIndex = 0

    private val density = resources.displayMetrics.density
    private val card = RectF()
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val ticker = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 1000)
        }
    }

    init {
        textPaint.textAlign = Paint.Align.CENTER
        cardPaint.color = 0x4D1C1C1E
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = density
        strokePaint.color = 0x66FFFFFF
        linePaint.strokeCap = Paint.Cap.ROUND
    }

    fun configure(style: Int, font: Int, color: Int) {
        styleIndex = style
        fontIndex = font
        colorIndex = color
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(ticker)
        postDelayed(ticker, 1000)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        glossPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(), 0x40FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val color = COLORS[colorIndex % COLORS.size]
        textPaint.typeface = Typeface.create(FONT_FAMILIES[fontIndex % FONT_FAMILIES.size], Typeface.NORMAL)
        textPaint.color = color
        textPaint.shader = null
        textPaint.clearShadowLayer()
        val now = Calendar.getInstance()
        when (styleIndex) {
            1 -> drawAnalog(canvas, w, h, now, color)
            2 -> drawMinimal(canvas, w, h, now, color)
            else -> drawDigital(canvas, w, h, now)
        }
    }

    private fun timeText(now: Calendar): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(now.time)
    }

    private fun dateText(now: Calendar): String =
        SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now.time)

    private fun drawCard(canvas: Canvas, w: Float, h: Float) {
        val radius = min(w, h) * 0.22f
        card.set(1f, 1f, w - 1f, h - 1f)
        canvas.drawRoundRect(card, radius, radius, cardPaint)
        canvas.drawRoundRect(card, radius, radius, glossPaint)
        canvas.drawRoundRect(card, radius, radius, strokePaint)
    }

    /** Подбирает размер текста так, чтобы он влез в ширину. */
    private fun fitSize(text: String, maxWidth: Float, maxSize: Float): Float {
        textPaint.textSize = 100f
        val width100 = textPaint.measureText(text)
        if (width100 <= 0f) return maxSize
        return min(maxWidth / width100 * 100f, maxSize)
    }

    private fun drawDigital(canvas: Canvas, w: Float, h: Float, now: Calendar) {
        drawCard(canvas, w, h)
        val time = timeText(now)
        val date = dateText(now)
        val pad = min(w, h) * 0.1f
        val availW = w - 2 * pad
        val availH = h - 2 * pad

        val showDate = availH > 56 * density
        val timeSize = fitSize(time, availW, availH * (if (showDate) 0.62f else 0.8f))
        textPaint.textSize = timeSize
        val tm = textPaint.fontMetrics
        val timeH = tm.descent - tm.ascent

        var dateSize = 0f
        var dateH = 0f
        if (showDate) {
            dateSize = fitSize(date, availW, timeSize * 0.3f)
            textPaint.textSize = dateSize
            val dm = textPaint.fontMetrics
            dateH = dm.descent - dm.ascent
        }
        val total = timeH + (if (showDate) dateH * 1.1f else 0f)
        val top = (h - total) / 2f

        textPaint.textSize = timeSize
        canvas.drawText(time, w / 2f, top - tm.ascent, textPaint)
        if (showDate) {
            textPaint.textSize = dateSize
            textPaint.alpha = 200
            val dm = textPaint.fontMetrics
            canvas.drawText(date, w / 2f, top + timeH + dateH * 0.1f - dm.ascent, textPaint)
        }
    }

    private fun drawMinimal(canvas: Canvas, w: Float, h: Float, now: Calendar, color: Int) {
        val time = timeText(now)
        val date = dateText(now)
        val pad = min(w, h) * 0.06f
        val availW = w - 2 * pad
        val availH = h - 2 * pad

        val showDate = availH > 48 * density
        val timeSize = fitSize(time, availW, availH * (if (showDate) 0.72f else 0.95f))
        textPaint.textSize = timeSize
        val tm = textPaint.fontMetrics
        val timeH = tm.descent - tm.ascent

        var dateSize = 0f
        var dateH = 0f
        if (showDate) {
            dateSize = fitSize(date, availW, timeSize * 0.22f)
            textPaint.textSize = dateSize
            val dm = textPaint.fontMetrics
            dateH = dm.descent - dm.ascent
        }
        val total = timeH + (if (showDate) dateH * 1.1f else 0f)
        var top = (h - total) / 2f

        // Дата сверху, потом крупное "стеклянное" время
        if (showDate) {
            textPaint.textSize = dateSize
            textPaint.alpha = 220
            val dm = textPaint.fontMetrics
            canvas.drawText(date, w / 2f, top - dm.ascent, textPaint)
            top += dateH * 1.1f
        }
        textPaint.textSize = timeSize
        val faded = (color and 0xFFFFFF) or (0x99 shl 24)
        textPaint.shader = LinearGradient(0f, top, 0f, top + timeH, color, faded, Shader.TileMode.CLAMP)
        textPaint.setShadowLayer(10f * density, 0f, 2f * density, 0x55000000)
        canvas.drawText(time, w / 2f, top - tm.ascent, textPaint)
    }

    private fun drawAnalog(canvas: Canvas, w: Float, h: Float, now: Calendar, color: Int) {
        drawCard(canvas, w, h)
        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) / 2f * 0.8f

        linePaint.style = Paint.Style.STROKE
        linePaint.color = (color and 0xFFFFFF) or (0x55 shl 24)
        linePaint.strokeWidth = r * 0.03f
        canvas.drawCircle(cx, cy, r, linePaint)

        linePaint.color = color
        for (i in 0 until 12) {
            val major = i % 3 == 0
            val angle = Math.toRadians(i * 30.0)
            val inner = r * (if (major) 0.8f else 0.88f)
            val outer = r * 0.95f
            linePaint.strokeWidth = r * (if (major) 0.045f else 0.025f)
            canvas.drawLine(
                cx + sin(angle).toFloat() * inner, cy - cos(angle).toFloat() * inner,
                cx + sin(angle).toFloat() * outer, cy - cos(angle).toFloat() * outer, linePaint
            )
        }

        if (r > 34 * density) {
            textPaint.textSize = r * 0.26f
            val fm = textPaint.fontMetrics
            val labelR = r * 0.62f
            val base = -(fm.ascent + fm.descent) / 2f
            canvas.drawText("12", cx, cy - labelR + base, textPaint)
            canvas.drawText("3", cx + labelR, cy + base, textPaint)
            canvas.drawText("6", cx, cy + labelR + base, textPaint)
            canvas.drawText("9", cx - labelR, cy + base, textPaint)
        }

        val sec = now.get(Calendar.SECOND)
        val minute = now.get(Calendar.MINUTE) + sec / 60f
        val hour = (now.get(Calendar.HOUR) % 12) + minute / 60f
        drawHand(canvas, cx, cy, hour * 30f, r * 0.5f, r * 0.07f, color)
        drawHand(canvas, cx, cy, minute * 6f, r * 0.75f, r * 0.045f, color)
        val accent = 0xFFFF9F0A.toInt()
        drawHand(canvas, cx, cy, sec * 6f, r * 0.85f, r * 0.02f, accent)
        linePaint.style = Paint.Style.FILL
        linePaint.color = accent
        canvas.drawCircle(cx, cy, r * 0.05f, linePaint)
    }

    private fun drawHand(
        canvas: Canvas, cx: Float, cy: Float, degrees: Float,
        length: Float, width: Float, color: Int
    ) {
        val a = Math.toRadians(degrees.toDouble())
        linePaint.style = Paint.Style.STROKE
        linePaint.color = color
        linePaint.strokeWidth = width
        canvas.drawLine(
            cx, cy, cx + sin(a).toFloat() * length, cy - cos(a).toFloat() * length, linePaint
        )
    }

    companion object {
        const val STYLE_COUNT = 3
        val COLORS = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFF1A1A1A.toInt(), 0xFF64D2FF.toInt(),
            0xFFFF9FC8.toInt(), 0xFFFFD60A.toInt()
        )
        val FONT_FAMILIES = arrayOf(
            "sans-serif-thin", "sans-serif-light", "sans-serif", "sans-serif-medium",
            "sans-serif-black", "sans-serif-condensed", "serif", "casual", "cursive", "monospace"
        )
    }
}
