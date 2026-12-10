package com.example.simplelauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

/** Подготовка иконок: как отдаёт система, либо без маски (для своей формы). */
object IconFactory {
    private const val SIZE = 144

    fun render(source: Drawable): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        source.setBounds(0, 0, SIZE, SIZE)
        source.draw(canvas)
        return bitmap
    }

    /** Адаптивная иконка во весь квадрат (слои фона и переднего плана). Для старых иконок — null. */
    fun renderFullBleed(source: Drawable): Bitmap? {
        if (Build.VERSION.SDK_INT < 26 || source !is AdaptiveIconDrawable) return null
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Слои занимают 108dp, видимая часть — центральные 72dp
        val inset = (SIZE * 0.25f).toInt()
        val background = source.background
        if (background != null) {
            background.setBounds(-inset, -inset, SIZE + inset, SIZE + inset)
            background.draw(canvas)
        }
        val foreground = source.foreground
        if (foreground != null) {
            foreground.setBounds(-inset, -inset, SIZE + inset, SIZE + inset)
            foreground.draw(canvas)
        }
        return bitmap
    }

    /** Средний цвет непрозрачных пикселей: в него "вырастает" приложение при запуске. */
    fun averageColor(bitmap: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        var r = 0L
        var g = 0L
        var b = 0L
        var count = 0
        for (x in 0 until 8) {
            for (y in 0 until 8) {
                val pixel = small.getPixel(x, y)
                if ((pixel ushr 24) >= 128) {
                    r += (pixel shr 16) and 0xFF
                    g += (pixel shr 8) and 0xFF
                    b += pixel and 0xFF
                    count++
                }
            }
        }
        if (small !== bitmap) small.recycle()
        if (count == 0) return 0xFF3A3A3C.toInt()
        val rr = (r / count).toInt()
        val gg = (g / count).toInt()
        val bb = (b / count).toInt()
        return (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
    }
}
