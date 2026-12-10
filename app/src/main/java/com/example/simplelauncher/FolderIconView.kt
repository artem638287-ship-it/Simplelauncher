package com.example.simplelauncher

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** Иконка папки: стеклянный квадрат с мини-иконками 3x3, как на iPhone. */
class FolderIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var apps: List<AppInfo> = emptyList()
    private var filter: ColorFilter? = null
    private var fraction = 0.2237f
    private var custom = false
    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderMatrix = Matrix()
    private val srcRect = RectF()
    private val rect = RectF()
    private val dst = RectF()

    init {
        bgPaint.color = 0x66FFFFFF
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = density
        strokePaint.color = 0x55FFFFFF
    }

    fun setApps(list: List<AppInfo>) {
        apps = list
        invalidate()
    }

    /** Цвет и форма иконок из настроек лаунчера. */
    fun setStyle(colorFilter: ColorFilter?, radiusFraction: Float, customShape: Boolean) {
        filter = colorFilter
        fraction = radiusFraction
        custom = customShape
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        rect.set(0f, 0f, s, s)
        val radius = if (custom) s * fraction else s * 0.2237f
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val pad = s * 0.11f
        val cell = (s - 2 * pad) / 3f
        val size = cell * 0.86f
        val shift = (cell - size) / 2f
        val count = min(9, apps.size)
        for (i in 0 until count) {
            val bitmap = apps[i].bitmapFor(custom) ?: continue
            val left = pad + (i % 3) * cell + shift
            val top = pad + (i / 3) * cell + shift
            dst.set(left, top, left + size, top + size)
            if (custom) {
                val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                srcRect.set(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
                shaderMatrix.setRectToRect(srcRect, dst, Matrix.ScaleToFit.FILL)
                shader.setLocalMatrix(shaderMatrix)
                shaderPaint.shader = shader
                shaderPaint.colorFilter = filter
                val r = size * fraction
                canvas.drawRoundRect(dst, r, r, shaderPaint)
            } else {
                bitmapPaint.colorFilter = filter
                canvas.drawBitmap(bitmap, null, dst, bitmapPaint)
            }
        }
    }
}
