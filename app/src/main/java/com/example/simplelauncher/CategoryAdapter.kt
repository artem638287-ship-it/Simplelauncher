package com.example.simplelauncher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class CategoryItem(val category: AppCategory, val title: String, val apps: List<AppInfo>)

/** Карточки категорий библиотеки приложений: 4 мини-иконки + название. */
class CategoryAdapter(
    private val config: LauncherConfig,
    private val onOpen: (CategoryItem, View) -> Unit,
    private val onLaunch: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo, View) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.VH>() {

    private var items: List<CategoryItem> = emptyList()

    fun submit(list: List<CategoryItem>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: View = view.findViewById(R.id.catCard)
        val title: TextView = view.findViewById(R.id.catTitle)
        val slots: List<ImageView> = listOf(R.id.slot0, R.id.slot1, R.id.slot2, R.id.slot3)
            .map { view.findViewById<ImageView>(it) }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_category, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.card.setOnClickListener { onOpen(item, holder.card) }
        for (i in 0 until 4) {
            val slot = holder.slots[i]
            val app = item.apps.getOrNull(i)
            if (app == null) {
                slot.visibility = View.INVISIBLE
                slot.setImageDrawable(null)
                slot.setOnClickListener(null)
                slot.setOnLongClickListener(null)
            } else {
                slot.visibility = View.VISIBLE
                slot.setImageDrawable(app.iconFor(config.customShape))
                IconStyle.apply(slot, config)
                slot.setOnClickListener { onLaunch(app, slot) }
                slot.setOnLongClickListener {
                    onLongClick(app, slot)
                    true
                }
            }
        }
    }

    override fun onViewRecycled(holder: VH) {
        holder.card.setOnClickListener(null)
        for (slot in holder.slots) {
            slot.setImageDrawable(null)
            slot.setOnClickListener(null)
            slot.setOnLongClickListener(null)
        }
    }

    override fun getItemCount() = items.size
}
