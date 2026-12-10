package com.example.simplelauncher

import org.json.JSONArray
import org.json.JSONObject

enum class ItemType { APP, FOLDER, WIDGET, CLOCK }

/**
 * Один объект на рабочем столе. Положение и размер хранятся в dp от левого верхнего
 * угла страницы — никакой сетки, объект можно поставить куда угодно.
 */
class HomeItem(
    val id: Long,
    val type: ItemType,
    var page: Int,
    var x: Float = 0f,
    var y: Float = 0f,
    var w: Float = 0f,
    var h: Float = 0f
) {
    /** Масштаб иконки или папки (1 — обычный размер). */
    var scale: Float = 1f
    var component: String = ""
    var title: String = ""
    val apps: MutableList<String> = ArrayList()
    var widgetId: Int = -1
    var clockStyle: Int = 0
    var clockFont: Int = 0
    var clockColor: Int = 0

    // Данные старой версии (сетка). Переводятся в свободные координаты при первом запуске.
    var legacy: Boolean = false
    var lcol: Int = 0
    var lrow: Int = 0
    var lsx: Int = 1
    var lsy: Int = 1

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id)
        o.put("type", type.name)
        o.put("page", page)
        o.put("x", x.toDouble())
        o.put("y", y.toDouble())
        o.put("w", w.toDouble())
        o.put("h", h.toDouble())
        o.put("scale", scale.toDouble())
        o.put("component", component)
        o.put("title", title)
        val arr = JSONArray()
        for (a in apps) arr.put(a)
        o.put("apps", arr)
        o.put("widgetId", widgetId)
        o.put("cs", clockStyle)
        o.put("cf", clockFont)
        o.put("cc", clockColor)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): HomeItem {
            val item = HomeItem(
                o.getLong("id"),
                ItemType.valueOf(o.getString("type")),
                o.getInt("page")
            )
            if (o.has("x")) {
                item.x = o.getDouble("x").toFloat()
                item.y = o.getDouble("y").toFloat()
                item.w = o.optDouble("w", 0.0).toFloat()
                item.h = o.optDouble("h", 0.0).toFloat()
                item.scale = o.optDouble("scale", 1.0).toFloat()
            } else {
                item.legacy = true
                item.lcol = o.optInt("col", 0)
                item.lrow = o.optInt("row", 0)
                item.lsx = o.optInt("sx", 1)
                item.lsy = o.optInt("sy", 1)
            }
            item.component = o.optString("component", "")
            item.title = o.optString("title", "")
            val arr = o.optJSONArray("apps")
            if (arr != null) {
                for (i in 0 until arr.length()) item.apps.add(arr.getString(i))
            }
            item.widgetId = o.optInt("widgetId", -1)
            item.clockStyle = o.optInt("cs", 0)
            item.clockFont = o.optInt("cf", 0)
            item.clockColor = o.optInt("cc", 0)
            return item
        }
    }
}
