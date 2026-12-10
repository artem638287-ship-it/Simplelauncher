package com.example.simplelauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

class AppInfo(
    val label: String,
    val component: ComponentName,
    val icon: Drawable,
    val category: AppCategory,
    val color: Int,
    /** Иконка без системной маски (квадрат): нужна, чтобы задавать свою форму. */
    val iconFull: Drawable = icon
) {
    val bitmap: Bitmap? get() = (icon as? BitmapDrawable)?.bitmap

    fun iconFor(custom: Boolean): Drawable = if (custom) iconFull else icon

    fun bitmapFor(custom: Boolean): Bitmap? =
        ((if (custom) iconFull else icon) as? BitmapDrawable)?.bitmap
}
