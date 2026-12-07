package com.example.simplelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var pager: ViewPager2
    private lateinit var pagesAdapter: PagesAdapter
    private lateinit var dockAdapter: AppAdapter
    private lateinit var drawerAdapter: AppAdapter
    private lateinit var dots: TextView
    private lateinit var emptyHint: View
    private lateinit var drawer: View
    private lateinit var search: EditText
    private lateinit var batteryText: TextView
    private lateinit var batteryBar: ProgressBar
    private lateinit var gestures: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var menuDialog: AlertDialog? = null
    private var allApps: List<AppInfo> = emptyList()
    private var packageReceiverRegistered = false
    private var batteryReceiverRegistered = false

    // Установка/удаление приложений -> обновляем список
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            loadApps()
        }
    }

    // Уровень заряда батареи
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateBattery(intent)
        }
    }

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            updateDots(position)
        }
    }

    // ---------- Жизненный цикл ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)

        pager = findViewById(R.id.pager)
        dots = findViewById(R.id.dots)
        emptyHint = findViewById(R.id.emptyHint)
        drawer = findViewById(R.id.drawer)
        search = findViewById(R.id.search)
        batteryText = findViewById(R.id.batteryText)
        batteryBar = findViewById(R.id.batteryBar)

        // Рабочий стол из нескольких страниц
        pagesAdapter = PagesAdapter(::launch, ::showDesktopMenu)
        pager.adapter = pagesAdapter
        pager.registerOnPageChangeCallback(pageCallback)

        // Док: лежит вне ViewPager2, поэтому не исчезает при перелистывании
        dockAdapter = AppAdapter(::launch, ::showDockMenu, showLabels = false)
        findViewById<RecyclerView>(R.id.dockGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, DOCK_SIZE)
            adapter = dockAdapter
            isNestedScrollingEnabled = false
        }

        // Список всех приложений
        drawerAdapter = AppAdapter(::launch, ::showDrawerMenu)
        findViewById<RecyclerView>(R.id.drawerGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            adapter = drawerAdapter
        }

        findViewById<View>(R.id.openDrawer).setOnClickListener { openDrawer() }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })

        // Свайп вверх открывает список приложений
        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 != null && !isDrawerOpen() &&
                    e1.y - e2.y > 150 && abs(vy) > abs(vx)
                ) {
                    openDrawer()
                    return true
                }
                return false
            }
        })

        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerSystemReceiver(packageReceiver, filter)
        packageReceiverRegistered = true

        loadApps()
    }

    override fun onStart() {
        super.onStart()
        // Батарею слушаем только пока экран виден
        val sticky = registerSystemReceiver(
            batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        batteryReceiverRegistered = true
        if (sticky != null) updateBattery(sticky)
    }

    override fun onStop() {
        super.onStop()
        if (batteryReceiverRegistered) {
            unregisterReceiver(batteryReceiver)
            batteryReceiverRegistered = false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Всё, что может держать ссылку на Activity, отпускаем
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        drawer.animate().cancel()
        menuDialog?.dismiss()
        menuDialog = null
        pager.unregisterOnPageChangeCallback(pageCallback)
        pager.adapter = null
        if (packageReceiverRegistered) {
            unregisterReceiver(packageReceiver)
            packageReceiverRegistered = false
        }
    }

    // ---------- Кнопки "Домой" и "Назад" ----------

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Лаунчер уже запущен, и пользователь снова нажал "Домой"
        if (intent != null &&
            intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_HOME)
        ) {
            goHome()
        }
    }

    private fun goHome() {
        menuDialog?.dismiss()
        if (isDrawerOpen()) closeDrawer()
        pager.setCurrentItem(0, hasWindowFocus())
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Лаунчер не должен закрываться по "Назад"
        when {
            isDrawerOpen() -> closeDrawer()
            pager.currentItem != 0 -> pager.setCurrentItem(0, true)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    // ---------- Загрузка приложений ----------

    private fun loadApps() {
        if (executor.isShutdown) return
        executor.execute {
            val apps = queryApps()
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                allApps = apps
                if (!prefs.contains(KEY_DOCK)) pinDefaults() else refresh()
            }
        }
    }

    private fun queryApps(): List<AppInfo> {
        val pm = packageManager
        val result = ArrayList<AppInfo>()
        for (ri in queryLauncherActivities(pm)) {
            val info = ri.activityInfo ?: continue
            if (info.packageName == packageName) continue
            try {
                result.add(
                    AppInfo(
                        label = ri.loadLabel(pm).toString(),
                        component = ComponentName(info.packageName, info.name),
                        icon = ri.loadIcon(pm)
                    )
                )
            } catch (e: Exception) {
                // Одно сломанное приложение не должно ронять весь лаунчер
            }
        }
        return result.sortedBy { it.label.lowercase() }
    }

    // На Android 13+ (API 33) старые методы с int-флагами устарели
    @Suppress("DEPRECATION")
    private fun queryLauncherActivities(pm: PackageManager): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                pm.queryIntentActivities(intent, 0)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Suppress("DEPRECATION")
    private fun resolvePackage(intent: Intent): String? {
        return try {
            val ri = if (Build.VERSION.SDK_INT >= 33) {
                packageManager.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            ri?.activityInfo?.packageName
        } catch (e: Exception) {
            null
        }
    }

    // Android 13/14: приёмнику нужен флаг видимости; для системных событий это EXPORTED
    private fun registerSystemReceiver(receiver: BroadcastReceiver, filter: IntentFilter): Intent? {
        return if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    // ---------- Рабочий стол и док ----------

    private fun readList(key: String): List<ComponentName> =
        prefs.getString(key, "").orEmpty()
            .split(";")
            .mapNotNull { ComponentName.unflattenFromString(it) }

    private fun writeList(key: String, list: List<ComponentName>) {
        prefs.edit().putString(key, list.joinToString(";") { it.flattenToString() }).apply()
        refresh()
    }

    private fun resolve(list: List<ComponentName>): List<AppInfo> =
        list.mapNotNull { c -> allApps.firstOrNull { it.component == c } }

    private fun refresh() {
        val desktop = resolve(readList(KEY_PINNED))
        pagesAdapter.submit(desktop)
        emptyHint.visibility = if (desktop.isEmpty()) View.VISIBLE else View.GONE
        dockAdapter.submit(resolve(readList(KEY_DOCK)))
        updateDots(pager.currentItem)
        applyFilter()
    }

    private fun applyFilter() {
        val q = search.text.toString().trim().lowercase()
        drawerAdapter.submit(
            if (q.isEmpty()) allApps else allApps.filter { it.label.lowercase().contains(q) }
        )
    }

    private fun updateDots(current: Int) {
        val count = pagesAdapter.itemCount
        dots.text = (0 until count).joinToString("  ") { if (it == current) "●" else "○" }
        dots.visibility = if (count > 1) View.VISIBLE else View.INVISIBLE
    }

    private fun addToDesktop(app: AppInfo) {
        val list = readList(KEY_PINNED)
        if (app.component in list) {
            toast(R.string.already_added)
            return
        }
        writeList(KEY_PINNED, list + app.component)
        toast(R.string.added_to_home)
    }

    private fun addToDock(app: AppInfo) {
        val current = resolve(readList(KEY_DOCK)).map { it.component }
        when {
            app.component in current -> toast(R.string.already_added)
            current.size >= DOCK_SIZE -> toast(R.string.dock_full)
            else -> {
                writeList(KEY_DOCK, current + app.component)
                toast(R.string.added_to_dock)
            }
        }
    }

    private fun removeFrom(key: String, app: AppInfo) =
        writeList(key, readList(key) - app.component)

    // При первом запуске кладём в док телефон, сообщения, браузер и камеру
    private fun pinDefaults() {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        val dock = mutableListOf<ComponentName>()
        for (intent in intents) {
            val pkg = resolvePackage(intent)
            val app = allApps.firstOrNull { it.component.packageName == pkg }
            if (app != null && app.component !in dock && dock.size < DOCK_SIZE) {
                dock.add(app.component)
            }
        }
        if (!prefs.contains(KEY_PINNED)) prefs.edit().putString(KEY_PINNED, "").apply()
        writeList(KEY_DOCK, dock)
    }

    // ---------- Список приложений ----------

    private fun isDrawerOpen() = drawer.visibility == View.VISIBLE

    private fun openDrawer() {
        search.setText("")
        drawer.animate().cancel()
        drawer.alpha = 0f
        drawer.translationY = 200f
        drawer.visibility = View.VISIBLE
        drawer.animate().alpha(1f).translationY(0f).setDuration(200).start()
    }

    private fun closeDrawer() {
        hideKeyboard()
        drawer.animate().cancel()
        drawer.animate().alpha(0f).translationY(200f).setDuration(150)
            .withEndAction { drawer.visibility = View.GONE }
            .start()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(search.windowToken, 0)
    }

    // ---------- Виджет батареи ----------

    private fun updateBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        batteryText.text = getString(
            if (charging) R.string.battery_charging else R.string.battery, percent
        )
        batteryBar.progress = percent
    }

    // ---------- Запуск и меню ----------

    private fun launch(app: AppInfo) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
            if (isDrawerOpen()) closeDrawer()
        } catch (e: Exception) {
            toast(R.string.cannot_open)
        }
    }

    private fun startActivitySafe(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast(R.string.cannot_open)
        }
    }

    private fun showDesktopMenu(app: AppInfo) = showMenu(
        app,
        listOf(
            getString(R.string.remove_from_home) to { removeFrom(KEY_PINNED, app) },
            getString(R.string.add_to_dock) to { addToDock(app) }
        )
    )

    private fun showDockMenu(app: AppInfo) = showMenu(
        app,
        listOf(
            getString(R.string.remove_from_dock) to { removeFrom(KEY_DOCK, app) }
        )
    )

    private fun showDrawerMenu(app: AppInfo) = showMenu(
        app,
        listOf(
            getString(R.string.add_to_home) to { addToDesktop(app) },
            getString(R.string.add_to_dock) to { addToDock(app) }
        )
    )

    private fun showMenu(app: AppInfo, extra: List<Pair<String, () -> Unit>>) {
        val uri = Uri.parse("package:${app.component.packageName}")
        val entries: List<Pair<String, () -> Unit>> = extra + listOf(
            getString(R.string.app_info) to {
                startActivitySafe(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
            },
            getString(R.string.uninstall) to {
                startActivitySafe(Intent(Intent.ACTION_DELETE, uri))
            }
        )
        menuDialog?.dismiss()
        menuDialog = AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(entries.map { it.first }.toTypedArray()) { _, which ->
                entries[which].second()
            }
            .setOnDismissListener { menuDialog = null }
            .show()
    }

    private fun toast(resId: Int) =
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()

    companion object {
        private const val KEY_PINNED = "pinned"
        private const val KEY_DOCK = "dock"
        private const val DOCK_SIZE = 4
    }
}
