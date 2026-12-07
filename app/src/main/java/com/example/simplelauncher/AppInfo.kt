package com.example.simplelauncher

import android.content.ComponentName
import android.graphics.drawable.Drawable

data class AppInfo(
    val label: String,
    val component: ComponentName,
    val icon: Drawable
)
