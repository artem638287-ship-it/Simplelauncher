package com.example.simplelauncher

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import kotlin.math.min

/** Цвет (оригинал / чёрно-белые / монохром) и форма (скругление) иконок. */
object IconStyle {
    val TINTS = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFF64D2FF.toInt(), 0xFFFF9FC8.toInt(),
        0xFF30D158.toInt(), 0xFFFF9F0A.toInt(), 0xFFBF5AF2.toInt()
    )

    private var cachedKey = -1
    private var cachedFilter: ColorFilter? = null

    fun colorFilter(config: LauncherConfig): ColorFilter? {
        val mode = config.iconColorMode
        if (mode == 0) return null
        val tintIndex = config.iconTint % TINTS.size
        val key = mode * 100 + tintIndex
        if (key == cachedKey) return cachedFilter

        val matrix = ColorMatrix()
        matrix.setSaturation(0f)
        if (mode == 2) {
            val tint = TINTS[tintIndex]
            val r = Color.red(tint) / 255f
            val g = Color.green(tint) / 255f
            val b = Color.blue(tint) / 255f
            matrix.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        r, 0f, 0f, 0f, 0f,
                        0f, g, 0f, 0f, 0f,
                        0f, 0f, b, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val filter = ColorMatrixColorFilter(matrix)
        cachedKey = key
        cachedFilter = filter
        return filter
    }

    fun apply(view: ImageView, config: LauncherConfig) {
        view.setColorFilter(colorFilter(config))
        applyShape(view, config)
    }

    fun applyShape(view: View, config: LauncherConfig) {
        if (config.customShape) {
            val fraction = config.iconRadius / 100f
            view.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    val radius = min(v.width, v.height) * fraction
                    outline.setRoundRect(0, 0, v.width, v.height, radius)
                }
            }
            view.clipToOutline = true
        } else {
            view.outlineProvider = ViewOutlineProvider.BACKGROUND
            view.clipToOutline = false
        }
        view.invalidateOutline()
    }
}
