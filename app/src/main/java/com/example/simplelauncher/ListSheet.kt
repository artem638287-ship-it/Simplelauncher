package com.example.simplelauncher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Стеклянная шторка снизу со списком (используется для выбора виджета). */
class ListSheet(
    private val layer: FrameLayout,
    private val onVisibilityChanged: (Boolean) -> Unit
) {
    private val dim: View = layer.findViewById(R.id.sheetDim)
    private val panel: View = layer.findViewById(R.id.sheetPanel)
    private val title: TextView = layer.findViewById(R.id.sheetTitle)
    private val scroll: ScrollView = layer.findViewById(R.id.sheetScroll)
    private val list: LinearLayout = layer.findViewById(R.id.sheetList)
    private val density = layer.resources.displayMetrics.density

    val isShowing: Boolean get() = layer.visibility == View.VISIBLE

    init {
        dim.setOnClickListener { hide() }
    }

    fun show(titleText: String, rows: List<Pair<String, String>>, onPick: (Int) -> Unit) {
        cancelAnimations()
        title.text = titleText
        list.removeAllViews()
        val inflater = LayoutInflater.from(layer.context)
        rows.forEachIndexed { index, row ->
            val v = inflater.inflate(R.layout.item_sheet_row, list, false)
            v.findViewById<TextView>(R.id.rowTitle).text = row.first
            val sub = v.findViewById<TextView>(R.id.rowSub)
            sub.text = row.second
            sub.visibility = if (row.second.isEmpty()) View.GONE else View.VISIBLE
            v.setOnClickListener {
                hide()
                onPick(index)
            }
            list.addView(v)
        }

        val maxHeight = ((layer.parent as View).height * 0.55f).toInt()
        val lp = scroll.layoutParams
        lp.height = if (rows.size * 58 * density > maxHeight) maxHeight
        else ViewGroup.LayoutParams.WRAP_CONTENT
        scroll.layoutParams = lp
        scroll.scrollTo(0, 0)

        layer.visibility = View.VISIBLE
        dim.alpha = 0f
        dim.animate().alpha(1f).setDuration(220).start()
        panel.alpha = 0f
        panel.translationY = 320 * density
        panel.animate().alpha(1f).translationY(0f).setDuration(320)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        onVisibilityChanged(true)
    }

    fun hide() {
        if (!isShowing) return
        dim.animate().alpha(0f).setDuration(180).start()
        panel.animate().alpha(0f).translationY(320 * density).setDuration(220)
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
        panel.animate().cancel()
    }
}
