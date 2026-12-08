package com.example.simplelauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Анимация запуска как на iPhone: из иконки вырастает цветной скруглённый
 * прямоугольник на весь экран. При возврате он сжимается обратно в иконку.
 */
class LaunchAnimator(
    private val root: FrameLayout,
    private val overlay: FrameLayout,
    private val icon: ImageView
) {
    private var animator: ValueAnimator? = null
    private val rect = Rect()
    private var startRadius = 0f
    private val background = GradientDrawable()

    val isShowing: Boolean get() = overlay.visibility == View.VISIBLE

    fun open(app: AppInfo, source: View, onReady: () -> Unit) {
        animator?.cancel()

        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val srcLoc = IntArray(2)
        source.getLocationOnScreen(srcLoc)
        val left = srcLoc[0] - rootLoc[0]
        val top = srcLoc[1] - rootLoc[1]
        rect.set(left, top, left + source.width, top + source.height)
        startRadius = source.width * 0.2237f

        background.setColor(app.color)
        overlay.background = background
        icon.setImageDrawable(app.icon)
        val iconLp = icon.layoutParams as FrameLayout.LayoutParams
        iconLp.width = source.width
        iconLp.height = source.height
        icon.layoutParams = iconLp
        icon.alpha = 1f
        overlay.alpha = 1f
        applyFrame(0f)
        overlay.visibility = View.VISIBLE

        var launched = false
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 380
        anim.interpolator = DecelerateInterpolator(1.8f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            applyFrame(t)
            icon.alpha = (1f - t * 2.2f).coerceAtLeast(0f)
            if (!launched && t >= 0.3f) {
                launched = true
                onReady()
            }
        }
        animator = anim
        anim.start()
    }

    fun close() {
        if (!isShowing) return
        animator?.cancel()
        var cancelled = false
        val anim = ValueAnimator.ofFloat(1f, 0f)
        anim.duration = 340
        anim.interpolator = DecelerateInterpolator(1.6f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            applyFrame(t)
            icon.alpha = ((0.6f - t) / 0.6f).coerceIn(0f, 1f)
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

    private fun applyFrame(t: Float) {
        val left = lerp(rect.left.toFloat(), 0f, t)
        val top = lerp(rect.top.toFloat(), 0f, t)
        val right = lerp(rect.right.toFloat(), root.width.toFloat(), t)
        val bottom = lerp(rect.bottom.toFloat(), root.height.toFloat(), t)
        val lp = overlay.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = left.toInt()
        lp.topMargin = top.toInt()
        lp.width = (right - left).toInt()
        lp.height = (bottom - top).toInt()
        overlay.layoutParams = lp
        background.cornerRadius = lerp(startRadius, 0f, t)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
