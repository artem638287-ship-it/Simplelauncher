package com.example.simplelauncher

import android.content.pm.ApplicationInfo
import android.os.Build

/** Категории библиотеки приложений (порядок = порядок показа). */
enum class AppCategory(val titleRes: Int) {
    GAMES(R.string.cat_games),
    GOOGLE(R.string.cat_google),
    SOCIAL(R.string.cat_social),
    MEDIA(R.string.cat_media),
    MUSIC(R.string.cat_music),
    PRODUCTIVITY(R.string.cat_productivity),
    TRAVEL(R.string.cat_travel),
    NEWS(R.string.cat_news),
    SAMSUNG(R.string.cat_samsung),
    SYSTEM(R.string.cat_system),
    OTHER(R.string.cat_other);

    companion object {
        private val SOCIAL_PREFIXES = listOf(
            "org.telegram", "com.whatsapp", "com.vkontakte", "com.vk.", "com.viber",
            "com.instagram", "com.facebook", "com.zhiliaoapp", "com.ss.android.ugc",
            "com.snapchat", "com.discord", "com.twitter", "ru.ok.android", "com.skype",
            "com.tencent.mm"
        )

        fun of(info: ApplicationInfo): AppCategory {
            val pkg = info.packageName
            if (isGame(info)) return GAMES
            if (pkg.startsWith("com.google.") || pkg == "com.android.vending" ||
                pkg == "com.android.chrome"
            ) return GOOGLE
            if (SOCIAL_PREFIXES.any { pkg.startsWith(it) }) return SOCIAL
            if (Build.VERSION.SDK_INT >= 26) {
                when (info.category) {
                    ApplicationInfo.CATEGORY_SOCIAL -> return SOCIAL
                    ApplicationInfo.CATEGORY_IMAGE, ApplicationInfo.CATEGORY_VIDEO -> return MEDIA
                    ApplicationInfo.CATEGORY_AUDIO -> return MUSIC
                    ApplicationInfo.CATEGORY_PRODUCTIVITY -> return PRODUCTIVITY
                    ApplicationInfo.CATEGORY_MAPS -> return TRAVEL
                    ApplicationInfo.CATEGORY_NEWS -> return NEWS
                }
            }
            if (pkg.startsWith("com.samsung.") || pkg.startsWith("com.sec.")) return SAMSUNG
            if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) return SYSTEM
            return OTHER
        }

        @Suppress("DEPRECATION")
        private fun isGame(info: ApplicationInfo): Boolean {
            if (Build.VERSION.SDK_INT >= 26 && info.category == ApplicationInfo.CATEGORY_GAME) {
                return true
            }
            return info.flags and ApplicationInfo.FLAG_IS_GAME != 0
        }
    }
}
