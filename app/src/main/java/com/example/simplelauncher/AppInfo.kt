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
    val color: Int
) {
    val bitmap: Bitmap? get() = (icon as? BitmapDrawable)?.bitmap
}
