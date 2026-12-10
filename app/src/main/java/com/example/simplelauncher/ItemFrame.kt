package com.example.simplelauncher

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView

/** Контейнер одного объекта на рабочем столе. В режиме редактирования показывает кнопку удаления. */
class ItemFrame(context: Context, val item: HomeItem) : FrameLayout(context) {

    val badge = ImageView(context)
    var badgeAnchor: View? = null
    private val d = context.resources.displayMetrics.density

    init {
        clipChildren = false
        clipToPadding = false
        badge.visibility = GONE
        badge.elevation = 4 * d
        badge.contentDescription = null
        val size = (20 * d).toInt()
        addView(badge, LayoutParams(size, size))
    }

    /** Содержимое кладётся под кнопку удаления. */
    fun setContent(view: View, params: LayoutParams) {
        addView(view, 0, params)
    }

    fun setEditing(on: Boolean, closeBadge: Boolean) {
        badge.setImageResource(if (closeBadge) R.drawable.ic_badge_close else R.drawable.ic_badge_minus)
        badge.visibility = if (on) VISIBLE else GONE
        if (on) {
            val small = (item.type == ItemType.APP || item.type == ItemType.FOLDER) && item.scale <= 1.5f
            Jiggle.start(this, if (small) 2.2f else 0.9f)
        } else {
            Jiggle.stop(this)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        var x = 0
        var y = 0
        val anchor = badgeAnchor
        if (anchor != null) {
            var v: View = anchor
            while (v !== this) {
                x += v.left
                y += v.top
                val p = v.parent
                if (p !is View) break
                v = p
            }
        }
        badge.translationX = x - 6 * d
        badge.translationY = y - 6 * d
    }

    override fun onDetachedFromWindow() {
        Jiggle.stop(this)
        super.onDetachedFromWindow()
    }
}
