package com.example.simplelauncher

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

enum class IconMode { HOME, DOCK, DRAWER }

class AppAdapter(
    private val config: LauncherConfig,
    private val mode: IconMode,
    private val onClick: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var items: List<AppInfo> = emptyList()

    fun submit(list: List<AppInfo>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return VH(view)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: VH, position: Int) {
        val app = items[position]

        // Размер иконки из настроек (в доке и при 5 столбцах ограничиваем, чтобы влезало)
        var sizeDp = config.iconSizeDp
        if (mode == IconMode.DOCK || (mode == IconMode.HOME && config.columns >= 5)) {
            sizeDp = minOf(sizeDp, 48)
        }
        val px = (sizeDp * holder.itemView.resources.displayMetrics.density).toInt()
        val lp = holder.icon.layoutParams
        if (lp.width != px || lp.height != px) {
            lp.width = px
            lp.height = px
            holder.icon.layoutParams = lp
        }

        holder.icon.setImageDrawable(app.icon)
        holder.label.text = app.label
        holder.label.visibility = when (mode) {
            IconMode.DOCK -> View.GONE
            IconMode.HOME -> if (config.showLabels) View.VISIBLE else View.GONE
            IconMode.DRAWER -> View.VISIBLE
        }
        holder.label.setTextColor(if (mode == IconMode.HOME) config.textColor else Color.WHITE)

        holder.itemView.setOnClickListener { onClick(app, holder.icon) }
        holder.itemView.setOnLongClickListener {
            onLongClick(app)
            true
        }

        // Эффект как на iPhone: иконка "вдавливается" и пружинит обратно
        holder.itemView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate()
                    .scaleX(0.88f).scaleY(0.88f)
                    .setDuration(120)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(300)
                    .setInterpolator(OvershootInterpolator(3f))
                    .start()
            }
            false
        }
    }

    override fun onViewRecycled(holder: VH) {
        holder.itemView.animate().cancel()
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        holder.itemView.setOnTouchListener(null)
        holder.itemView.setOnClickListener(null)
        holder.itemView.setOnLongClickListener(null)
        holder.icon.setImageDrawable(null)
    }

    override fun getItemCount() = items.size
}
