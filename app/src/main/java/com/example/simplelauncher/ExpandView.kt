package com.example.simplelauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View

/**
 * Рисует растущий скруглённый прямоугольник напрямую в onDraw.
 * Никаких пересчётов layout на каждом кадре — поэтому анимация плавная.
 */
class ExpandView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var radius = 0f
    private var icon: Drawable? = null
    private var iconAlpha = 1f
    private var iconSize = 0f

    fun setStyle(color: Int, drawable: Drawable) {
        paint.color = color
        // Своя копия, чтобы не менять прозрачность у иконок на экране
        icon = drawable.constantState?.newDrawable()?.mutate() ?: drawable
    }

    fun update(
        left: Float, top: Float, right: Float, bottom: Float,
        radius: Float, iconAlpha: Float, iconSize: Float
    ) {
        rect.set(left, top, right, bottom)
        this.radius = radius
        this.iconAlpha = iconAlpha
        this.iconSize = iconSize
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRoundRect(rect, radius, radius, paint)
        val drawable = icon ?: return
        if (iconAlpha <= 0.01f) return
        val half = iconSize / 2f
        val cx = rect.centerX()
        val cy = rect.centerY()
        drawable.setBounds(
            (cx - half).toInt(), (cy - half).toInt(),
            (cx + half).toInt(), (cy + half).toInt()
        )
        drawable.alpha = (iconAlpha * 255).toInt()
        drawable.draw(canvas)
    }
}
