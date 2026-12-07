package com.example.simplelauncher

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Страницы рабочего стола для ViewPager2: на каждой странице сетка иконок. */
class PagesAdapter(
    private val onClick: (AppInfo) -> Unit,
    private val onLongClick: (AppInfo) -> Unit
) : RecyclerView.Adapter<PagesAdapter.PageVH>() {

    private var pages: List<List<AppInfo>> = listOf(emptyList())

    fun submit(apps: List<AppInfo>) {
        pages = apps.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }
        notifyDataSetChanged()
    }

    class PageVH(val grid: RecyclerView, val adapter: AppAdapter) : RecyclerView.ViewHolder(grid)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageVH {
        val grid = RecyclerView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            layoutManager = GridLayoutManager(context, COLUMNS)
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setHasFixedSize(true)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val adapter = AppAdapter(onClick, onLongClick)
        grid.adapter = adapter
        return PageVH(grid, adapter)
    }

    override fun onBindViewHolder(holder: PageVH, position: Int) {
        holder.adapter.submit(pages[position])
    }

    override fun getItemCount() = pages.size

    companion object {
        const val COLUMNS = 4
        const val PAGE_SIZE = 16 // 4 x 4 иконок на странице
    }
}
