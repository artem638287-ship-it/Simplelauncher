package com.example.simplelauncher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Страница 0 — виджеты (слева от рабочего стола, как "Сегодня" на iPhone).
 * Страницы 1..N — сетки с иконками.
 */
class PagesAdapter(
    private val config: LauncherConfig,
    private val onClick: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo, View) -> Unit,
    private val onRemove: (AppInfo) -> Unit,
    private val onPageReordered: (Int, List<AppInfo>) -> Unit,
    private val bindWidgets: (LinearLayout) -> Unit,
    private val onAddWidget: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var pages: List<List<AppInfo>> = listOf(emptyList())

    var editMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    val pageSize: Int get() = config.columns * ROWS

    fun submit(apps: List<AppInfo>) {
        pages = apps.chunked(pageSize).ifEmpty { listOf(emptyList()) }
        notifyDataSetChanged()
    }

    fun refreshWidgets() = notifyItemChanged(0)

    class WidgetsVH(view: View) : RecyclerView.ViewHolder(view) {
        val container: LinearLayout = view.findViewById(R.id.widgetsContainer)
        val addButton: View = view.findViewById(R.id.addWidget)
    }

    class PageVH(val grid: RecyclerView, val adapter: AppAdapter) : RecyclerView.ViewHolder(grid)

    override fun getItemViewType(position: Int) = if (position == 0) TYPE_WIDGETS else TYPE_APPS

    override fun getItemCount() = pages.size + 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == TYPE_WIDGETS) {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.page_widgets, parent, false)
            return WidgetsVH(view)
        }
        val grid = RecyclerView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            layoutManager = GridLayoutManager(context, config.columns)
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            clipChildren = false
            setHasFixedSize(true)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val adapter = AppAdapter(
            config, IconMode.HOME, onClick, onLongClick, onRemove
        ) { list -> onPageReordered((grid.tag as? Int) ?: 0, list) }
        grid.adapter = adapter
        ReorderHelper.attach(grid, adapter) { editMode }
        return PageVH(grid, adapter)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is WidgetsVH -> {
                bindWidgets(holder.container)
                holder.addButton.setOnClickListener { onAddWidget() }
            }
            is PageVH -> {
                holder.grid.tag = position - 1
                (holder.grid.layoutManager as GridLayoutManager).spanCount = config.columns
                holder.adapter.editMode = editMode
                holder.adapter.submit(pages[position - 1])
            }
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is WidgetsVH) {
            holder.container.removeAllViews()
            holder.addButton.setOnClickListener(null)
        }
    }

    companion object {
        private const val TYPE_WIDGETS = 0
        private const val TYPE_APPS = 1
        const val ROWS = 4
    }
}
