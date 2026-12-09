package com.example.simplelauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.max

/**
 * Одна страница рабочего стола: свободная сетка, в которой лежат иконки, папки и виджеты.
 * Положение и размер каждого объекта задаются в ячейках (HomeItem.col/row/spanX/spanY).
 */
class HomePageView(context: Context) : ViewGroup(context) {

    var cols = 4
    var rows = 5

    private val density = resources.displayMetrics.density
    val pad: Float = 12 * density
    private val inset = (2 * density).toInt()
    private val frames = ArrayList<ItemFrame>()
    private var dropRect: RectF? = null
    private var dropMode = 0
    private val lastLeft = HashMap<Long, Int>()
    private val lastTop = HashMap<Long, Int>()

    /** Если true, объекты при следующей раскладке плавно "переезжают" на новые места. */
    var animateNextLayout = false

    var selectedItem: HomeItem? = null
        set(value) {
            field = value
            invalidate()
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        clipChildren = false
        clipToPadding = false
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = 2 * density
    }

    fun cellW(): Float = (width - 2 * pad) / cols

    fun cellH(): Float = (height - 2 * pad) / rows

    fun rectFor(col: Int, row: Int, sx: Int, sy: Int): RectF {
        val cw = cellW()
        val ch = cellH()
        return RectF(pad + col * cw, pad + row * ch, pad + (col + sx) * cw, pad + (row + sy) * ch)
    }

    fun rectOf(item: HomeItem): RectF = rectFor(item.col, item.row, item.spanX, item.spanY)

    fun setFrames(list: List<ItemFrame>) {
        removeAllViews()
        frames.clear()
        frames.addAll(list)
        for (f in list) addView(f)
        requestLayout()
        invalidate()
    }

    fun frameAt(x: Float, y: Float): ItemFrame? {
        for (i in frames.indices.reversed()) {
            val f = frames[i]
            if (x >= f.left && x <= f.right && y >= f.top && y <= f.bottom) return f
        }
        return null
    }

    fun frameOf(item: HomeItem): ItemFrame? = frames.firstOrNull { it.item === item }

    fun setDrop(rect: RectF?, mode: Int) {
        dropRect = rect
        dropMode = mode
        invalidate()
    }

    /** 0 — левый верхний угол выбранного объекта, 1 — правый верхний, 2 — левый нижний, 3 — правый нижний. */
    fun cornerAt(x: Float, y: Float): Int {
        val r = selectionRect() ?: return -1
        val xs = floatArrayOf(r.left, r.right, r.left, r.right)
        val ys = floatArrayOf(r.top, r.top, r.bottom, r.bottom)
        val limit = 26 * density
        for (i in 0 until 4) {
            if (abs(x - xs[i]) <= limit && abs(y - ys[i]) <= limit) return i
        }
        return -1
    }

    private fun selectionRect(): RectF? {
        val sel = selectedItem ?: return null
        if (frames.none { it.item === sel }) return null
        val r = rectOf(sel)
        r.inset(inset.toFloat(), inset.toFloat())
        return r
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        for (f in frames) {
            val r = rectOf(f.item)
            val fw = max(0, r.width().toInt() - 2 * inset)
            val fh = max(0, r.height().toInt() - 2 * inset)
            f.measure(
                MeasureSpec.makeMeasureSpec(fw, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(fh, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val animate = animateNextLayout
        animateNextLayout = false
        for (f in frames) {
            val rect = rectOf(f.item)
            val left = rect.left.toInt() + inset
            val top = rect.top.toInt() + inset
            f.layout(left, top, left + f.measuredWidth, top + f.measuredHeight)
            val id = f.item.id
            val oldLeft = lastLeft[id]
            val oldTop = lastTop[id]
            if (animate && oldLeft != null && oldTop != null && (oldLeft != left || oldTop != top)) {
                f.translationX = (oldLeft - left).toFloat()
                f.translationY = (oldTop - top).toFloat()
                f.animate().translationX(0f).translationY(0f).setDuration(280)
                    .setInterpolator(DecelerateInterpolator(2f)).start()
            }
            lastLeft[id] = left
            lastTop[id] = top
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        drawDrop(canvas)
        super.dispatchDraw(canvas)
        drawSelection(canvas)
    }

    private fun drawDrop(canvas: Canvas) {
        val r = dropRect ?: return
        val radius = 22 * density
        val fill: Int
        val stroke: Int
        when (dropMode) {
            3 -> {
                fill = 0x3364D2FF
                stroke = 0xCC64D2FF.toInt()
            }
            1 -> {
                fill = 0x55FFFFFF
                stroke = 0xCCFFFFFF.toInt()
            }
            2 -> {
                fill = 0x33FF3B30
                stroke = 0xCCFF3B30.toInt()
            }
            else -> {
                fill = 0x33FFFFFF
                stroke = 0x99FFFFFF.toInt()
            }
        }
        fillPaint.color = fill
        linePaint.color = stroke
        canvas.drawRoundRect(r, radius, radius, fillPaint)
        canvas.drawRoundRect(r, radius, radius, linePaint)
    }

    private fun drawSelection(canvas: Canvas) {
        val r = selectionRect() ?: return
        val radius = 22 * density
        linePaint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(r, radius, radius, linePaint)
        val xs = floatArrayOf(r.left, r.right, r.left, r.right)
        val ys = floatArrayOf(r.top, r.top, r.bottom, r.bottom)
        for (i in 0 until 4) {
            handlePaint.style = Paint.Style.FILL
            handlePaint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(xs[i], ys[i], 8 * density, handlePaint)
            handlePaint.style = Paint.Style.STROKE
            handlePaint.strokeWidth = density
            handlePaint.color = 0x66000000
            canvas.drawCircle(xs[i], ys[i], 8 * density, handlePaint)
        }
    }

    @Suppress("unused")
    private fun unusedView(v: View) = v
}
