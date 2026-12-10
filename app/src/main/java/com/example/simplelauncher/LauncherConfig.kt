package com.example.simplelauncher

import android.content.SharedPreferences
import android.graphics.Color

/** Настройки внешнего вида. Хранятся в SharedPreferences. */
class LauncherConfig(private val prefs: SharedPreferences) {

    /** Размер иконок в dp (ползунок 32..140). */
    var iconSizeDp: Int
        get() = prefs.getInt("icon_size", 48).coerceIn(32, 140)
        set(value) = prefs.edit().putInt("icon_size", value.coerceIn(32, 140)).apply()

    /** Если true — форма иконок своя (радиус из ползунка), иначе системная. */
    var customShape: Boolean
        get() = prefs.getBoolean("custom_shape", false)
        set(value) = prefs.edit().putBoolean("custom_shape", value).apply()

    /** Скругление углов в процентах: 0 — прямые углы, 50 — круг. */
    var iconRadius: Int
        get() = prefs.getInt("icon_radius", 22).coerceIn(0, 50)
        set(value) = prefs.edit().putInt("icon_radius", value.coerceIn(0, 50)).apply()

    /** 0 — оригинальные цвета, 1 — чёрно-белые, 2 — монохром одного оттенка. */
    var iconColorMode: Int
        get() = prefs.getInt("icon_color_mode", 0)
        set(value) = prefs.edit().putInt("icon_color_mode", value).apply()

    var iconTint: Int
        get() = prefs.getInt("icon_tint", 0)
        set(value) = prefs.edit().putInt("icon_tint", value).apply()

    var showLabels: Boolean
        get() = prefs.getBoolean("show_labels", true)
        set(value) = prefs.edit().putBoolean("show_labels", value).apply()

    /** Столбцы старой сетки: нужны только для переноса данных из прошлых версий. */
    var columns: Int
        get() = prefs.getInt("columns", 4)
        set(value) = prefs.edit().putInt("columns", value).apply()

    var darkText: Boolean
        get() = prefs.getBoolean("dark_text", false)
        set(value) = prefs.edit().putBoolean("dark_text", value).apply()

    var showHeader: Boolean
        get() = prefs.getBoolean("show_header", true)
        set(value) = prefs.edit().putBoolean("show_header", value).apply()

    /** Затемнение обоев: 0..3 (0%, 15%, 30%, 45%). */
    var dimLevel: Int
        get() = prefs.getInt("dim_level", 0)
        set(value) = prefs.edit().putInt("dim_level", value).apply()

    var showDock: Boolean
        get() = prefs.getBoolean("show_dock", true)
        set(value) = prefs.edit().putBoolean("show_dock", value).apply()

    var showDots: Boolean
        get() = prefs.getBoolean("show_dots", true)
        set(value) = prefs.edit().putBoolean("show_dots", value).apply()

    /** Размер подписей: 0 — мелкий, 1 — обычный, 2 — крупный. */
    var labelSize: Int
        get() = prefs.getInt("label_size", 1)
        set(value) = prefs.edit().putInt("label_size", value).apply()

    var haptics: Boolean
        get() = prefs.getBoolean("haptics", true)
        set(value) = prefs.edit().putBoolean("haptics", value).apply()

    /** Сила размытия: 0 — слабое, 1 — среднее, 2 — сильное. */
    var blurLevel: Int
        get() = prefs.getInt("blur_level", 1)
        set(value) = prefs.edit().putInt("blur_level", value).apply()

    val textColor: Int
        get() = if (darkText) 0xFF1A1A1A.toInt() else Color.WHITE
}
