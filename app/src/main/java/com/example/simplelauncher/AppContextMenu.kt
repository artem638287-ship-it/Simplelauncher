package com.example.simplelauncher

import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MenuAction(
    val title: String,
    val iconRes: Int,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Меню приложения в стиле iPhone: иконка "приподнимается",
 * фон затемняется, рядом выезжает стеклянная карточка с действиями.
 */
class AppContextMenu(
    private val layer: FrameLayout,
    private val onVisibilityChanged: (Boolean) -> Unit
) {
    private val dim: View = layer.findViewById(R.id.menuDim)
    private val lifted: ImageView = layer.findViewById(R.id.menuIcon)
    private val card: LinearLayout = layer.findViewById(R.id.menuCard)
    private val density = layer.resources.displayMetrics.density

    val isShowing: Boolean get() = layer.visibility == View.VISIBLE

    init {
        layer.setOnClickListener { hide() }
        dim.setOnClickListener { hide() }
        lifted.elevation = 12 * density
        lifted.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.width * 0.2237f)
                outline.alpha = 0.6f
            }
        }
    }

    fun show(drawable: Drawable, anchor: View, actions: List<MenuAction>) {
        cancelAnimations()
        buildRows(actions)

        val parent = layer.parent as View
        val parentLoc = IntArray(2)
        parent.getLocationOnScreen(parentLoc)
        val anchorLoc = IntArray(2)
        anchor.getLocationOnScreen(anchorLoc)
        val ax = (anchorLoc[0] - parentLoc[0]).toFloat()
        val ay = (anchorLoc[1] - parentLoc[1]).toFloat()
        val aw = anchor.width
        val ah = anchor.height
        val pw = parent.width
        val ph = parent.height

        // Приподнятая иконка стоит ровно на месте оригинала
        lifted.setImageDrawable(drawable)
        val lp = lifted.layoutParams as FrameLayout.LayoutParams
        lp.width = aw
        lp.height = ah
        lifted.layoutParams = lp
        lifted.translationX = ax
        lifted.translationY = ay
        lifted.scaleX = 1f
        lifted.scaleY = 1f
        lifted.invalidateOutline()

        // Карточка: под иконкой, а если не помещается — над ней
        val cardW = (240 * density).toInt()
        card.measure(
            View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.AT_MOST)
        )
        val cardH = card.measuredHeight
        val gap = 14 * density + ah * 0.06f
        val margin = 16 * density
        val cx = (ax + aw / 2f - cardW / 2f).coerceIn(margin, pw - margin - cardW)
        val below = ay + ah + gap + cardH + margin < ph
        val rawY = if (below) ay + ah + gap else ay - gap - cardH
        val cy = rawY.coerceIn(margin, maxOf(margin, ph - margin - cardH))
        card.translationX = cx
        card.translationY = cy
        card.pivotX = ax + aw / 2f - cx
        card.pivotY = if (below) 0f else cardH.toFloat()

        layer.visibility = View.VISIBLE
        dim.alpha = 0f
        dim.animate().alpha(1f).setDuration(200).start()
        lifted.animate().scaleX(1.12f).scaleY(1.12f).setDuration(280)
            .setInterpolator(OvershootInterpolator(2f)).start()
        card.alpha = 0f
        card.scaleX = 0.4f
        card.scaleY = 0.4f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280)
            .setInterpolator(OvershootInterpolator(1.1f)).start()
        onVisibilityChanged(true)
    }

    fun hide() {
        if (!isShowing) return
        dim.animate().alpha(0f).setDuration(160).start()
        lifted.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        card.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(160)
            .withEndAction { layer.visibility = View.GONE }
            .start()
        onVisibilityChanged(false)
    }

    fun release() {
        cancelAnimations()
        layer.visibility = View.GONE
    }

    private fun cancelAnimations() {
        dim.animate().cancel()
        lifted.animate().cancel()
        card.animate().cancel()
    }

    private fun buildRows(actions: List<MenuAction>) {
        card.removeAllViews()
        val inflater = LayoutInflater.from(layer.context)
        actions.forEachIndexed { index, action ->
            if (index > 0) {
                val divider = View(layer.context)
                divider.setBackgroundColor(0x33FFFFFF)
                card.addView(
                    divider,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        maxOf(1, (0.5f * density).toInt())
                    )
                )
            }
            val row = inflater.inflate(R.layout.item_menu_row, card, false)
            val text = row.findViewById<TextView>(R.id.rowText)
            val icon = row.findViewById<ImageView>(R.id.rowIcon)
            val color = if (action.destructive) 0xFFFF6259.toInt() else Color.WHITE
            text.text = action.title
            text.setTextColor(color)
            icon.setImageResource(action.iconRes)
            icon.setColorFilter(color)
            row.setOnClickListener {
                hide()
                action.onClick()
            }
            card.addView(row)
        }
    }
}
