package com.example.simplelauncher

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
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
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var config: LauncherConfig
    private lateinit var widgetManager: AppWidgetManager
    private lateinit var widgetHost: AppWidgetHost

    private lateinit var home: View
    private lateinit var header: View
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var settingsBtn: ImageView
    private lateinit var pager: ViewPager2
    private lateinit var pagesAdapter: PagesAdapter
    private lateinit var dockAdapter: AppAdapter
    private lateinit var drawerAdapter: AppAdapter
    private lateinit var dots: TextView
    private lateinit var emptyHint: TextView
    private lateinit var drawer: View
    private lateinit var search: EditText
    private lateinit var batteryText: TextView
    private lateinit var batteryBar: ProgressBar
    private lateinit var gestures: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val widgetViews = HashMap<Int, AppWidgetHostView>()
    private var menuDialog: AlertDialog? = null
    private var allApps: List<AppInfo> = emptyList()
    private var desktopEmpty = true
    private var pendingWidgetId = -1
    private var packageReceiverRegistered = false
    private var batteryReceiverRegistered = false

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            loadApps()
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateBattery(intent)
        }
    }

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            updateDots(position)
            updateHint(position)
        }
    }

    // ---------- Жизненный цикл ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        config = LauncherConfig(prefs)
        pendingWidgetId = savedInstanceState?.getInt(KEY_PENDING_WIDGET, -1) ?: -1

        // applicationContext, чтобы виджеты не держали ссылку на Activity
        widgetManager = AppWidgetManager.getInstance(applicationContext)
        widgetHost = AppWidgetHost(applicationContext, HOST_ID)

        home = findViewById(R.id.home)
        header = findViewById(R.id.header)
        clockView = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        settingsBtn = findViewById(R.id.settingsBtn)
        pager = findViewById(R.id.pager)
        dots = findViewById(R.id.dots)
        emptyHint = findViewById(R.id.emptyHint)
        drawer = findViewById(R.id.drawer)
        search = findViewById(R.id.search)
        batteryText = findViewById(R.id.batteryText)
        batteryBar = findViewById(R.id.batteryBar)

        // Рабочий стол: страница виджетов + страницы с иконками
        pagesAdapter = PagesAdapter(config, ::launch, ::showDesktopMenu, ::bindWidgets, ::showWidgetPicker)
        pager.adapter = pagesAdapter
        pager.setCurrentItem(HOME_PAGE, false)
        pager.registerOnPageChangeCallback(pageCallback)

        // Плавный переход между страницами: соседние страницы чуть уменьшаются и бледнеют
        pager.setPageTransformer { page, position ->
            val d = min(abs(position), 1f)
            page.alpha = 1f - 0.6f * d
            val scale = 1f - 0.08f * d
            page.scaleX = scale
            page.scaleY = scale
        }

        // Док лежит вне ViewPager2, поэтому не исчезает при перелистывании
        dockAdapter = AppAdapter(config, IconMode.DOCK, ::launch, ::showDockMenu)
        findViewById<RecyclerView>(R.id.dockGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, DOCK_SIZE)
            adapter = dockAdapter
            isNestedScrollingEnabled = false
        }

        drawerAdapter = AppAdapter(config, IconMode.DRAWER, ::launch, ::showDrawerMenu)
        findViewById<RecyclerView>(R.id.drawerGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            adapter = drawerAdapter
        }

        findViewById<View>(R.id.openDrawer).setOnClickListener { openDrawer() }
        settingsBtn.setOnClickListener { showSettings() }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })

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

        applyColors()
        loadApps()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PENDING_WIDGET, pendingWidgetId)
    }

    override fun onStart() {
        super.onStart()
        val sticky = registerSystemReceiver(
            batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        batteryReceiverRegistered = true
        if (sticky != null) updateBattery(sticky)
        // Виджеты обновляются, только пока лаунчер виден
        try { widgetHost.startListening() } catch (e: Exception) { /* ignore */ }
    }

    override fun onStop() {
        super.onStop()
        if (batteryReceiverRegistered) {
            unregisterReceiver(batteryReceiver)
            batteryReceiverRegistered = false
        }
        try { widgetHost.stopListening() } catch (e: Exception) { /* ignore */ }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        drawer.animate().cancel()
        home.animate().cancel()
        menuDialog?.dismiss()
        menuDialog = null
        for (view in widgetViews.values) (view.parent as? ViewGroup)?.removeView(view)
        widgetViews.clear()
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
        pager.setCurrentItem(HOME_PAGE, hasWindowFocus())
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            isDrawerOpen() -> closeDrawer()
            pager.currentItem != HOME_PAGE -> pager.setCurrentItem(HOME_PAGE, true)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    // ---------- Результаты системных окон (виджеты, обои) ----------

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_BIND, REQ_CONFIGURE -> {
                val id = pendingWidgetId
                pendingWidgetId = -1
                if (id == -1) return
                if (resultCode != RESULT_OK) {
                    try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { /* ignore */ }
                } else if (requestCode == REQ_BIND) {
                    configureOrAdd(id)
                } else {
                    addWidget(id)
                }
            }
            REQ_WALLPAPER -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) applyWallpaper(uri)
            }
        }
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
                // Одно сломанное приложение не должно ронять лаунчер
            }
        }
        return result.sortedBy { it.label.lowercase() }
    }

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
        desktopEmpty = desktop.isEmpty()
        pagesAdapter.submit(desktop)
        dockAdapter.submit(resolve(readList(KEY_DOCK)))
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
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

    private fun updateHint(page: Int) {
        emptyHint.visibility =
            if (desktopEmpty && page == HOME_PAGE) View.VISIBLE else View.GONE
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

    // ---------- Список приложений (анимации) ----------

    private fun isDrawerOpen() = drawer.visibility == View.VISIBLE

    private fun dp(v: Int): Float = v * resources.displayMetrics.density

    private fun openDrawer() {
        search.setText("")
        drawer.animate().cancel()
        home.animate().cancel()
        drawer.alpha = 0f
        drawer.translationY = dp(160)
        drawer.visibility = View.VISIBLE
        // Рабочий стол слегка уходит вглубь, список выезжает снизу
        home.animate().scaleX(0.92f).scaleY(0.92f).alpha(0.3f)
            .setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start()
        drawer.animate().alpha(1f).translationY(0f)
            .setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    private fun closeDrawer() {
        hideKeyboard()
        drawer.animate().cancel()
        home.animate().cancel()
        home.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(240).setInterpolator(DecelerateInterpolator(2f)).start()
        drawer.animate().alpha(0f).translationY(dp(160))
            .setDuration(220).setInterpolator(AccelerateInterpolator(1.5f))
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

    // ---------- Запуск приложений ----------

    private fun launch(app: AppInfo, source: View) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            // Приложение "вырастает" из иконки, как на iPhone
            val options = try {
                ActivityOptions.makeScaleUpAnimation(
                    source, 0, 0, source.width, source.height
                ).toBundle()
            } catch (e: Exception) {
                null
            }
            startActivity(intent, options)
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

    // ---------- Меню приложений ----------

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
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(entries.map { it.first }.toTypedArray()) { _, which ->
                    entries[which].second()
                }
        )
    }

    // Единственный диалог за раз; ссылка очищается, чтобы не держать Activity
    private fun showDialog(builder: AlertDialog.Builder) {
        menuDialog?.dismiss()
        val dialog = builder.create()
        dialog.setOnDismissListener { if (menuDialog === dialog) menuDialog = null }
        menuDialog = dialog
        dialog.show()
    }

    // ---------- Настройки внешнего вида ----------

    private fun applyColors() {
        val c = config.textColor
        clockView.setTextColor(c)
        dateView.setTextColor(c)
        batteryText.setTextColor(c)
        dots.setTextColor(c)
        emptyHint.setTextColor(c)
        settingsBtn.setColorFilter(c)
        batteryBar.progressTintList = ColorStateList.valueOf(c)
        batteryBar.progressBackgroundTintList =
            ColorStateList.valueOf((c and 0xFFFFFF) or 0x33000000)
        header.visibility = if (config.showHeader) View.VISIBLE else View.GONE
    }

    private fun onOff(value: Boolean) =
        getString(if (value) R.string.on else R.string.off)

    private fun sizeName() = getString(
        when (config.iconSizeDp) {
            40 -> R.string.size_small
            52 -> R.string.size_large
            else -> R.string.size_medium
        }
    )

    private fun applyAndReopenSettings() {
        applyColors()
        refresh()
        showSettings()
    }

    private fun showSettings() {
        val items = arrayOf(
            getString(R.string.set_wallpaper),
            getString(R.string.add_widget),
            getString(R.string.set_icon_size, sizeName()),
            getString(R.string.set_labels, onOff(config.showLabels)),
            getString(R.string.set_columns, config.columns),
            getString(
                R.string.set_text_color,
                getString(if (config.darkText) R.string.color_dark else R.string.color_white)
            ),
            getString(R.string.set_header, onOff(config.showHeader))
        )
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(R.string.settings)
                .setItems(items) { _, which ->
                    when (which) {
                        0 -> pickWallpaper()
                        1 -> showWidgetPicker()
                        2 -> {
                            config.iconSizeDp = when (config.iconSizeDp) {
                                40 -> 48
                                48 -> 52
                                else -> 40
                            }
                            applyAndReopenSettings()
                        }
                        3 -> {
                            config.showLabels = !config.showLabels
                            applyAndReopenSettings()
                        }
                        4 -> {
                            config.columns = if (config.columns == 4) 5 else 4
                            applyAndReopenSettings()
                        }
                        5 -> {
                            config.darkText = !config.darkText
                            applyAndReopenSettings()
                        }
                        6 -> {
                            config.showHeader = !config.showHeader
                            applyAndReopenSettings()
                        }
                    }
                }
        )
    }

    // ---------- Обои ----------

    private fun pickWallpaper() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(
                Intent.createChooser(intent, getString(R.string.set_wallpaper)), REQ_WALLPAPER
            )
        } catch (e: Exception) {
            toast(R.string.cannot_open)
        }
    }

    private fun applyWallpaper(uri: Uri) {
        if (executor.isShutdown) return
        toast(R.string.wallpaper_setting)
        executor.execute {
            val ok = try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    WallpaperManager.getInstance(applicationContext).setStream(
                        stream, null, true,
                        WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    )
                }
                true
            } catch (e: Exception) {
                false
            }
            mainHandler.post {
                if (!isDestroyed) {
                    toast(if (ok) R.string.wallpaper_done else R.string.wallpaper_failed)
                }
            }
        }
    }

    // ---------- Виджеты Android ----------

    private fun readWidgetIds(): List<Int> =
        prefs.getString(KEY_WIDGETS, "").orEmpty().split(",").mapNotNull { it.toIntOrNull() }

    private fun writeWidgetIds(ids: List<Int>) {
        prefs.edit().putString(KEY_WIDGETS, ids.joinToString(",")).apply()
    }

    private fun widgetTitle(p: AppWidgetProviderInfo): String {
        val label = try {
            p.loadLabel(packageManager)
        } catch (e: Exception) {
            p.provider.shortClassName
        }
        val app = try {
            packageManager.getApplicationInfo(p.provider.packageName, 0)
                .loadLabel(packageManager).toString()
        } catch (e: Exception) {
            p.provider.packageName
        }
        return "$label · $app"
    }

    private fun showWidgetPicker() {
        val providers: List<AppWidgetProviderInfo> = try {
            widgetManager.installedProviders
        } catch (e: Exception) {
            emptyList()
        }
        if (providers.isEmpty()) {
            toast(R.string.no_widgets)
            return
        }
        val entries = providers.map { widgetTitle(it) to it }.sortedBy { it.first.lowercase() }
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(R.string.add_widget)
                .setItems(entries.map { it.first }.toTypedArray()) { _, which ->
                    startAddWidget(entries[which].second)
                }
        )
    }

    private fun startAddWidget(provider: AppWidgetProviderInfo) {
        try {
            val id = widgetHost.allocateAppWidgetId()
            if (widgetManager.bindAppWidgetIdIfAllowed(id, provider.provider)) {
                configureOrAdd(id)
            } else {
                // Системное окно с запросом разрешения на виджет
                pendingWidgetId = id
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                startActivityForResult(intent, REQ_BIND)
            }
        } catch (e: Exception) {
            toast(R.string.widget_failed)
        }
    }

    private fun configureOrAdd(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info?.configure != null) {
            pendingWidgetId = id
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(
                    this, id, 0, REQ_CONFIGURE, null
                )
            } catch (e: Exception) {
                pendingWidgetId = -1
                addWidget(id)
            }
        } else {
            addWidget(id)
        }
    }

    private fun addWidget(id: Int) {
        writeWidgetIds(readWidgetIds() + id)
        pagesAdapter.refreshWidgets()
        pager.setCurrentItem(0, true)
    }

    private fun removeWidget(id: Int) {
        writeWidgetIds(readWidgetIds() - id)
        widgetViews.remove(id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { /* ignore */ }
        pagesAdapter.refreshWidgets()
    }

    // Заполняем страницу виджетов (вызывается из PagesAdapter)
    private fun bindWidgets(container: LinearLayout) {
        container.removeAllViews()
        val ids = readWidgetIds()
        val valid = ArrayList<Int>()
        for (id in ids) {
            val info = try { widgetManager.getAppWidgetInfo(id) } catch (e: Exception) { null }
            if (info == null) {
                // Приложение с виджетом удалили
                try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { /* ignore */ }
                widgetViews.remove(id)
                continue
            }
            valid.add(id)
            val view = widgetViews.getOrPut(id) { createWidgetView(id, info) }
            (view.parent as? ViewGroup)?.removeView(view)

            val height = maxOf(info.minHeight, dp(110).toInt())
            val card = FrameLayout(this)
            card.addView(
                view,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
            )
            val removeParams = FrameLayout.LayoutParams(
                dp(28).toInt(), dp(28).toInt(), Gravity.TOP or Gravity.END
            ).apply { setMargins(0, dp(6).toInt(), dp(6).toInt(), 0) }
            card.addView(removeButton(id), removeParams)

            val cardParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12).toInt() }
            container.addView(card, cardParams)
        }
        if (valid.size != ids.size) writeWidgetIds(valid)
    }

    private fun createWidgetView(id: Int, info: AppWidgetProviderInfo): AppWidgetHostView {
        val view = widgetHost.createView(applicationContext, id, info)
        val density = resources.displayMetrics.density
        // Сообщаем виджету его реальный размер, чтобы он выбрал правильную раскладку
        view.addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
            val w = ((right - left) / density).toInt()
            val h = ((bottom - top) / density).toInt()
            val key = "${w}x$h"
            if (w > 0 && h > 0 && v.tag != key) {
                v.tag = key
                (v as? AppWidgetHostView)?.updateAppWidgetSize(Bundle(), w, h, w, h)
            }
        }
        return view
    }

    private fun removeButton(id: Int): View = TextView(this).apply {
        text = "✕"
        gravity = Gravity.CENTER
        setTextColor(0xFFFFFFFF.toInt())
        textSize = 12f
        setBackgroundResource(R.drawable.bg_dock)
        contentDescription = getString(R.string.remove_widget)
        setOnClickListener { removeWidget(id) }
    }

    private fun toast(resId: Int) =
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()

    companion object {
        private const val KEY_PINNED = "pinned"
        private const val KEY_DOCK = "dock"
        private const val KEY_WIDGETS = "widgets"
        private const val KEY_PENDING_WIDGET = "pending_widget"
        private const val DOCK_SIZE = 4
        private const val HOME_PAGE = 1 // страница 0 — виджеты
        private const val HOST_ID = 1024
        private const val REQ_BIND = 1
        private const val REQ_CONFIGURE = 2
        private const val REQ_WALLPAPER = 3
    }
}
