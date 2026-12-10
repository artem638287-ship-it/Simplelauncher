package com.example.simplelauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.ColorFilter
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.PathInterpolator

/**
 * Анимация запуска как на iPhone: из иконки вырастает скруглённое "окно" на весь экран,
 * а рабочий стол позади чуть уходит вглубь. При возврате окно сжимается обратно в иконку.
 */
class LaunchAnimator(
    private val root: View,
    private val overlay: ExpandView,
    private val onProgress: (Float) -> Unit
) {
    private var animator: ValueAnimator? = null
    private val from = RectF()
    private var startRadius = 0f
    private var iconSize = 0f

    val isShowing: Boolean get() = overlay.visibility == View.VISIBLE

    fun open(
        app: AppInfo, drawable: Drawable, filter: ColorFilter?, radiusFraction: Float,
        source: View, onReady: () -> Unit
    ) {
        animator?.cancel()

        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val srcLoc = IntArray(2)
        source.getLocationOnScreen(srcLoc)
        val left = (srcLoc[0] - rootLoc[0]).toFloat()
        val top = (srcLoc[1] - rootLoc[1]).toFloat()
        from.set(left, top, left + source.width, top + source.height)
        startRadius = source.width * radiusFraction
        iconSize = source.width.toFloat()

        overlay.setStyle(app.color, drawable, filter)
        overlay.alpha = 1f
        render(0f)
        overlay.visibility = View.VISIBLE

        var launched = false
        var cancelled = false
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 480
        // Кривая iOS: плавный старт и очень мягкая остановка
        anim.interpolator = PathInterpolator(0.32f, 0.72f, 0f, 1f)
        anim.addUpdateListener {
            render(it.animatedValue as Float)
            // Приложение стартует, когда окно почти развернулось и движения уже почти нет
            if (!launched && it.animatedFraction >= 0.78f) {
                launched = true
                onReady()
            }
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled && !launched) {
                    launched = true
                    onReady()
                }
            }
        })
        animator = anim
        anim.start()
    }

    fun close() {
        if (!isShowing) return
        animator?.cancel()
        var cancelled = false
        val anim = ValueAnimator.ofFloat(1f, 0f)
        anim.duration = 400
        anim.interpolator = PathInterpolator(0.32f, 0.72f, 0f, 1f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            render(t)
            overlay.alpha = (t / 0.3f).coerceIn(0f, 1f)
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled) hideNow()
            }
        })
        animator = anim
        anim.start()
    }

    fun cancel() {
        animator?.cancel()
        animator = null
        overlay.visibility = View.GONE
        overlay.alpha = 1f
    }

    private fun hideNow() {
        overlay.visibility = View.GONE
        overlay.alpha = 1f
        onProgress(0f)
    }

    private fun render(t: Float) {
        val tt = t.coerceIn(0f, 1f)
        overlay.update(
            lerp(from.left, 0f, tt),
            lerp(from.top, 0f, tt),
            lerp(from.right, root.width.toFloat(), tt),
            lerp(from.bottom, root.height.toFloat(), tt),
            lerp(startRadius, 0f, tt),
            1f - smoothStep(0.08f, 0.55f, tt),
            iconSize * (1f + 1.6f * tt)
        )
        onProgress(tt)
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
