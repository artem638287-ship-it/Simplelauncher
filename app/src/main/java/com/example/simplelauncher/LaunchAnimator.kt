package com.example.simplelauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.RectF
import android.view.View
import android.view.animation.PathInterpolator

/**
 * Анимация запуска как на iPhone: из иконки вырастает цветной скруглённый
 * прямоугольник на весь экран. При возврате он сжимается обратно в иконку.
 */
class LaunchAnimator(
    private val root: View,
    private val overlay: ExpandView
) {
    private var animator: ValueAnimator? = null
    private val from = RectF()
    private var startRadius = 0f
    private var iconSize = 0f

    val isShowing: Boolean get() = overlay.visibility == View.VISIBLE

    fun open(app: AppInfo, source: View, onReady: () -> Unit) {
        animator?.cancel()

        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val srcLoc = IntArray(2)
        source.getLocationOnScreen(srcLoc)
        val left = (srcLoc[0] - rootLoc[0]).toFloat()
        val top = (srcLoc[1] - rootLoc[1]).toFloat()
        from.set(left, top, left + source.width, top + source.height)
        startRadius = source.width * 0.2237f
        iconSize = source.width.toFloat()

        overlay.setStyle(app.color, app.icon)
        overlay.alpha = 1f
        render(0f, 1f)
        overlay.visibility = View.VISIBLE

        var cancelled = false
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 420
        // Быстрый старт и мягкая остановка, как у системных анимаций
        anim.interpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            render(t, (1f - t * 2.2f).coerceAtLeast(0f))
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                // Сначала до конца проигрывается анимация, и только потом стартует приложение
                if (!cancelled) onReady()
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
        anim.duration = 380
        anim.interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            render(t, ((0.6f - t) / 0.6f).coerceIn(0f, 1f))
            overlay.alpha = (t / 0.35f).coerceIn(0f, 1f)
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
        hideNow()
    }

    private fun hideNow() {
        overlay.visibility = View.GONE
        overlay.alpha = 1f
    }

    private fun render(t: Float, iconAlpha: Float) {
        overlay.update(
            lerp(from.left, 0f, t),
            lerp(from.top, 0f, t),
            lerp(from.right, root.width.toFloat(), t),
            lerp(from.bottom, root.height.toFloat(), t),
            lerp(startRadius, 0f, t),
            iconAlpha,
            iconSize
        )
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
