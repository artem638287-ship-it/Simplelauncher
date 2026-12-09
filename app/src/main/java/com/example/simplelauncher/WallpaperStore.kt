package com.example.simplelauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Копия обоев, выбранных через лаунчер. Нужна, чтобы размывать обои за папками:
 * Android не даёт приложению читать системные обои напрямую.
 * Копия считается актуальной, только пока обои в системе не менялись.
 */
object WallpaperStore {
    private const val FILE_NAME = "wallpaper.jpg"

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun currentId(context: Context): Int = try {
        WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    } catch (e: Exception) {
        -1
    }

    /** Сохраняет картинку, обрезанную под пропорции экрана. */
    fun save(context: Context, uri: Uri): Boolean {
        return try {
            val dm = context.resources.displayMetrics
            val targetW = max(1, dm.widthPixels / 2)
            val targetH = max(1, dm.heightPixels / 2)

            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) {
                sample *= 2
            }
            val options = BitmapFactory.Options()
            options.inSampleSize = sample
            val source = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return false

            val cropped = centerCrop(source, targetW, targetH)
            FileOutputStream(file(context)).use { cropped.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Возвращает пару (обои, размытые обои) или null. */
    fun loadLayers(context: Context, radius: Int): Pair<Bitmap, Bitmap>? {
        return try {
            val full = BitmapFactory.decodeFile(file(context).path) ?: return null
            val small = Bitmap.createScaledBitmap(
                full, max(1, full.width / 6), max(1, full.height / 6), true
            )
            Pair(full, BlurUtil.blur(small, radius))
        } catch (e: Exception) {
            null
        }
    }

    private fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val scale = max(w.toFloat() / src.width, h.toFloat() / src.height)
        val dx = (w - src.width * scale) / 2f
        val dy = (h - src.height * scale) / 2f
        val matrix = Matrix()
        matrix.setScale(scale, scale)
        matrix.postTranslate(dx, dy)
        Canvas(result).drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return result
    }
}
