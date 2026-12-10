package com.example.simplelauncher

import android.content.Context
import android.graphics.RectF
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Папка раскрывается прямо на экране из своей иконки.
 * Фон не затемняется — обои остаются видны.
 */
class FolderPopup(
    private val layer: FrameLayout,
    config: LauncherConfig,
    onLaunch: (AppInfo, View) -> Unit,
    onAppLongClick: (AppInfo, View) -> Unit,
    private val onVisibilityChanged: (Boolean) -> Unit
) {
    private val panel: LinearLayout = layer.findViewById(R.id.folderPanel)
    private val titleView: EditText = layer.findViewById(R.id.folderTitle)
    private val grid: RecyclerView = layer.findViewById(R.id.folderGrid)
    private val density = layer.resources.displayMetrics.density
    private val adapter = AppAdapter(config, IconMode.DRAWER, onLaunch, onAppLongClick)
    private var titleCallback: ((String) -> Unit)? = null
    private var suppress = false
    private val source = RectF()
    private var startScale = 0.2f

    val isShowing: Boolean get() = layer.visibility == View.VISIBLE

    init {
        grid.layoutManager = GridLayoutManager(layer.context, 3)
        grid.adapter = adapter
        grid.setHasFixedSize(true)
        grid.setItemViewCacheSize(12)
        layer.setOnClickListener { hide() }
        // Заранее создаём иконки, чтобы первое открытие папки не подтормаживало
        grid.post { warmUp() }
        panel.setOnClickListener { }
        titleView.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!suppress) titleCallback?.invoke(s?.toString() ?: "")
            }
        })
    }

    fun show(
        title: String,
        apps: List<AppInfo>,
        sourceRect: RectF,
        editable: Boolean,
        onTitle: ((String) -> Unit)?
    ) {
        panel.animate().cancel()
        // Размытие фона запускается сразу, в тот же момент, когда нажали на папку
        onVisibilityChanged(true)
        source.set(sourceRect)
        titleCallback = onTitle
        suppress = true
        titleView.setText(title)
        suppress = false
        titleView.isEnabled = editable
        adapter.submit(apps, true)

        val parent = layer.parent as View
        val pw = parent.width
        val ph = parent.height
        val panelW = minOf(pw - (40 * density).toInt(), (380 * density).toInt())
        val rows = (apps.size + 2) / 3
        val wanted = (64 * density).toInt() + rows * (100 * density).toInt() + (16 * density).toInt()
        val panelH = minOf(wanted, (ph * 0.7f).toInt())
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        lp.width = panelW
        lp.height = panelH
        panel.layoutParams = lp

        startScale = (sourceRect.width() / panelW).coerceIn(0.1f, 0.9f)
        panel.pivotX = panelW / 2f
        panel.pivotY = panelH / 2f
        panel.translationX = sourceRect.centerX() - pw / 2f
        panel.translationY = sourceRect.centerY() - ph / 2f
        panel.scaleX = startScale
        panel.scaleY = startScale
        panel.alpha = 0f
        panel.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        layer.visibility = View.VISIBLE
        panel.animate()
            .translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(340)
            .setInterpolator(PathInterpolator(0.32f, 0.72f, 0f, 1f))
            .withEndAction { panel.setLayerType(View.LAYER_TYPE_NONE, null) }
            .start()
    }

    private fun warmUp() {
        val pool = grid.recycledViewPool
        pool.setMaxRecycledViews(0, 24)
        for (i in 0 until 12) pool.putRecycledView(adapter.createViewHolder(grid, 0))
    }

    fun update(apps: List<AppInfo>) {
        adapter.submit(apps, true)
    }

    fun hide() {
        if (!isShowing) return
        val imm = layer.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(titleView.windowToken, 0)
        val parent = layer.parent as View
        panel.animate().cancel()
        panel.animate()
            .translationX(source.centerX() - parent.width / 2f)
            .translationY(source.centerY() - parent.height / 2f)
            .scaleX(startScale).scaleY(startScale).alpha(0f)
            .setDuration(260)
            .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f))
            .withEndAction { layer.visibility = View.GONE }
            .start()
        onVisibilityChanged(false)
    }

    fun release() {
        panel.animate().cancel()
        layer.visibility = View.GONE
    }
}
