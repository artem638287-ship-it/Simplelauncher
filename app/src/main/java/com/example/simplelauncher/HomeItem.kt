package com.example.simplelauncher

import org.json.JSONArray
import org.json.JSONObject

enum class ItemType { APP, FOLDER, WIDGET, CLOCK }

/** Один объект на рабочем столе: иконка, папка, виджет или часы. */
class HomeItem(
    val id: Long,
    val type: ItemType,
    var page: Int,
    var col: Int,
    var row: Int,
    var spanX: Int = 1,
    var spanY: Int = 1
) {
    var component: String = ""
    var title: String = ""
    val apps: MutableList<String> = ArrayList()
    var widgetId: Int = -1
    var clockStyle: Int = 0
    var clockFont: Int = 0
    var clockColor: Int = 0

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id)
        o.put("type", type.name)
        o.put("page", page)
        o.put("col", col)
        o.put("row", row)
        o.put("sx", spanX)
        o.put("sy", spanY)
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
                o.getInt("page"),
                o.getInt("col"),
                o.getInt("row"),
                o.optInt("sx", 1),
                o.optInt("sy", 1)
            )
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
