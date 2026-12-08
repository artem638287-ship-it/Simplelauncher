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
    private var styleVersion = 0

    var editMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    val pageSize: Int get() = config.columns * ROWS

    /** force = true нужен после смены настроек вида (размер иконок, подписи, сетка). */
    fun submit(apps: List<AppInfo>, force: Boolean = false) {
        val newPages = apps.chunked(pageSize).ifEmpty { listOf(emptyList()) }
        if (force) styleVersion++
        val same = !force && newPages.size == pages.size &&
            newPages.indices.all { i -> samePage(newPages[i], pages[i]) }
        pages = newPages
        if (!same) notifyDataSetChanged()
    }

    /** Запоминаем новый порядок после перетаскивания, чтобы он не откатился. */
    fun syncPage(page: Int, list: List<AppInfo>) {
        if (page < 0 || page >= pages.size) return
        val copy = pages.toMutableList()
        copy[page] = ArrayList(list)
        pages = copy
    }

    private fun samePage(a: List<AppInfo>, b: List<AppInfo>): Boolean =
        a.size == b.size && a.indices.all { a[it] === b[it] }

    fun refreshWidgets() = notifyItemChanged(0)

    class WidgetsVH(view: View) : RecyclerView.ViewHolder(view) {
        val container: LinearLayout = view.findViewById(R.id.widgetsContainer)
        val addButton: View = view.findViewById(R.id.addWidget)
    }

    class PageVH(val grid: RecyclerView, val adapter: AppAdapter) : RecyclerView.ViewHolder(grid) {
        var appliedVersion = -1
    }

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
            setItemViewCacheSize(8)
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
                val force = holder.appliedVersion != styleVersion
                holder.appliedVersion = styleVersion
                holder.adapter.submit(pages[position - 1], force)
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
