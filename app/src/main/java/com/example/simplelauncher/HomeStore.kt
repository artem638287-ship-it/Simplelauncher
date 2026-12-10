package com.example.simplelauncher

import android.content.SharedPreferences
import android.graphics.PointF
import org.json.JSONArray
import kotlin.math.max
import kotlin.math.min

/**
 * Хранит расположение объектов на рабочем столе. Сетки нет: у каждого объекта
 * свои координаты и размер в dp, а соседние объекты могут стоять вплотную.
 */
class HomeStore(private val prefs: SharedPreferences) {

    val items = ArrayList<HomeItem>()
    private var nextId = 1L

    fun hasData(): Boolean = prefs.contains(KEY)

    fun newId(): Long = nextId++

    fun load() {
        items.clear()
        val text = prefs.getString(KEY, null) ?: return
        try {
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val item = HomeItem.fromJson(arr.getJSONObject(i))
                items.add(item)
                if (item.id >= nextId) nextId = item.id + 1
            }
        } catch (e: Exception) {
            items.clear()
        }
    }

    fun save() {
        val arr = JSONArray()
        for (item in items) arr.put(item.toJson())
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun pageCount(): Int = (items.maxOfOrNull { it.page } ?: 0) + 1

    fun itemsOn(page: Int): List<HomeItem> = items.filter { it.page == page }

    /** Первый объект, пересекающийся с прямоугольником. Касание краями пересечением не считается. */
    fun overlapping(page: Int, x: Float, y: Float, w: Float, h: Float, ignore: HomeItem?): HomeItem? {
        for (o in items) {
            if (o === ignore || o.page != page) continue
            if (x < o.x + o.w - EPS && x + w > o.x + EPS &&
                y < o.y + o.h - EPS && y + h > o.y + EPS
            ) return o
        }
        return null
    }

    fun isFree(page: Int, x: Float, y: Float, w: Float, h: Float, ignore: HomeItem?): Boolean =
        overlapping(page, x, y, w, h, ignore) == null

    fun itemAtPoint(page: Int, px: Float, py: Float, ignore: HomeItem?): HomeItem? =
        items.lastOrNull {
            it !== ignore && it.page == page &&
                px >= it.x && px <= it.x + it.w && py >= it.y && py <= it.y + it.h
        }

    /** Ближайшее к (x, y) свободное место. Объекты «прилипают» вплотную к соседям. */
    fun findFreeNear(
        page: Int, x: Float, y: Float, w: Float, h: Float,
        ignore: HomeItem?, pageW: Float, pageH: Float
    ): PointF? {
        if (w > pageW + EPS || h > pageH + EPS) return null
        val maxX = max(0f, pageW - w)
        val maxY = max(0f, pageH - h)
        val cx = x.coerceIn(0f, maxX)
        val cy = y.coerceIn(0f, maxY)
        if (overlapping(page, cx, cy, w, h, ignore) == null) return PointF(cx, cy)

        var best: PointF? = null
        var bestD = Float.MAX_VALUE

        fun consider(px: Float, py: Float) {
            val qx = px.coerceIn(0f, maxX)
            val qy = py.coerceIn(0f, maxY)
            val d = (qx - cx) * (qx - cx) + (qy - cy) * (qy - cy)
            if (d < bestD && overlapping(page, qx, qy, w, h, ignore) == null) {
                bestD = d
                best = PointF(qx, qy)
            }
        }

        // Сначала места вплотную к соседям
        for (o in items) {
            if (o === ignore || o.page != page) continue
            consider(o.x + o.w, o.y)
            consider(o.x - w, o.y)
            consider(o.x, o.y + o.h)
            consider(o.x, o.y - h)
            consider(o.x + o.w, cy)
            consider(o.x - w, cy)
            consider(cx, o.y + o.h)
            consider(cx, o.y - h)
            consider(o.x + o.w, o.y + o.h - h)
            consider(o.x + o.w - w, o.y + o.h)
        }
        // Потом редкая сетка по всей странице
        var yy = 0f
        while (yy <= maxY + EPS) {
            var xx = 0f
            while (xx <= maxX + EPS) {
                consider(xx, yy)
                xx += STEP
            }
            yy += STEP
        }
        return best
    }

    /** Первое свободное место в порядке чтения, начиная со страницы startPage. */
    fun findFree(w: Float, h: Float, startPage: Int, pageW: Float, pageH: Float): Triple<Int, Float, Float> {
        val ww = min(w, pageW)
        val hh = min(h, pageH)
        val last = pageCount()
        for (p in startPage..last) {
            val maxX = max(0f, pageW - ww)
            val maxY = max(0f, pageH - hh)
            var yy = min(PAD, maxY)
            while (yy <= maxY + EPS) {
                var xx = min(PAD, maxX)
                while (xx <= maxX + EPS) {
                    if (overlapping(p, xx, yy, ww, hh, null) == null) return Triple(p, xx, yy)
                    xx += 4f
                }
                yy += 4f
            }
        }
        return Triple(last, PAD, PAD)
    }

    /** Убирает пустые страницы и перенумеровывает остальные. */
    fun compact() {
        val used = items.map { it.page }.toSortedSet()
        val map = HashMap<Int, Int>()
        var n = 0
        for (p in used) {
            map[p] = n
            n++
        }
        for (item in items) item.page = map[item.page] ?: 0
    }

    /** «Упорядочить»: плотно расставляет все объекты рядами по центру, без пустот. */
    fun arrange(pageW: Float, pageH: Float) {
        val gap = 8f
        val pad = 10f
        val sorted = items.sortedWith(compareBy({ it.page }, { it.y }, { it.x }))
        val rows = ArrayList<ArrayList<HomeItem>>()
        var current = ArrayList<HomeItem>()
        var currentWidth = 0f
        for (item in sorted) {
            val w = min(item.w, pageW - 2 * pad)
            val needed = if (current.isEmpty()) w else currentWidth + gap + w
            if (needed > pageW - 2 * pad && current.isNotEmpty()) {
                rows.add(current)
                current = ArrayList()
                currentWidth = 0f
            }
            currentWidth = if (current.isEmpty()) w else currentWidth + gap + w
            current.add(item)
        }
        if (current.isNotEmpty()) rows.add(current)

        var page = 0
        var y = pad
        for (row in rows) {
            var rowH = 0f
            var rowW = 0f
            for (item in row) {
                rowH = max(rowH, item.h)
                rowW += min(item.w, pageW - 2 * pad)
            }
            rowW += gap * (row.size - 1)
            if (y + rowH > pageH - pad && y > pad) {
                page++
                y = pad
            }
            var x = (pageW - rowW) / 2f
            for (item in row) {
                val w = min(item.w, pageW - 2 * pad)
                item.page = page
                item.x = x
                item.y = y
                if (item.w > w) item.w = w
                x += w + gap
            }
            y += rowH + gap
        }
    }

    /** После смены размеров убирает наложения: объекты сдвигаются на ближайшее свободное место. */
    fun fixOverlaps(pageW: Float, pageH: Float) {
        val sorted = items.sortedWith(compareBy({ it.page }, { it.y }, { it.x }))
        items.clear()
        for (item in sorted) {
            item.w = min(item.w, pageW)
            item.h = min(item.h, pageH)
            item.x = item.x.coerceIn(0f, max(0f, pageW - item.w))
            item.y = item.y.coerceIn(0f, max(0f, pageH - item.h))
            if (overlapping(item.page, item.x, item.y, item.w, item.h, null) != null) {
                val spot = findFreeNear(item.page, item.x, item.y, item.w, item.h, null, pageW, pageH)
                if (spot != null) {
                    item.x = spot.x
                    item.y = spot.y
                } else {
                    val free = findFree(item.w, item.h, item.page, pageW, pageH)
                    item.page = free.first
                    item.x = free.second
                    item.y = free.third
                }
            }
            items.add(item)
        }
    }

    /** Удаляет значки удалённых приложений. Возвращает true, если что-то изменилось. */
    fun prune(valid: Set<String>): Boolean {
        var changed = false
        val replacements = ArrayList<HomeItem>()
        val iterator = items.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            when (item.type) {
                ItemType.APP -> {
                    if (item.component !in valid) {
                        iterator.remove()
                        changed = true
                    }
                }
                ItemType.FOLDER -> {
                    if (item.apps.removeAll { it !in valid }) changed = true
                    if (item.apps.size <= 1) {
                        if (item.apps.size == 1) {
                            val single = HomeItem(newId(), ItemType.APP, item.page, item.x, item.y, item.w, item.h)
                            single.component = item.apps[0]
                            replacements.add(single)
                        }
                        iterator.remove()
                        changed = true
                    }
                }
                else -> {}
            }
        }
        items.addAll(replacements)
        return changed
    }

    /**
     * Освобождает прямоугольник для объекта moving: мешающие объекты переезжают
     * на ближайшие свободные места (на этой или другой странице).
     * Возвращает false, если освободить не удалось (тогда ничего не меняется).
     */
    fun makeRoom(
        moving: HomeItem, page: Int, x: Float, y: Float, w: Float, h: Float,
        pageW: Float, pageH: Float
    ): Boolean {
        if (x < -EPS || y < -EPS || x + w > pageW + EPS || y + h > pageH + EPS) return false
        val blockers = items
            .filter {
                it !== moving && it.page == page &&
                    x < it.x + it.w - EPS && x + w > it.x + EPS &&
                    y < it.y + it.h - EPS && y + h > it.y + EPS
            }
            .sortedByDescending { it.w * it.h }
        if (blockers.isEmpty()) return true

        // Временно ставим объект на целевое место, чтобы соседи его не занимали
        val oldPage = moving.page
        val oldX = moving.x
        val oldY = moving.y
        val oldW = moving.w
        val oldH = moving.h
        moving.page = page
        moving.x = x
        moving.y = y
        moving.w = w
        moving.h = h

        val savedPage = blockers.map { it.page }
        val savedX = blockers.map { it.x }
        val savedY = blockers.map { it.y }
        for (b in blockers) b.page = -1

        var ok = true
        for (i in blockers.indices) {
            val b = blockers[i]
            val here = findFreeNear(page, savedX[i], savedY[i], b.w, b.h, null, pageW, pageH)
            if (here != null) {
                b.page = page
                b.x = here.x
                b.y = here.y
                continue
            }
            var placed = false
            for (p in 0..pageCount()) {
                if (p == page) continue
                val spot = findFreeNear(p, 0f, 0f, b.w, b.h, null, pageW, pageH)
                if (spot != null) {
                    b.page = p
                    b.x = spot.x
                    b.y = spot.y
                    placed = true
                    break
                }
            }
            if (!placed) {
                ok = false
                break
            }
        }

        if (!ok) {
            for (i in blockers.indices) {
                blockers[i].page = savedPage[i]
                blockers[i].x = savedX[i]
                blockers[i].y = savedY[i]
            }
        }
        moving.page = oldPage
        moving.x = oldX
        moving.y = oldY
        moving.w = oldW
        moving.h = oldH
        return ok
    }

    companion object {
        const val KEY = "home_items"
        private const val EPS = 0.5f
        private const val STEP = 6f
        private const val PAD = 6f
    }
}
