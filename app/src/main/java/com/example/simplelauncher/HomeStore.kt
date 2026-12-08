package com.example.simplelauncher

import android.content.SharedPreferences
import org.json.JSONArray
import kotlin.math.min

/** Хранит расположение всех объектов на рабочем столе (сетка cols x rows на каждой странице). */
class HomeStore(private val prefs: SharedPreferences) {

    val items = ArrayList<HomeItem>()
    var cols = 4
    var rows = 5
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

    fun inside(col: Int, row: Int, sx: Int, sy: Int): Boolean =
        col >= 0 && row >= 0 && sx >= 1 && sy >= 1 && col + sx <= cols && row + sy <= rows

    fun overlapping(page: Int, col: Int, row: Int, sx: Int, sy: Int, ignore: HomeItem?): HomeItem? {
        for (o in items) {
            if (o === ignore || o.page != page) continue
            if (col < o.col + o.spanX && col + sx > o.col &&
                row < o.row + o.spanY && row + sy > o.row
            ) return o
        }
        return null
    }

    fun isFree(page: Int, col: Int, row: Int, sx: Int, sy: Int, ignore: HomeItem?): Boolean =
        inside(col, row, sx, sy) && overlapping(page, col, row, sx, sy, ignore) == null

    fun itemAt(page: Int, col: Int, row: Int, ignore: HomeItem?): HomeItem? =
        items.firstOrNull {
            it !== ignore && it.page == page &&
                col >= it.col && col < it.col + it.spanX &&
                row >= it.row && row < it.row + it.spanY
        }

    /** Ближайшая к (col,row) свободная ячейка нужного размера на странице. */
    fun findFreeNear(page: Int, col: Int, row: Int, sx: Int, sy: Int, ignore: HomeItem?): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDistance = Int.MAX_VALUE
        for (r in 0..(rows - sy)) {
            for (c in 0..(cols - sx)) {
                if (overlapping(page, c, r, sx, sy, ignore) == null) {
                    val d = (c - col) * (c - col) + (r - row) * (r - row)
                    if (d < bestDistance) {
                        bestDistance = d
                        best = Pair(c, r)
                    }
                }
            }
        }
        return best
    }

    /** Первое свободное место, начиная со страницы startPage. Возвращает (страница, столбец, строка). */
    fun findFree(sx: Int, sy: Int, startPage: Int = 0): Triple<Int, Int, Int> {
        val w = min(sx, cols)
        val h = min(sy, rows)
        val last = pageCount()
        for (p in startPage..last) {
            val spot = findFreeNear(p, 0, 0, w, h, null)
            if (spot != null) return Triple(p, spot.first, spot.second)
        }
        return Triple(last, 0, 0)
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

    /** После смены размера сетки возвращает вылезшие за границы объекты на экран. */
    fun relayout() {
        val sorted = items.sortedWith(compareBy({ it.page }, { it.row }, { it.col }))
        items.clear()
        for (item in sorted) {
            item.spanX = min(item.spanX, cols)
            item.spanY = min(item.spanY, rows)
            val ok = inside(item.col, item.row, item.spanX, item.spanY) &&
                overlapping(item.page, item.col, item.row, item.spanX, item.spanY, null) == null
            if (!ok) {
                val spot = findFreeNear(
                    item.page, item.col.coerceIn(0, cols - 1), item.row.coerceIn(0, rows - 1),
                    item.spanX, item.spanY, null
                )
                if (spot != null) {
                    item.col = spot.first
                    item.row = spot.second
                } else {
                    val free = findFree(item.spanX, item.spanY, item.page)
                    item.page = free.first
                    item.col = free.second
                    item.row = free.third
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
                            val single = HomeItem(newId(), ItemType.APP, item.page, item.col, item.row)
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

    companion object {
        const val KEY = "home_items"
    }
}
