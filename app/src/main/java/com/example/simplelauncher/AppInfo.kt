package com.example.simplelauncher

import android.content.ComponentName
import android.graphics.drawable.Drawable

class AppInfo(
    val label: String,
    val component: ComponentName,
    val icon: Drawable,
    val category: AppCategory,
    val color: Int
)
