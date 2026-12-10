package com.example.simplelauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
    private var gradient: LinearGradient? = null
    private val gradientMatrix = Matrix()

    fun setStyle(color: Int, drawable: Drawable, filter: ColorFilter?) {
        // Лёгкий вертикальный градиент вместо плоской заливки
        val light = blend(color, Color.WHITE, 0.14f)
        val dark = blend(color, Color.BLACK, 0.2f)
        gradient = LinearGradient(0f, 0f, 0f, 1f, light, dark, Shader.TileMode.CLAMP)
        // Своя копия, чтобы не менять прозрачность у иконок на экране
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        copy.setColorFilter(filter)
        icon = copy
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
        val g = gradient
        val h = rect.height()
        if (g != null && h > 0f) {
            gradientMatrix.setScale(1f, h)
            gradientMatrix.postTranslate(0f, rect.top)
            g.setLocalMatrix(gradientMatrix)
            paint.shader = g
        }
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

    private fun blend(color: Int, target: Int, f: Float): Int {
        val r = (((color shr 16) and 0xFF) * (1f - f) + ((target shr 16) and 0xFF) * f).toInt()
        val g = (((color shr 8) and 0xFF) * (1f - f) + ((target shr 8) and 0xFF) * f).toInt()
        val b = ((color and 0xFF) * (1f - f) + (target and 0xFF) * f).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
