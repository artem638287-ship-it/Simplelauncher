package com.example.simplelauncher

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

enum class IconMode { DOCK, DRAWER }

/** Список иконок для дока, библиотеки приложений и открытой папки. */
class AppAdapter(
    private val config: LauncherConfig,
    private val mode: IconMode,
    private val onClick: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo, View) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var items: List<AppInfo> = ArrayList()

    /** Обновляет только изменившиеся иконки. force = true — перерисовать всё. */
    fun submit(list: List<AppInfo>, force: Boolean = false) {
        val old = items
        val updated = ArrayList(list)
        items = updated
        if (force || old.isEmpty()) {
            notifyDataSetChanged()
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = updated.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int) =
                old[oldPos].component == updated[newPos].component
            override fun areContentsTheSame(oldPos: Int, newPos: Int) =
                old[oldPos] === updated[newPos]
        })
        diff.dispatchUpdatesTo(this)
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val app = items[position]

        // В доке и в списках иконки ограничены по размеру, чтобы помещались в ряд
        val sizeDp = minOf(config.iconSizeDp, if (mode == IconMode.DOCK) 60 else 72)
        val px = (sizeDp * holder.itemView.resources.displayMetrics.density).toInt()
        val lp = holder.icon.layoutParams
        if (lp.width != px || lp.height != px) {
            lp.width = px
            lp.height = px
            holder.icon.layoutParams = lp
        }

        holder.icon.setImageDrawable(app.iconFor(config.customShape))
        IconStyle.apply(holder.icon, config)
        holder.label.text = app.label
        holder.label.setTextColor(Color.WHITE)
        holder.label.textSize = 10f + config.labelSize
        holder.label.visibility = if (mode == IconMode.DOCK) View.GONE else View.VISIBLE

        holder.itemView.setOnClickListener {
            items.getOrNull(holder.bindingAdapterPosition)?.let { a -> onClick(a, holder.icon) }
        }
        holder.itemView.setOnLongClickListener {
            items.getOrNull(holder.bindingAdapterPosition)?.let { a -> onLongClick(a, holder.icon) }
            true
        }
        PressEffect.attach(holder.itemView)
    }

    override fun onViewRecycled(holder: VH) {
        PressEffect.detach(holder.itemView)
        holder.itemView.setOnClickListener(null)
        holder.itemView.setOnLongClickListener(null)
        holder.icon.setImageDrawable(null)
    }

    override fun getItemCount() = items.size
}
