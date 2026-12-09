package com.example.simplelauncher

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/** Быстрое размытие (тройной box-blur ≈ Гаусс). Работает на любых версиях Android. */
object BlurUtil {

    fun blur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val count = w * h
        val pixels = IntArray(count)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Каналы считаем с учётом прозрачности, чтобы по краям не появлялись тёмные ореолы
        val a = IntArray(count)
        val r = IntArray(count)
        val g = IntArray(count)
        val b = IntArray(count)
        for (i in 0 until count) {
            val p = pixels[i]
            val alpha = p ushr 24
            a[i] = alpha
            r[i] = ((p shr 16) and 0xFF) * alpha / 255
            g[i] = ((p shr 8) and 0xFF) * alpha / 255
            b[i] = (p and 0xFF) * alpha / 255
        }
        for (channel in arrayOf(a, r, g, b)) {
            for (pass in 0 until 3) boxBlur(channel, w, h, radius)
        }
        for (i in 0 until count) {
            val alpha = a[i]
            if (alpha <= 0) {
                pixels[i] = 0
                continue
            }
            val rr = min(255, r[i] * 255 / alpha)
            val gg = min(255, g[i] * 255 / alpha)
            val bb = min(255, b[i] * 255 / alpha)
            pixels[i] = (alpha shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun boxBlur(ch: IntArray, w: Int, h: Int, radius: Int) {
        val size = 2 * radius + 1
        val line = IntArray(max(w, h))

        for (y in 0 until h) {
            val base = y * w
            var sum = 0
            for (i in -radius..radius) sum += ch[base + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                line[x] = sum / size
                sum += ch[base + min(w - 1, x + radius + 1)] - ch[base + max(0, x - radius)]
            }
            for (x in 0 until w) ch[base + x] = line[x]
        }

        for (x in 0 until w) {
            var sum = 0
            for (i in -radius..radius) sum += ch[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                line[y] = sum / size
                sum += ch[min(h - 1, y + radius + 1) * w + x] - ch[max(0, y - radius) * w + x]
            }
            for (y in 0 until h) ch[y * w + x] = line[y]
        }
    }
}
