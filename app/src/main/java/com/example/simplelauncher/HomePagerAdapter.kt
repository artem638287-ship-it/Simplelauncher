package com.example.simplelauncher

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

interface PageBinder {
    fun pageCount(): Int
    fun bindPage(page: Int, view: HomePageView)
}

/** Страницы рабочего стола для ViewPager2. */
class HomePagerAdapter(private val binder: PageBinder) :
    RecyclerView.Adapter<HomePagerAdapter.VH>() {

    class VH(val page: HomePageView) : RecyclerView.ViewHolder(page)

    private val views = HashMap<Int, HomePageView>()

    fun pageView(position: Int): HomePageView? = views[position]

    fun allPageViews(): Collection<HomePageView> = views.values

    override fun getItemCount() = binder.pageCount()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = HomePageView(parent.context)
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        views[position] = holder.page
        binder.bindPage(position, holder.page)
    }

    override fun onViewRecycled(holder: VH) {
        views.entries.removeAll { it.value === holder.page }
        holder.page.setFrames(emptyList())
    }
}
