package com.example.simplelauncher

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** "Дрожание" объектов в режиме редактирования, как на iPhone. */
object Jiggle {
    fun start(v: View, amplitude: Float = 2.2f) {
        if (v.getTag(R.id.jiggle_tag) != null) return
        val animator = ObjectAnimator.ofFloat(v, View.ROTATION, -amplitude, amplitude)
        animator.duration = 120L + (Math.random() * 50).toLong()
        animator.repeatMode = ValueAnimator.REVERSE
        animator.repeatCount = ValueAnimator.INFINITE
        animator.startDelay = (Math.random() * 120).toLong()
        v.setTag(R.id.jiggle_tag, animator)
        animator.start()
    }

    fun stop(v: View) {
        val animator = v.getTag(R.id.jiggle_tag) as? Animator ?: return
        animator.cancel()
        v.setTag(R.id.jiggle_tag, null)
        v.rotation = 0f
    }
}

/** Нажатие как на iPhone: объект вдавливается и пружинит обратно. */
object PressEffect {
    @SuppressLint("ClickableViewAccessibility")
    fun attach(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate()
                    .scaleX(0.88f).scaleY(0.88f)
                    .setDuration(120)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(300)
                    .setInterpolator(OvershootInterpolator(3f))
                    .start()
            }
            false
        }
    }

    fun detach(view: View) {
        view.setOnTouchListener(null)
        view.animate().cancel()
        view.scaleX = 1f
        view.scaleY = 1f
    }
}
