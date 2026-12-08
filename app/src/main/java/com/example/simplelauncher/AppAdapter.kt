package com.example.simplelauncher

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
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
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

enum class IconMode { HOME, DOCK, DRAWER }

/** "Дрожание" иконок в режиме редактирования, как на iPhone. */
object Jiggle {
    fun start(v: View) {
        if (v.getTag(R.id.jiggle_tag) != null) return
        val animator = ObjectAnimator.ofFloat(v, View.ROTATION, -2.2f, 2.2f)
        animator.duration = 120L + (Math.random() * 50).toLong()
        animator.repeatMode = ValueAnimator.REVERSE
        animator.repeatCount = ValueAnimator.INFINITE
        animator.startDelay = (Math.random() * 120).toLong()
        v.setTag(R.id.jiggle_tag, animator)
        animator.start()
    }

    fun stop(v: View) {
        val animator = v.getTag(R.id.jiggle_tag) as? Animator ?: return
        animator.cancel()
        v.setTag(R.id.jiggle_tag, null)
        v.rotation = 0f
    }
}

/** Перетаскивание иконок внутри страницы (только в режиме редактирования). */
object ReorderHelper {
    fun attach(recycler: RecyclerView, adapter: AppAdapter, enabled: () -> Boolean) {
        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = enabled()

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                adapter.moveItem(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.animate()?.scaleX(1.12f)?.scaleY(1.12f)?.setDuration(120)?.start()
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
                adapter.commitOrder()
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(recycler)
    }
}

class AppAdapter(
    private val config: LauncherConfig,
    private val mode: IconMode,
    private val onClick: (AppInfo, View) -> Unit,
    private val onLongClick: (AppInfo, View) -> Unit,
    private val onRemove: ((AppInfo) -> Unit)? = null,
    private val onReordered: ((List<AppInfo>) -> Unit)? = null
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var items: MutableList<AppInfo> = ArrayList()

    var editMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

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

    fun moveItem(from: Int, to: Int) {
        if (from < 0 || to < 0 || from >= items.size || to >= items.size) return
        val item = items.removeAt(from)
        items.add(to, item)
        notifyItemMoved(from, to)
    }

    fun commitOrder() {
        onReordered?.invoke(ArrayList(items))
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
        val badge: TextView = view.findViewById(R.id.badge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return VH(view)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: VH, position: Int) {
        val app = items[position]
        val editing = editMode && mode == IconMode.HOME

        // Размер иконки из настроек (в доке и при 5 столбцах ограничиваем)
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

        holder.badge.visibility = if (editing && onRemove != null) View.VISIBLE else View.GONE
        holder.badge.setOnClickListener {
            items.getOrNull(holder.bindingAdapterPosition)?.let { a -> onRemove?.invoke(a) }
        }

        if (editing) {
            Jiggle.start(holder.itemView)
            holder.itemView.setOnClickListener(null)
            holder.itemView.setOnLongClickListener(null)
            holder.itemView.setOnTouchListener(null)
        } else {
            Jiggle.stop(holder.itemView)
            holder.itemView.setOnClickListener {
                items.getOrNull(holder.bindingAdapterPosition)?.let { a -> onClick(a, holder.icon) }
            }
            holder.itemView.setOnLongClickListener {
                items.getOrNull(holder.bindingAdapterPosition)?.let { a -> onLongClick(a, holder.icon) }
                true
            }
            // Нажатие как на iPhone: иконка вдавливается и пружинит обратно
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
    }

    override fun onViewRecycled(holder: VH) {
        Jiggle.stop(holder.itemView)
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
