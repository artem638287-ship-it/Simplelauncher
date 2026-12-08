package com.example.simplelauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

/** Делает все иконки одинаковыми: скруглённый квадрат, как на iPhone. */
object IconFactory {
    private const val SIZE = 144

    fun build(source: Drawable): Bitmap {
        val content = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(content)

        if (Build.VERSION.SDK_INT >= 26 && source is AdaptiveIconDrawable) {
            drawAdaptive(canvas, source)
        } else {
            // Старая иконка без слоёв: кладём на белую подложку
            canvas.drawColor(Color.WHITE)
            val pad = (SIZE * 0.12f).toInt()
            source.setBounds(pad, pad, SIZE - pad, SIZE - pad)
            source.draw(canvas)
        }

        val result = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val radius = SIZE * 0.2237f
        Canvas(result).drawRoundRect(
            RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat()), radius, radius, paint
        )
        content.recycle()
        return result
    }

    private fun drawAdaptive(canvas: Canvas, icon: AdaptiveIconDrawable) {
        // Слои адаптивной иконки занимают 108dp, видимая часть — центральные 72dp
        val inset = (SIZE * 0.25f).toInt()
        val background = icon.background
        val foreground = icon.foreground
        if (background != null) {
            background.setBounds(-inset, -inset, SIZE + inset, SIZE + inset)
            background.draw(canvas)
        } else {
            canvas.drawColor(0xFFE8E8E8.toInt())
        }
        if (foreground != null) {
            foreground.setBounds(-inset, -inset, SIZE + inset, SIZE + inset)
            foreground.draw(canvas)
        }
    }

    /** Средний цвет иконки: в него "вырастает" приложение при запуске. */
    fun averageColor(bitmap: Bitmap): Int {
        val one = Bitmap.createScaledBitmap(bitmap, 1, 1, true)
        val pixel = one.getPixel(0, 0)
        if (one !== bitmap) one.recycle()
        return pixel or (0xFF shl 24)
    }

    /** Аппаратный битмап хранится в памяти видеокарты и рисуется быстрее. */
    fun toHardware(bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT < 26) return bitmap
        return try {
            val hardware = bitmap.copy(Bitmap.Config.HARDWARE, false)
            if (hardware != null) {
                bitmap.recycle()
                hardware
            } else {
                bitmap
            }
        } catch (e: Exception) {
            bitmap
        }
    }
}
