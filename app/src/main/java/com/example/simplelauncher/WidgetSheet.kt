package com.example.simplelauncher

import android.appwidget.AppWidgetProviderInfo
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

sealed class WidgetEntry {
    class Header(val title: String) : WidgetEntry()
    class Clock(val style: Int) : WidgetEntry()
    class Provider(val info: AppWidgetProviderInfo, val label: String, val app: String) : WidgetEntry()
}

/** Галерея виджетов снизу: карточки по 3 в ряд, как на iPhone. */
class WidgetSheet(
    private val layer: FrameLayout,
    private val onVisibilityChanged: (Boolean) -> Unit
) {
    private val dim: View = layer.findViewById(R.id.sheetDim)
    private val panel: View = layer.findViewById(R.id.sheetPanel)
    private val title: TextView = layer.findViewById(R.id.sheetTitle)
    private val grid: RecyclerView = layer.findViewById(R.id.sheetGrid)
    private val density = layer.resources.displayMetrics.density
    private val adapter = SheetAdapter()
    private var onPick: ((WidgetEntry) -> Unit)? = null

    val isShowing: Boolean get() = layer.visibility == View.VISIBLE

    init {
        val manager = GridLayoutManager(layer.context, 3)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (adapter.entryAt(position) is WidgetEntry.Header) 3 else 1
        }
        grid.layoutManager = manager
        grid.adapter = adapter
        dim.setOnClickListener { hide() }
    }

    fun show(titleText: String, entries: List<WidgetEntry>, pick: (WidgetEntry) -> Unit) {
        panel.animate().cancel()
        dim.animate().cancel()
        title.text = titleText
        onPick = pick
        adapter.submit(entries)
        grid.scrollToPosition(0)

        val lp = grid.layoutParams
        lp.height = ((layer.parent as View).height * 0.6f).toInt()
        grid.layoutParams = lp

        layer.visibility = View.VISIBLE
        dim.alpha = 0f
        dim.animate().alpha(1f).setDuration(220).start()
        panel.alpha = 0f
        panel.translationY = 400 * density
        panel.animate().alpha(1f).translationY(0f).setDuration(340)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        onVisibilityChanged(true)
    }

    fun hide() {
        if (!isShowing) return
        dim.animate().alpha(0f).setDuration(180).start()
        panel.animate().alpha(0f).translationY(400 * density).setDuration(240)
            .withEndAction { layer.visibility = View.GONE }
            .start()
        onVisibilityChanged(false)
    }

    fun release() {
        panel.animate().cancel()
        dim.animate().cancel()
        layer.visibility = View.GONE
    }

    private inner class SheetAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var entries: List<WidgetEntry> = emptyList()

        fun submit(list: List<WidgetEntry>) {
            entries = list
            notifyDataSetChanged()
        }

        fun entryAt(position: Int): WidgetEntry? = entries.getOrNull(position)

        override fun getItemViewType(position: Int) =
            if (entries[position] is WidgetEntry.Header) TYPE_HEADER else TYPE_CARD

        override fun getItemCount() = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_HEADER) {
                HeaderVH(inflater.inflate(R.layout.item_widget_header, parent, false))
            } else {
                CardVH(inflater.inflate(R.layout.item_widget_card, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val entry = entries[position]
            if (holder is HeaderVH && entry is WidgetEntry.Header) {
                holder.text.text = entry.title
            } else if (holder is CardVH) {
                bindCard(holder, entry)
            }
        }

        private fun bindCard(holder: CardVH, entry: WidgetEntry) {
            holder.itemView.setOnClickListener {
                hide()
                onPick?.invoke(entry)
            }
            when (entry) {
                is WidgetEntry.Clock -> {
                    holder.image.setImageDrawable(null)
                    var clock = holder.clock
                    if (clock == null) {
                        clock = ClockWidgetView(holder.itemView.context)
                        val m = (6 * density).toInt()
                        val params = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        params.setMargins(m, m, m, m)
                        holder.frame.addView(clock, params)
                        holder.clock = clock
                    }
                    clock.visibility = View.VISIBLE
                    clock.configure(entry.style, 0, 0)
                    holder.title.text = holder.itemView.context.resources
                        .getStringArray(R.array.clock_styles)[entry.style % ClockWidgetView.STYLE_COUNT]
                    holder.sub.text = holder.itemView.context.getString(R.string.app_name)
                }
                is WidgetEntry.Provider -> {
                    holder.clock?.visibility = View.GONE
                    holder.image.setImageDrawable(loadPreview(holder.itemView, entry.info))
                    holder.title.text = entry.label
                    holder.sub.text = entry.app
                }
                else -> {}
            }
        }

        private fun loadPreview(view: View, info: AppWidgetProviderInfo) =
            try {
                info.loadPreviewImage(view.context, 0)
                    ?: view.context.packageManager.getApplicationIcon(info.provider.packageName)
            } catch (e: Exception) {
                view.context.getDrawable(R.drawable.ic_widgets)
            }
    }

    private class HeaderVH(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view.findViewById(R.id.headerText)
    }

    private class CardVH(view: View) : RecyclerView.ViewHolder(view) {
        val frame: FrameLayout = view.findViewById(R.id.previewFrame)
        val image: ImageView = view.findViewById(R.id.previewImage)
        val title: TextView = view.findViewById(R.id.cardTitle)
        val sub: TextView = view.findViewById(R.id.cardSub)
        var clock: ClockWidgetView? = null
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CARD = 1
    }
}
