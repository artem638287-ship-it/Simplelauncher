package com.example.simplelauncher

import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityOptions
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
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {

    private enum class Touch { NONE, PENDING, DRAG, RESIZE }

    private class DropTarget(
        val page: Int,
        val x: Float,
        val y: Float,
        val merge: HomeItem?,
        val valid: Boolean,
        val reflow: Boolean = false
    )

    private lateinit var prefs: SharedPreferences
    private lateinit var config: LauncherConfig
    private lateinit var store: HomeStore
    private lateinit var widgetManager: AppWidgetManager
    private lateinit var widgetHost: AppWidgetHost

    private lateinit var root: FrameLayout
    private lateinit var home: View
    private lateinit var header: View
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var batteryText: TextView
    private lateinit var batteryBar: ProgressBar
    private lateinit var pager: ViewPager2
    private lateinit var dotsBar: LinearLayout
    private lateinit var emptyHint: TextView
    private lateinit var dock: View

    private lateinit var editTopBar: View
    private lateinit var editPanel: View
    private lateinit var clockRow: View
    private lateinit var chipLabels: TextView
    private lateinit var chipHeader: TextView
    private lateinit var chipText: TextView
    private lateinit var chipSize: TextView
    private lateinit var chipGrid: TextView
    private lateinit var chipClockStyle: TextView
    private lateinit var chipClockFont: TextView
    private lateinit var chipClockColor: TextView
    private lateinit var chipDim: TextView
    private lateinit var chipDock: TextView
    private lateinit var chipDots: TextView
    private lateinit var chipLabelSize: TextView
    private lateinit var chipHaptics: TextView
    private lateinit var chipBlur: TextView
    private lateinit var chipSizeNormal: TextView
    private lateinit var chipSizeLarge: TextView
    private lateinit var sizeRow: View
    private lateinit var wallpaperView: ImageView
    private lateinit var wallpaperBlur: ImageView
    private lateinit var dimView: View
    private lateinit var backdropView: ImageView
    private lateinit var undoBar: View

    private lateinit var drawer: View
    private lateinit var search: EditText
    private lateinit var categoryGrid: RecyclerView
    private lateinit var searchGrid: RecyclerView
    private lateinit var noResults: View

    private lateinit var dragLayer: View
    private lateinit var dragGhost: ImageView

    private lateinit var homeAdapter: HomePagerAdapter
    private lateinit var dockAdapter: AppAdapter
    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var searchAdapter: AppAdapter

    private lateinit var contextMenu: AppContextMenu
    private lateinit var widgetSheet: WidgetSheet
    private lateinit var folderPopup: FolderPopup
    private lateinit var launchAnimator: LaunchAnimator
    private lateinit var gestures: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val widgetViews = HashMap<Int, AppWidgetHostView>()
    private val iconCache = ConcurrentHashMap<ComponentName, AppInfo>()
    private val reloadRunnable = Runnable { loadApps() }

    private var allApps: List<AppInfo> = emptyList()
    private var appMap: Map<ComponentName, AppInfo> = emptyMap()
    private var selectedItem: HomeItem? = null
    private var openHomeFolder: HomeItem? = null
    private var pendingWidgetId = -1

    private var editMode = false
    private var libraryOpen = false
    private var menuOpen = false
    private var sheetOpen = false
    private var folderOpen = false
    private var blurSupported = false
    private var currentBlur = 0
    private var blurAnimator: ValueAnimator? = null
    private var packageReceiverRegistered = false
    private var batteryReceiverRegistered = false

    private var touchSlop = 0
    private var downX = 0f
    private var downY = 0f

    // Состояние жестов в режиме редактирования
    private var touch = Touch.NONE
    private var touchItem: HomeItem? = null
    private var touchBadgeHit = false
    private var resizeCorner = -1
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragItem: HomeItem? = null
    private var dragTarget: DropTarget? = null
    private var dragOffX = 0f
    private var dragOffY = 0f
    private var dragOrigX = 0f
    private var dragOrigY = 0f
    private var edgeDir = 0

    private var pendingRemoval: HomeItem? = null
    private val undoRunnable = Runnable { commitPendingRemoval() }
    private var backdropTarget: View? = null
    @Volatile private var wallpaperReady = false
    private var loadedWallpaperId = -1
    private var depthView: View? = null
    private var loadRetries = 0

    private val pageBinder = object : PageBinder {
        override fun pageCount(): Int = store.pageCount() + (if (editMode) 1 else 0)
        override fun bindPage(page: Int, view: HomePageView) = bindHomePage(page, view)
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart
            if (pkg != null) iconCache.keys.removeAll { it.packageName == pkg }
            mainHandler.removeCallbacks(reloadRunnable)
            mainHandler.postDelayed(reloadRunnable, 400)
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
            val sel = selectedItem
            if (sel != null && sel.page != position) selectItem(null)
            if (touch == Touch.DRAG) updateDrag(lastRawX, lastRawY)
        }
    }

    // Долгое нажатие (~1 с) на пустом месте открывает редактор
    private val editRunnable = Runnable {
        if (!editMode && !libraryOpen && !menuOpen && !sheetOpen && !folderOpen &&
            !launchAnimator.isShowing
        ) enterEditMode()
    }

    // Перелистывание страницы, пока объект удерживают у края экрана
    private val edgeRunnable = object : Runnable {
        override fun run() {
            if (touch != Touch.DRAG || edgeDir == 0) return
            val next = pager.currentItem + edgeDir
            if (next >= 0 && next < homeAdapter.itemCount) pager.setCurrentItem(next, true)
            mainHandler.postDelayed(this, 900)
        }
    }

    // ================= Жизненный цикл =================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        config = LauncherConfig(prefs)
        store = HomeStore(prefs)
        store.load()
        applyMetricsAll()
        pendingWidgetId = savedInstanceState?.getInt(KEY_PENDING_WIDGET, -1) ?: -1
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        blurSupported = Build.VERSION.SDK_INT >= 31 && windowManager.isCrossWindowBlurEnabled

        widgetManager = AppWidgetManager.getInstance(applicationContext)
        widgetHost = AppWidgetHost(applicationContext, HOST_ID)

        bindViews()
        setupHome()
        setupLibrary()
        setupOverlays()
        setupEditor()
        setupGestures()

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

    private fun bindViews() {
        root = findViewById(R.id.root)
        home = findViewById(R.id.home)
        header = findViewById(R.id.header)
        clockView = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        batteryText = findViewById(R.id.batteryText)
        batteryBar = findViewById(R.id.batteryBar)
        pager = findViewById(R.id.pager)
        dotsBar = findViewById(R.id.dotsBar)
        emptyHint = findViewById(R.id.emptyHint)
        dock = findViewById(R.id.dock)

        editTopBar = findViewById(R.id.editTopBar)
        editPanel = findViewById(R.id.editPanel)
        clockRow = findViewById(R.id.clockRow)
        chipLabels = findViewById(R.id.chipLabels)
        chipHeader = findViewById(R.id.chipHeader)
        chipText = findViewById(R.id.chipText)
        chipSize = findViewById(R.id.chipSize)
        chipGrid = findViewById(R.id.chipGrid)
        chipClockStyle = findViewById(R.id.chipClockStyle)
        chipClockFont = findViewById(R.id.chipClockFont)
        chipClockColor = findViewById(R.id.chipClockColor)
        chipDim = findViewById(R.id.chipDim)
        chipDock = findViewById(R.id.chipDock)
        chipDots = findViewById(R.id.chipDots)
        chipLabelSize = findViewById(R.id.chipLabelSize)
        chipHaptics = findViewById(R.id.chipHaptics)
        chipBlur = findViewById(R.id.chipBlur)
        chipSizeNormal = findViewById(R.id.chipSizeNormal)
        chipSizeLarge = findViewById(R.id.chipSizeLarge)
        sizeRow = findViewById(R.id.sizeRow)
        wallpaperView = findViewById(R.id.wallpaperView)
        wallpaperBlur = findViewById(R.id.wallpaperBlur)
        dimView = findViewById(R.id.dimView)
        backdropView = findViewById(R.id.backdropView)
        undoBar = findViewById(R.id.undoBar)

        drawer = findViewById(R.id.drawer)
        search = findViewById(R.id.search)
        categoryGrid = findViewById(R.id.categoryGrid)
        searchGrid = findViewById(R.id.searchGrid)
        noResults = findViewById(R.id.noResults)

        dragLayer = findViewById(R.id.dragLayer)
        dragGhost = findViewById(R.id.dragGhost)
    }

    private fun setupHome() {
        homeAdapter = HomePagerAdapter(pageBinder)
        pager.adapter = homeAdapter
        pager.setCurrentItem(HOME_PAGE, false)
        pager.registerOnPageChangeCallback(pageCallback)

        pager.setPageTransformer { page, position ->
            val d = min(abs(position), 1f)
            page.alpha = 1f - 0.6f * d
            val scale = 1f - 0.08f * d
            page.scaleX = scale
            page.scaleY = scale
        }

        dockAdapter = AppAdapter(config, IconMode.DOCK, ::launch, ::showDockMenu)
        findViewById<RecyclerView>(R.id.dockGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, DOCK_SIZE)
            adapter = dockAdapter
            isNestedScrollingEnabled = false
        }
    }

    private fun setupLibrary() {
        drawer.setBackgroundColor(libraryBgColor())

        categoryAdapter = CategoryAdapter(config, ::openCategory, ::launch, ::showLibraryMenu)
        categoryGrid.layoutManager = GridLayoutManager(this, 2)
        categoryGrid.adapter = categoryAdapter

        searchAdapter = AppAdapter(config, IconMode.DRAWER, ::launch, ::showLibraryMenu)
        searchGrid.layoutManager = GridLayoutManager(this, 4)
        searchGrid.adapter = searchAdapter

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
    }

    private fun setupOverlays() {
        contextMenu = AppContextMenu(findViewById(R.id.menuLayer)) { open ->
            menuOpen = open
            updateBlur()
        }
        widgetSheet = WidgetSheet(findViewById(R.id.sheetLayer)) { open ->
            sheetOpen = open
            updateBlur()
        }
        folderPopup = FolderPopup(
            findViewById(R.id.folderLayer), config, ::launch, ::onFolderAppLongClick
        ) { open ->
            folderOpen = open
            if (open) showBackdrop() else hideBackdrop()
            if (!open) onFolderClosed()
            updateBlur()
        }
        launchAnimator = LaunchAnimator(root, findViewById(R.id.launchOverlay)) { t -> applyLaunchDepth(t) }
    }

    private fun setupEditor() {
        findViewById<View>(R.id.doneBtn).setOnClickListener { exitEditMode() }
        findViewById<View>(R.id.plusBtn).setOnClickListener { showWidgetPicker() }
        findViewById<View>(R.id.tileWallpaper).setOnClickListener { pickWallpaper() }
        findViewById<View>(R.id.tileWidgets).setOnClickListener { showWidgetPicker() }

        chipLabels.setOnClickListener {
            config.showLabels = !config.showLabels
            afterStyleChange()
        }
        chipHeader.setOnClickListener {
            config.showHeader = !config.showHeader
            afterStyleChange()
        }
        chipText.setOnClickListener {
            config.darkText = !config.darkText
            afterStyleChange()
        }
        chipSize.setOnClickListener {
            config.iconSizeDp = when (config.iconSizeDp) {
                40 -> 48
                48 -> 52
                else -> 40
            }
            afterStyleChange()
        }
        chipGrid.setOnClickListener { arrangeAll() }

        chipClockStyle.setOnClickListener {
            changeClock { it.clockStyle = (it.clockStyle + 1) % ClockWidgetView.STYLE_COUNT }
        }
        chipClockFont.setOnClickListener {
            changeClock { it.clockFont = (it.clockFont + 1) % ClockWidgetView.FONT_FAMILIES.size }
        }
        chipClockColor.setOnClickListener {
            changeClock { it.clockColor = (it.clockColor + 1) % ClockWidgetView.COLORS.size }
        }

        chipSizeNormal.setOnClickListener { setSelectedSize(1f) }
        chipSizeLarge.setOnClickListener { setSelectedSize(2f) }
        chipDim.setOnClickListener {
            config.dimLevel = (config.dimLevel + 1) % 4
            afterStyleChange()
        }
        chipDock.setOnClickListener {
            config.showDock = !config.showDock
            afterStyleChange()
        }
        chipDots.setOnClickListener {
            config.showDots = !config.showDots
            afterStyleChange()
        }
        chipLabelSize.setOnClickListener {
            config.labelSize = (config.labelSize + 1) % 3
            afterStyleChange()
        }
        chipHaptics.setOnClickListener {
            config.haptics = !config.haptics
            afterStyleChange()
        }
        chipBlur.setOnClickListener {
            config.blurLevel = (config.blurLevel + 1) % 3
            afterStyleChange()
            refreshWallpaperLayers(true)
        }
        undoBar.setOnClickListener { undoRemoval() }
        updateChips()
    }

    private fun setupGestures() {
        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                if (abs(vy) < abs(vx) * 1.2f) return false
                val dy = e2.y - e1.y
                if (menuOpen || sheetOpen || folderOpen || launchAnimator.isShowing) return false
                if (libraryOpen) {
                    if (dy > 160 && vy > 800 && search.text.isEmpty() &&
                        !categoryGrid.canScrollVertically(-1)
                    ) {
                        closeDrawer()
                        return true
                    }
                } else if (!editMode && dy < -160 && vy < -600) {
                    openDrawer()
                    return true
                }
                return false
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PENDING_WIDGET, pendingWidgetId)
    }

    override fun onStart() {
        super.onStart()
        refreshWallpaperLayers()
        val sticky = registerSystemReceiver(
            batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        batteryReceiverRegistered = true
        if (sticky != null) updateBattery(sticky)
        try { widgetHost.startListening() } catch (e: Exception) { /* ignore */ }
    }

    override fun onResume() {
        super.onResume()
        if (launchAnimator.isShowing) launchAnimator.close()
    }

    override fun onStop() {
        super.onStop()
        commitPendingRemoval()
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
        blurAnimator?.cancel()
        launchAnimator.cancel()
        contextMenu.release()
        widgetSheet.release()
        folderPopup.release()
        dragGhost.animate().cancel()
        drawer.animate().cancel()
        home.animate().cancel()
        dock.animate().cancel()
        pager.animate().cancel()
        editTopBar.animate().cancel()
        editPanel.animate().cancel()
        for (view in widgetViews.values) (view.parent as? ViewGroup)?.removeView(view)
        widgetViews.clear()
        pager.unregisterOnPageChangeCallback(pageCallback)
        pager.adapter = null
        if (packageReceiverRegistered) {
            unregisterReceiver(packageReceiver)
            packageReceiverRegistered = false
        }
    }

    // ================= "Домой", "Назад", касания =================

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
        contextMenu.hide()
        widgetSheet.hide()
        folderPopup.hide()
        exitEditMode()
        if (libraryOpen) closeDrawer()
        if (launchAnimator.isShowing) launchAnimator.close()
        pager.setCurrentItem(HOME_PAGE, hasWindowFocus())
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            contextMenu.isShowing -> contextMenu.hide()
            widgetSheet.isShowing -> widgetSheet.hide()
            folderPopup.isShowing -> folderPopup.hide()
            editMode -> exitEditMode()
            libraryOpen -> closeDrawer()
            pager.currentItem != HOME_PAGE -> pager.setCurrentItem(HOME_PAGE, true)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (editMode && !menuOpen && !sheetOpen && !folderOpen && !libraryOpen &&
            !launchAnimator.isShowing
        ) {
            if (handleEditTouch(ev)) return true
        }
        gestures.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                mainHandler.removeCallbacks(editRunnable)
                if (!editMode && !libraryOpen) mainHandler.postDelayed(editRunnable, EDIT_HOLD_MS)
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop) {
                    mainHandler.removeCallbacks(editRunnable)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                mainHandler.removeCallbacks(editRunnable)
        }
        return super.dispatchTouchEvent(ev)
    }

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
                    finishAddWidget(id)
                }
            }
            REQ_WALLPAPER -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) applyWallpaper(uri)
            }
        }
    }

    // ================= Загрузка приложений =================

    private fun loadApps() {
        if (executor.isShutdown) return
        executor.execute {
            val apps = queryApps()
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                allApps = apps
                appMap = apps.associateBy { it.component }
                buildCategories()
                onAppsLoaded()
            }
        }
    }

    private fun queryApps(): List<AppInfo> {
        val pm = packageManager
        val res = applicationContext.resources
        val result = ArrayList<AppInfo>()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in queryIntent(launcherIntent, 0)) {
            val info = ri.activityInfo ?: continue
            if (info.packageName == packageName) continue
            val component = ComponentName(info.packageName, info.name)
            val cached = iconCache[component]
            if (cached != null) {
                result.add(cached)
                continue
            }
            try {
                val bitmap = IconFactory.render(ri.loadIcon(pm))
                val app = AppInfo(
                    label = ri.loadLabel(pm).toString(),
                    component = component,
                    icon = BitmapDrawable(res, bitmap),
                    category = AppCategory.of(info.applicationInfo),
                    color = IconFactory.averageColor(bitmap)
                )
                iconCache[component] = app
                result.add(app)
            } catch (e: Exception) {
                // Одно сломанное приложение не должно ронять лаунчер
            }
        }
        return result.sortedBy { it.label.lowercase() }
    }

    // На Android 13+ (API 33) старые методы с int-флагами устарели
    @Suppress("DEPRECATION")
    private fun queryIntent(intent: Intent, flags: Int): List<ResolveInfo> {
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                packageManager.queryIntentActivities(
                    intent, PackageManager.ResolveInfoFlags.of(flags.toLong())
                )
            } else {
                packageManager.queryIntentActivities(intent, flags)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun firstAppFor(intent: Intent, defaultOnly: Boolean): AppInfo? {
        val flags = if (defaultOnly) PackageManager.MATCH_DEFAULT_ONLY else 0
        for (ri in queryIntent(intent, flags)) {
            val pkg = ri.activityInfo?.packageName ?: continue
            val app = allApps.firstOrNull { it.component.packageName == pkg }
            if (app != null) return app
        }
        return null
    }

    private fun registerSystemReceiver(receiver: BroadcastReceiver, filter: IntentFilter): Intent? {
        return if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun appByFlat(flat: String): AppInfo? {
        val component = ComponentName.unflattenFromString(flat) ?: return null
        return appMap[component]
    }

    private fun onAppsLoaded() {
        if (allApps.isEmpty()) {
            refresh()
            return
        }
        if (pager.width == 0 && loadRetries < 5) {
            // Экран ещё не измерен — ждём первой раскладки, чтобы знать размер страницы
            loadRetries++
            pager.post { onAppsLoaded() }
            return
        }
        migrateLegacyItems()
        if (!store.hasData()) {
            if (prefs.contains(KEY_DOCK)) migrateFromV4() else pinDefaults()
            return
        }
        var changed = store.prune(allApps.map { it.component.flattenToString() }.toSet())
        if (pruneStaleWidgets()) changed = true
        applyMetricsAll()
        if (changed) store.save()
        refresh()
    }

    private fun pruneStaleWidgets(): Boolean {
        var changed = false
        val iterator = store.items.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item.type != ItemType.WIDGET) continue
            val info = try { widgetManager.getAppWidgetInfo(item.widgetId) } catch (e: Exception) { null }
            if (info == null) {
                try { widgetHost.deleteAppWidgetId(item.widgetId) } catch (e: Exception) { /* ignore */ }
                widgetViews.remove(item.widgetId)
                iterator.remove()
                changed = true
            }
        }
        return changed
    }

    // ================= Док (список) =================

    private fun readList(key: String): List<ComponentName> =
        prefs.getString(key, "").orEmpty()
            .split(";")
            .mapNotNull { ComponentName.unflattenFromString(it) }

    private fun saveList(key: String, list: List<ComponentName>) {
        prefs.edit().putString(key, list.joinToString(";") { it.flattenToString() }).apply()
    }

    private fun writeList(key: String, list: List<ComponentName>) {
        saveList(key, list)
        refresh()
    }

    private fun resolve(list: List<ComponentName>): List<AppInfo> =
        list.mapNotNull { c -> appMap[c] }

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

    // ================= Первый запуск и перенос данных =================

    private fun addAppItem(flat: String): Boolean {
        if (store.items.any { it.type == ItemType.APP && it.component == flat }) return false
        val (pw, ph) = pageSizeDp()
        val item = HomeItem(store.newId(), ItemType.APP, 0)
        item.component = flat
        applyMetrics(item)
        val spot = store.findFree(item.w, item.h, 0, pw, ph)
        item.page = spot.first
        item.x = spot.second
        item.y = spot.third
        store.items.add(item)
        return true
    }

    private fun pinDefaults() {
        val dockApps = ArrayList<AppInfo>()
        val dockIntents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        for (intent in dockIntents) {
            val app = firstAppFor(intent, true)
            if (app != null && dockApps.none { it.component == app.component } &&
                dockApps.size < DOCK_SIZE
            ) dockApps.add(app)
        }

        val desk = ArrayList<AppInfo>()
        fun addDesk(app: AppInfo?) {
            if (app != null &&
                dockApps.none { it.component == app.component } &&
                desk.none { it.component == app.component }
            ) desk.add(app)
        }

        val categories = listOf(
            Intent.CATEGORY_APP_GALLERY, Intent.CATEGORY_APP_CALENDAR, Intent.CATEGORY_APP_MAPS,
            Intent.CATEGORY_APP_EMAIL, Intent.CATEGORY_APP_CALCULATOR,
            Intent.CATEGORY_APP_CONTACTS, Intent.CATEGORY_APP_MUSIC
        )
        for (category in categories) {
            addDesk(firstAppFor(Intent(Intent.ACTION_MAIN).addCategory(category), false))
        }
        addDesk(firstAppFor(Intent(Settings.ACTION_SETTINGS), true))
        addDesk(firstAppFor(Intent(AlarmClock.ACTION_SHOW_ALARMS), true))
        for (pkg in listOf("com.android.vending", "com.google.android.youtube", "com.android.chrome")) {
            addDesk(allApps.firstOrNull { it.component.packageName == pkg })
        }
        if (desk.size < 4) {
            for (app in allApps) {
                if (desk.size >= 8) break
                addDesk(app)
            }
        }
        for (app in desk) addAppItem(app.component.flattenToString())
        val (arrangeW, arrangeH) = pageSizeDp()
        store.arrange(arrangeW, arrangeH)
        store.save()
        writeList(KEY_DOCK, dockApps.map { it.component })
    }

    // Данные из прошлой версии (v4): список значков и виджетов
    private fun migrateFromV4() {
        for (c in readList(KEY_PINNED)) addAppItem(c.flattenToString())
        val (pw, ph) = pageSizeDp()
        for (id in readWidgetIds()) {
            val info: AppWidgetProviderInfo? =
                try { widgetManager.getAppWidgetInfo(id) } catch (e: Exception) { null }
            if (info == null) continue
            val item = HomeItem(store.newId(), ItemType.WIDGET, 0)
            item.widgetId = id
            item.w = min(pw - 20f, 170f)
            item.h = 130f
            val spot = store.findFree(item.w, item.h, 0, pw, ph)
            item.page = spot.first
            item.x = spot.second
            item.y = spot.third
            store.items.add(item)
        }
        store.arrange(pw, ph)
        store.save()
        refresh()
    }

    private fun readWidgetIds(): List<Int> =
        prefs.getString(KEY_WIDGETS, "").orEmpty().split(",").mapNotNull { it.toIntOrNull() }

    // ================= Рабочий стол =================

    private fun currentPageView(): HomePageView? = homeAdapter.pageView(pager.currentItem)

    private fun refresh(force: Boolean = false) {
        dockAdapter.submit(resolve(readList(KEY_DOCK)), force)
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
        applyFilter(force)
    }

    private fun bindHomePage(page: Int, view: HomePageView) {
        val frames = ArrayList<ItemFrame>()
        for (item in store.itemsOn(page)) {
            val frame = buildFrame(item)
            if (frame != null) frames.add(frame)
        }
        view.setFrames(frames)
        view.setDrop(null, 0)
        view.selectedItem = if (editMode) selectedItem else null
    }

    private fun buildFrame(item: HomeItem): ItemFrame? {
        val frame = ItemFrame(this, item)
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        when (item.type) {
            ItemType.APP, ItemType.FOLDER -> {
                if (!buildIconContent(frame, item, params)) return null
            }
            ItemType.WIDGET -> {
                val info = try { widgetManager.getAppWidgetInfo(item.widgetId) } catch (e: Exception) { null }
                if (info == null) return null
                val view = widgetViews.getOrPut(item.widgetId) { createWidgetView(item.widgetId, info) }
                (view.parent as? ViewGroup)?.removeView(view)
                val holder = FrameLayout(this)
                holder.clipToOutline = true
                holder.outlineProvider = roundedOutline(22)
                holder.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                frame.setContent(holder, params)
            }
            ItemType.CLOCK -> {
                val clock = ClockWidgetView(this)
                clock.configure(item.clockStyle, item.clockFont, item.clockColor)
                frame.setContent(clock, params)
            }
        }
        frame.setEditing(editMode, item.type == ItemType.WIDGET || item.type == ItemType.CLOCK)
        return frame
    }

    private fun buildIconContent(
        frame: ItemFrame, item: HomeItem, params: FrameLayout.LayoutParams
    ): Boolean {
        val content = layoutInflater.inflate(R.layout.item_home, frame, false)
        val icon = content.findViewById<ImageView>(R.id.icon)
        val folderIcon = content.findViewById<FolderIconView>(R.id.folderIcon)
        val iconHolder = content.findViewById<View>(R.id.iconHolder)
        val label = content.findViewById<TextView>(R.id.label)

        // Размер иконки берётся из настроек и масштаба объекта; сетки нет
        val px = (config.iconSizeDp * item.scale * resources.displayMetrics.density).toInt()

        if (item.type == ItemType.APP) {
            val app = appByFlat(item.component) ?: return false
            icon.setImageDrawable(app.icon)
            label.text = app.label
            setSquare(icon, px)
            content.setOnClickListener { launch(app, icon) }
            content.setOnLongClickListener {
                showHomeAppMenu(item, app, icon)
                true
            }
        } else {
            val apps = item.apps.mapNotNull { appByFlat(it) }
            icon.visibility = View.GONE
            folderIcon.visibility = View.VISIBLE
            folderIcon.setApps(apps)
            label.text = item.title
            setSquare(folderIcon, px)
            content.setOnClickListener { showHomeFolder(item, folderIcon) }
            content.setOnLongClickListener {
                showFolderMenu(item, folderIcon)
                true
            }
        }
        label.visibility = if (config.showLabels) View.VISIBLE else View.GONE
        label.setTextColor(config.textColor)
        label.textSize = 10f + config.labelSize
        PressEffect.attach(content)
        frame.badgeAnchor = iconHolder
        frame.setContent(content, params)
        return true
    }

    private fun setSquare(view: View, px: Int) {
        val lp = view.layoutParams
        lp.width = px
        lp.height = px
        view.layoutParams = lp
    }

    private fun roundedOutline(radiusDp: Int) = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, dp(radiusDp))
        }
    }

    private fun updateDots(current: Int) {
        val count = homeAdapter.itemCount
        if (!config.showDots) {
            dotsBar.visibility = View.GONE
            return
        }
        if (count <= 1) {
            dotsBar.removeAllViews()
            dotsBar.visibility = View.INVISIBLE
            return
        }
        dotsBar.visibility = View.VISIBLE
        if (dotsBar.childCount != count) {
            dotsBar.removeAllViews()
            val size = dp(7).toInt()
            val margin = dp(4).toInt()
            for (i in 0 until count) {
                val dot = View(this)
                dot.setBackgroundResource(R.drawable.bg_dot)
                val params = LinearLayout.LayoutParams(size, size)
                params.setMargins(margin, 0, margin, 0)
                dotsBar.addView(dot, params)
            }
        }
        for (i in 0 until count) {
            dotsBar.getChildAt(i).animate()
                .alpha(if (i == current) 1f else 0.35f)
                .setDuration(150)
                .start()
        }
    }

    private fun updateHint(page: Int) {
        emptyHint.visibility =
            if (store.items.isEmpty() && page == HOME_PAGE && !editMode) View.VISIBLE else View.GONE
    }

    private fun addToDesktop(app: AppInfo) {
        if (!addAppItem(app.component.flattenToString())) {
            toast(R.string.already_added)
            return
        }
        store.save()
        homeAdapter.notifyDataSetChanged()
        updateHint(pager.currentItem)
        toast(R.string.added_to_home)
    }

    private fun removeItem(item: HomeItem) {
        commitPendingRemoval()
        store.items.remove(item)
        pendingRemoval = item
        if (selectedItem === item) selectItem(null)
        store.save()
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
        showUndo()
    }

    /** Окончательно удаляет объект (для виджета — освобождает его в системе). */
    private fun commitPendingRemoval() {
        val item = pendingRemoval ?: return
        pendingRemoval = null
        mainHandler.removeCallbacks(undoRunnable)
        hideUndoNow()
        if (item.type == ItemType.WIDGET) {
            widgetViews.remove(item.widgetId)?.let { (it.parent as? ViewGroup)?.removeView(it) }
            try { widgetHost.deleteAppWidgetId(item.widgetId) } catch (e: Exception) { /* ignore */ }
        }
    }

    private fun undoRemoval() {
        val item = pendingRemoval ?: return
        pendingRemoval = null
        mainHandler.removeCallbacks(undoRunnable)
        hideUndoNow()
        val (pw, ph) = pageSizeDp()
        if (!store.isFree(item.page, item.x, item.y, item.w, item.h, null)) {
            val spot = store.findFreeNear(item.page, item.x, item.y, item.w, item.h, null, pw, ph)
            if (spot != null) {
                item.x = spot.x
                item.y = spot.y
            } else {
                val free = store.findFree(item.w, item.h, item.page, pw, ph)
                item.page = free.first
                item.x = free.second
                item.y = free.third
            }
        }
        store.items.add(item)
        store.save()
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
    }

    private fun showUndo() {
        val lp = undoBar.layoutParams as FrameLayout.LayoutParams
        lp.bottomMargin =
            if (editMode) editPanel.height + dp(36).toInt() else dock.height + dp(64).toInt()
        undoBar.layoutParams = lp
        undoBar.animate().cancel()
        undoBar.alpha = 0f
        undoBar.visibility = View.VISIBLE
        undoBar.animate().alpha(1f).setDuration(180).start()
        mainHandler.removeCallbacks(undoRunnable)
        mainHandler.postDelayed(undoRunnable, 5000)
    }

    private fun hideUndoNow() {
        undoBar.animate().cancel()
        undoBar.visibility = View.GONE
    }

    private fun mergeItems(target: HomeItem, dragged: HomeItem) {
        if (target.type == ItemType.FOLDER) {
            target.apps.add(dragged.component)
            store.items.remove(dragged)
        } else {
            val folder = HomeItem(store.newId(), ItemType.FOLDER, target.page, target.x, target.y)
            folder.scale = target.scale
            folder.title = getString(R.string.folder_default)
            folder.apps.add(target.component)
            folder.apps.add(dragged.component)
            applyMetrics(folder)
            folder.x = target.x + (target.w - folder.w) / 2f
            folder.y = target.y + (target.h - folder.h) / 2f
            store.items.remove(target)
            store.items.remove(dragged)
            store.items.add(folder)
        }
    }

    /** Новый объект на ближайшем свободном месте текущей страницы (размеры в dp). */
    private fun placeNewItem(type: ItemType, wDp: Float, hDp: Float, init: (HomeItem) -> Unit): HomeItem {
        val (pw, ph) = pageSizeDp()
        val w = min(wDp, pw)
        val h = min(hDp, ph)
        val spot = store.findFree(w, h, pager.currentItem, pw, ph)
        val item = HomeItem(store.newId(), type, spot.first, spot.second, spot.third, w, h)
        init(item)
        store.items.add(item)
        store.save()
        homeAdapter.notifyDataSetChanged()
        pager.setCurrentItem(min(item.page, homeAdapter.itemCount - 1), true)
        updateHint(item.page)
        if (editMode) selectItem(item)
        return item
    }

    // ================= Папки =================

    private fun rectOnRoot(v: View): RectF {
        val r = IntArray(2)
        root.getLocationOnScreen(r)
        val l = IntArray(2)
        v.getLocationOnScreen(l)
        val x = (l[0] - r[0]).toFloat()
        val y = (l[1] - r[1]).toFloat()
        return RectF(x, y, x + v.width, y + v.height)
    }

    private fun showHomeFolder(item: HomeItem, anchor: View) {
        val apps = item.apps.mapNotNull { appByFlat(it) }
        openHomeFolder = item
        folderPopup.show(item.title, apps, rectOnRoot(anchor), true) { title ->
            item.title = title
            store.save()
        }
    }

    private fun openCategory(item: CategoryItem, anchor: View) {
        hideKeyboard()
        openHomeFolder = null
        folderPopup.show(item.title, item.apps, rectOnRoot(anchor), false, null)
    }

    private fun onFolderClosed() {
        val closed = openHomeFolder
        openHomeFolder = null
        if (closed != null) homeAdapter.notifyDataSetChanged()
    }

    private fun onFolderAppLongClick(app: AppInfo, anchor: View) {
        val folder = openHomeFolder
        if (folder == null) {
            showLibraryMenu(app, anchor)
            return
        }
        openMenu(
            app.icon, anchor,
            listOf(
                MenuAction(getString(R.string.remove_from_folder), R.drawable.ic_remove) {
                    removeFromFolder(folder, app)
                },
                infoAction(app),
                uninstallAction(app)
            )
        )
    }

    private fun removeFromFolder(folder: HomeItem, app: AppInfo) {
        val flat = app.component.flattenToString()
        folder.apps.remove(flat)
        addAppItem(flat)
        if (folder.apps.size <= 1) {
            val last = folder.apps.firstOrNull()
            store.items.remove(folder)
            if (last != null) {
                val single = HomeItem(store.newId(), ItemType.APP, folder.page, folder.x, folder.y)
                single.component = last
                applyMetrics(single)
                single.x = folder.x + (folder.w - single.w) / 2f
                single.y = folder.y + (folder.h - single.h) / 2f
                store.items.add(single)
            }
            folderPopup.hide()
        } else {
            folderPopup.update(folder.apps.mapNotNull { appByFlat(it) })
        }
        store.save()
        homeAdapter.notifyDataSetChanged()
    }

    // ================= Библиотека приложений =================

    private fun buildCategories() {
        val groups = allApps.groupBy { it.category }
        val items = AppCategory.values().mapNotNull { category ->
            val apps = groups[category] ?: return@mapNotNull null
            CategoryItem(category, getString(category.titleRes), apps)
        }
        categoryAdapter.submit(items)
    }

    private fun applyFilter(force: Boolean = false) {
        val q = search.text.toString().trim().lowercase()
        if (q.isEmpty()) {
            categoryGrid.visibility = View.VISIBLE
            searchGrid.visibility = View.GONE
            noResults.visibility = View.GONE
            return
        }
        if (folderPopup.isShowing && openHomeFolder == null) folderPopup.hide()
        val results = allApps.filter { it.label.lowercase().contains(q) }
        searchAdapter.submit(results, force)
        categoryGrid.visibility = View.GONE
        searchGrid.visibility = if (results.isEmpty()) View.GONE else View.VISIBLE
        noResults.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openDrawer() {
        if (libraryOpen || editMode) return
        libraryOpen = true
        search.setText("")
        drawer.animate().cancel()
        home.animate().cancel()
        drawer.alpha = 0f
        drawer.scaleX = 1.06f
        drawer.scaleY = 1.06f
        drawer.visibility = View.VISIBLE
        home.animate().scaleX(0.9f).scaleY(0.9f).alpha(0f).setDuration(320)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        drawer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        haptic(home, HapticFeedbackConstants.CLOCK_TICK)
        updateBlur()
    }

    private fun closeDrawer() {
        if (!libraryOpen) return
        libraryOpen = false
        hideKeyboard()
        if (folderPopup.isShowing && openHomeFolder == null) folderPopup.hide()
        drawer.animate().cancel()
        home.animate().cancel()
        home.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        drawer.animate().alpha(0f).scaleX(1.06f).scaleY(1.06f).setDuration(220)
            .withEndAction {
                if (!libraryOpen) {
                    drawer.visibility = View.GONE
                    drawer.scaleX = 1f
                    drawer.scaleY = 1f
                }
            }
            .start()
        updateBlur()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(search.windowToken, 0)
    }

    // ================= Размытие фона (стекло) =================

    private fun updateBlur() {
        val overlays = libraryOpen || folderOpen || menuOpen || sheetOpen
        if (wallpaperReady) {
            wallpaperBlur.animate().cancel()
            wallpaperBlur.animate().alpha(if (overlays) 1f else 0f).setDuration(260).start()
        }
        if (!blurSupported) return
        val target = when {
            libraryOpen -> 48
            menuOpen || sheetOpen || folderOpen || editMode -> 26
            else -> 0
        }
        // Если есть своя копия обоев, системное размытие окна не нужно
        val px = if (wallpaperReady) 0 else dp(target).toInt()
        if (px == currentBlur) return
        blurAnimator?.cancel()
        val animator = ValueAnimator.ofInt(currentBlur, px)
        animator.duration = 280
        animator.addUpdateListener {
            currentBlur = it.animatedValue as Int
            if (Build.VERSION.SDK_INT >= 31) window.setBackgroundBlurRadius(currentBlur)
        }
        blurAnimator = animator
        animator.start()
    }

    // ================= Запуск приложений =================

    private fun launch(app: AppInfo, source: View) {
        if (launchAnimator.isShowing) return
        hideKeyboard()
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        // Окно вылетает из иконки и разворачивается на весь экран; приложение стартует в конце
        launchAnimator.open(app, app.icon, null, 0.2237f, source) {
            try {
                val options = ActivityOptions.makeCustomAnimation(
                    this, R.anim.app_open_enter, R.anim.app_open_exit
                )
                startActivity(intent, options.toBundle())
            } catch (e: Exception) {
                toast(R.string.cannot_open)
                launchAnimator.close()
            }
        }
    }

    private fun startActivitySafe(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast(R.string.cannot_open)
        }
    }

    // ================= Меню (как на iPhone) =================

    private fun infoAction(app: AppInfo) =
        MenuAction(getString(R.string.app_info), R.drawable.ic_info) {
            startActivitySafe(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${app.component.packageName}")
                )
            )
        }

    private fun uninstallAction(app: AppInfo) =
        MenuAction(getString(R.string.uninstall), R.drawable.ic_delete, true) {
            startActivitySafe(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.component.packageName}"))
            )
        }

    private fun openMenu(drawable: Drawable, anchor: View, actions: List<MenuAction>) {
        haptic(anchor, HapticFeedbackConstants.LONG_PRESS)
        contextMenu.show(drawable, anchor, actions)
    }

    private fun showHomeAppMenu(item: HomeItem, app: AppInfo, anchor: View) = openMenu(
        app.icon, anchor,
        listOf(
            MenuAction(getString(R.string.remove_from_home), R.drawable.ic_remove) {
                removeItem(item)
            },
            MenuAction(getString(R.string.edit_home), R.drawable.ic_edit) { enterEditMode() },
            infoAction(app),
            uninstallAction(app)
        )
    )

    private fun showFolderMenu(item: HomeItem, anchor: View) = openMenu(
        snapshotDrawable(anchor), anchor,
        listOf(
            MenuAction(getString(R.string.edit_home), R.drawable.ic_edit) { enterEditMode() },
            MenuAction(getString(R.string.delete_folder), R.drawable.ic_delete, true) {
                removeItem(item)
            }
        )
    )

    private fun showDockMenu(app: AppInfo, anchor: View) = openMenu(
        app.icon, anchor,
        listOf(
            MenuAction(getString(R.string.remove_from_dock), R.drawable.ic_remove) {
                writeList(KEY_DOCK, readList(KEY_DOCK) - app.component)
            },
            MenuAction(getString(R.string.edit_home), R.drawable.ic_edit) { enterEditMode() },
            infoAction(app),
            uninstallAction(app)
        )
    )

    private fun showLibraryMenu(app: AppInfo, anchor: View) = openMenu(
        app.icon, anchor,
        listOf(
            MenuAction(getString(R.string.add_to_home), R.drawable.ic_add) { addToDesktop(app) },
            MenuAction(getString(R.string.add_to_dock), R.drawable.ic_add) { addToDock(app) },
            infoAction(app),
            uninstallAction(app)
        )
    )

    private fun snapshot(view: View): Bitmap? {
        if (view.width <= 0 || view.height <= 0) return null
        return try {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    private fun snapshotDrawable(view: View): Drawable {
        val bitmap = snapshot(view)
        return if (bitmap != null) BitmapDrawable(resources, bitmap) else ColorDrawable(0x33FFFFFF)
    }

    // ================= Редактор главного экрана =================

    private fun enterEditMode() {
        if (editMode || libraryOpen) return
        editMode = true
        haptic(home, HapticFeedbackConstants.LONG_PRESS)
        if (folderPopup.isShowing) folderPopup.hide()
        selectedItem = null
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
        updateChips()
        updateClockRow()

        editTopBar.animate().cancel()
        editTopBar.alpha = 0f
        editTopBar.visibility = View.VISIBLE
        editTopBar.animate().alpha(1f).setDuration(220).start()

        editPanel.animate().cancel()
        editPanel.alpha = 0f
        editPanel.translationY = dp(220)
        editPanel.visibility = View.VISIBLE
        editPanel.animate().alpha(1f).translationY(0f).setDuration(340)
            .setInterpolator(DecelerateInterpolator(2f)).start()

        dock.animate().cancel()
        dock.animate().alpha(0f).translationY(dp(24)).setDuration(220).start()
        pager.animate().cancel()
        pager.animate().scaleX(0.94f).scaleY(0.94f).translationY(-dp(8)).setDuration(260).start()
        updateBlur()
    }

    private fun exitEditMode() {
        if (!editMode) return
        if (touch == Touch.DRAG) endDrag(true)
        touch = Touch.NONE
        editMode = false
        selectedItem = null
        store.compact()
        store.save()
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
        updateClockRow()

        editTopBar.animate().cancel()
        editTopBar.animate().alpha(0f).setDuration(160)
            .withEndAction { if (!editMode) editTopBar.visibility = View.GONE }
            .start()
        editPanel.animate().cancel()
        editPanel.animate().alpha(0f).translationY(dp(220)).setDuration(240)
            .withEndAction { if (!editMode) editPanel.visibility = View.GONE }
            .start()
        dock.animate().cancel()
        dock.animate().alpha(1f).translationY(0f).setDuration(240).start()
        pager.animate().cancel()
        pager.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(240).start()
        updateBlur()
    }

    private fun selectItem(item: HomeItem?) {
        selectedItem = item
        for (pv in homeAdapter.allPageViews()) pv.selectedItem = null
        if (item != null) homeAdapter.pageView(item.page)?.selectedItem = item
        updateClockRow()
    }

    private fun onEditTap(item: HomeItem) {
        if (touchBadgeHit) {
            removeItem(item)
            return
        }
        if (selectedItem === item) {
            if (item.type == ItemType.FOLDER) {
                val frame = currentPageView()?.frameOf(item)
                val anchor: View? = frame?.badgeAnchor ?: frame
                if (anchor != null) showHomeFolder(item, anchor)
            }
        } else {
            selectItem(item)
        }
    }

    private fun afterStyleChange() {
        // Размеры объектов зависят от настроек: пересчитываем и разводим наложившиеся
        applyMetricsAll()
        val (pw, ph) = pageSizeDp()
        store.fixOverlaps(pw, ph)
        store.save()
        prepareLayoutAnimation()
        applyColors()
        updateChips()
        refresh(true)
    }

    private fun applyColors() {
        val color = config.textColor
        clockView.setTextColor(color)
        dateView.setTextColor(color)
        emptyHint.setTextColor(color)
        header.visibility = if (config.showHeader) View.VISIBLE else View.GONE
        dock.visibility = if (config.showDock) View.VISIBLE else View.GONE
        dimView.alpha = config.dimLevel * 0.15f
    }

    private fun onOff(value: Boolean) = getString(if (value) R.string.on else R.string.off)

    private fun sizeName() = getString(
        when (config.iconSizeDp) {
            40 -> R.string.size_small
            52 -> R.string.size_large
            else -> R.string.size_medium
        }
    )

    private fun updateChips() {
        chipLabels.text = getString(R.string.chip_labels, onOff(config.showLabels))
        chipHeader.text = getString(R.string.chip_header, onOff(config.showHeader))
        chipText.text = getString(
            R.string.chip_text,
            getString(if (config.darkText) R.string.color_dark else R.string.color_white)
        )
        chipSize.text = getString(R.string.chip_size, sizeName())
        chipGrid.text = getString(R.string.arrange)
        val dims = resources.getStringArray(R.array.dim_levels)
        chipDim.text = getString(R.string.chip_dim, dims[config.dimLevel % dims.size])
        chipDock.text = getString(R.string.chip_dock, onOff(config.showDock))
        chipDots.text = getString(R.string.chip_dots, onOff(config.showDots))
        val labelSizes = resources.getStringArray(R.array.label_sizes)
        chipLabelSize.text = getString(R.string.chip_label_size, labelSizes[config.labelSize % labelSizes.size])
        chipHaptics.text = getString(R.string.chip_haptics, onOff(config.haptics))
        val blurs = resources.getStringArray(R.array.blur_levels)
        chipBlur.text = getString(R.string.chip_blur, blurs[config.blurLevel % blurs.size])
    }

    private fun selectedClock(): HomeItem? = selectedItem?.takeIf { it.type == ItemType.CLOCK }

    private fun updateClockRow() {
        updateSizeRow()
        val clock = if (editMode) selectedClock() else null
        if (clock == null) {
            clockRow.visibility = View.GONE
            return
        }
        clockRow.visibility = View.VISIBLE
        val styles = resources.getStringArray(R.array.clock_styles)
        val fonts = resources.getStringArray(R.array.clock_fonts)
        val colors = resources.getStringArray(R.array.clock_colors)
        chipClockStyle.text = getString(R.string.chip_clock_style, styles[clock.clockStyle % styles.size])
        chipClockFont.text = getString(R.string.chip_clock_font, fonts[clock.clockFont % fonts.size])
        chipClockColor.text = getString(R.string.chip_clock_color, colors[clock.clockColor % colors.size])
    }

    private fun changeClock(change: (HomeItem) -> Unit) {
        val clock = selectedClock() ?: return
        change(clock)
        store.save()
        homeAdapter.notifyItemChanged(clock.page)
        updateClockRow()
    }

    // ================= Перетаскивание и изменение размера =================

    private fun hits(v: View, x: Float, y: Float): Boolean {
        if (v.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return x >= loc[0] && x <= loc[0] + v.width && y >= loc[1] && y <= loc[1] + v.height
    }

    private fun hitsBadge(frame: ItemFrame, x: Float, y: Float): Boolean {
        val badge = frame.badge
        if (badge.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        badge.getLocationOnScreen(loc)
        val cx = loc[0] + badge.width / 2f
        val cy = loc[1] + badge.height / 2f
        val r = dp(13)
        return abs(x - cx) <= r && abs(y - cy) <= r
    }

    /** Переводит экранные координаты в координаты страницы (с учётом масштаба в режиме редактирования). */
    private fun toPage(page: HomePageView, rawX: Float, rawY: Float): PointF {
        val loc = IntArray(2)
        page.getLocationOnScreen(loc)
        val s = pager.scaleX
        return PointF((rawX - loc[0]) / s, (rawY - loc[1]) / s)
    }

    private fun handleEditTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touch = Touch.NONE
                if (hits(editPanel, ev.rawX, ev.rawY) || hits(editTopBar, ev.rawX, ev.rawY)) return false
                val page = currentPageView() ?: return false
                val p = toPage(page, ev.rawX, ev.rawY)
                downRawX = ev.rawX
                downRawY = ev.rawY
                lastRawX = ev.rawX
                lastRawY = ev.rawY

                // Угловые маркеры выбранного объекта — изменение размера
                val selected = selectedItem
                if (selected != null) {
                    val corner = page.cornerAt(p.x, p.y)
                    if (corner >= 0) {
                        touch = Touch.RESIZE
                        touchItem = selected
                        resizeCorner = corner
                        return true
                    }
                }
                // Кнопка удаления (выступает за границы объекта)
                for (i in page.childCount - 1 downTo 0) {
                    val f = page.getChildAt(i) as? ItemFrame ?: continue
                    if (hitsBadge(f, ev.rawX, ev.rawY)) {
                        touch = Touch.PENDING
                        touchItem = f.item
                        touchBadgeHit = true
                        return true
                    }
                }
                val frame = page.frameAt(p.x, p.y)
                if (frame != null) {
                    touch = Touch.PENDING
                    touchItem = frame.item
                    touchBadgeHit = false
                    return true
                }
                if (selectedItem != null) selectItem(null)
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                lastRawX = ev.rawX
                lastRawY = ev.rawY
                when (touch) {
                    Touch.PENDING -> {
                        val moved = abs(ev.rawX - downRawX) > touchSlop ||
                            abs(ev.rawY - downRawY) > touchSlop
                        val item = touchItem
                        if (moved && !touchBadgeHit && item != null) startDrag(item, ev.rawX, ev.rawY)
                    }
                    Touch.DRAG -> updateDrag(ev.rawX, ev.rawY)
                    Touch.RESIZE -> updateResize(ev.rawX, ev.rawY)
                    Touch.NONE -> return false
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val current = touch
                touch = Touch.NONE
                val cancelled = ev.actionMasked == MotionEvent.ACTION_CANCEL
                when (current) {
                    Touch.PENDING -> {
                        val item = touchItem
                        if (!cancelled && item != null) onEditTap(item)
                    }
                    Touch.DRAG -> endDrag(cancelled)
                    Touch.RESIZE -> store.save()
                    Touch.NONE -> return false
                }
                return true
            }
        }
        return false
    }

    private fun startDrag(item: HomeItem, rawX: Float, rawY: Float) {
        val page = currentPageView() ?: return
        val frame = page.frameOf(item) ?: return
        val bitmap = snapshot(frame) ?: return
        val loc = IntArray(2)
        frame.getLocationOnScreen(loc)
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val s = pager.scaleX

        dragOrigX = (loc[0] - rootLoc[0]).toFloat()
        dragOrigY = (loc[1] - rootLoc[1]).toFloat()
        dragOffX = rawX - loc[0]
        dragOffY = rawY - loc[1]

        dragGhost.animate().cancel()
        dragGhost.setImageBitmap(bitmap)
        val lp = dragGhost.layoutParams as FrameLayout.LayoutParams
        lp.width = bitmap.width
        lp.height = bitmap.height
        dragGhost.layoutParams = lp
        dragGhost.pivotX = 0f
        dragGhost.pivotY = 0f
        dragGhost.translationX = dragOrigX
        dragGhost.translationY = dragOrigY
        dragGhost.scaleX = s
        dragGhost.scaleY = s
        dragGhost.alpha = 1f
        dragLayer.visibility = View.VISIBLE
        dragGhost.animate().scaleX(s * 1.08f).scaleY(s * 1.08f).setDuration(120).start()

        frame.alpha = 0f
        Jiggle.stop(frame)
        dragItem = item
        dragTarget = null
        selectItem(null)
        touch = Touch.DRAG
        haptic(home, HapticFeedbackConstants.LONG_PRESS)
        updateDrag(rawX, rawY)
    }

    private fun updateDrag(rawX: Float, rawY: Float) {
        val item = dragItem ?: return
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        dragGhost.translationX = rawX - dragOffX - rootLoc[0]
        dragGhost.translationY = rawY - dragOffY - rootLoc[1]

        // У края экрана страницы перелистываются
        val screenW = resources.displayMetrics.widthPixels
        val zone = when {
            rawX < dp(36) -> -1
            rawX > screenW - dp(36) -> 1
            else -> 0
        }
        if (zone != edgeDir) {
            mainHandler.removeCallbacks(edgeRunnable)
            edgeDir = zone
            if (zone != 0) mainHandler.postDelayed(edgeRunnable, 600)
        }

        val target = computeDrop(rawX, rawY, item)
        dragTarget = target
        for (pv in homeAdapter.allPageViews()) pv.setDrop(null, 0)
        val pv = currentPageView() ?: return
        if (target != null) {
            val merge = target.merge
            val rect = if (merge != null) pv.rectOf(merge)
            else pv.rectFor(target.x, target.y, item.w, item.h)
            pv.setDrop(rect, if (merge != null) 1 else if (!target.valid) 2 else if (target.reflow) 3 else 0)
        }
    }

    private fun isLarge(item: HomeItem): Boolean =
        item.type == ItemType.WIDGET || item.type == ItemType.CLOCK || item.scale > 1.01f

    private fun computeDrop(rawX: Float, rawY: Float, item: HomeItem): DropTarget? {
        val pv = currentPageView() ?: return null
        if (pv.width <= 0 || pv.height <= 0) return null
        val page = pager.currentItem
        val d = resources.displayMetrics.density
        val s = pager.scaleX
        val p = toPage(pv, rawX, rawY)
        val pw = pv.width / d
        val ph = pv.height / d

        // Иконку можно бросить на другую иконку или папку — получится папка
        if (item.type == ItemType.APP && !isLarge(item)) {
            val under = store.itemAtPoint(page, p.x / d, p.y / d, item)
            if (under != null && (under.type == ItemType.APP || under.type == ItemType.FOLDER)) {
                val inner = RectF(pv.rectOf(under))
                inner.inset(inner.width() * 0.22f, inner.height() * 0.22f)
                if (inner.contains(p.x, p.y)) return DropTarget(page, under.x, under.y, under, true)
            }
        }

        // Свободное положение: объект встаёт ровно туда, куда его отпустили
        val x = ((p.x - dragOffX / s) / d).coerceIn(0f, max(0f, pw - item.w))
        val y = ((p.y - dragOffY / s) / d).coerceIn(0f, max(0f, ph - item.h))
        if (store.isFree(page, x, y, item.w, item.h, item)) return DropTarget(page, x, y, null, true)
        // Большие объекты сами раздвигают соседей, маленькие встают вплотную рядом
        if (isLarge(item)) return DropTarget(page, x, y, null, true, true)
        val spot = store.findFreeNear(page, x, y, item.w, item.h, item, pw, ph)
        return if (spot != null) DropTarget(page, spot.x, spot.y, null, true)
        else DropTarget(page, x, y, null, false)
    }

    private fun endDrag(cancelled: Boolean) {
        mainHandler.removeCallbacks(edgeRunnable)
        edgeDir = 0
        val item = dragItem
        if (item == null) {
            finishDrag()
            return
        }
        val target = if (cancelled) null else dragTarget
        for (pv in homeAdapter.allPageViews()) pv.setDrop(null, 0)
        val pv = currentPageView()
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val s = pager.scaleX
        val d = resources.displayMetrics.density

        var destX = dragOrigX
        var destY = dragOrigY
        var destScale = s
        var fade = false
        if (target != null && target.valid && pv != null) {
            val pvLoc = IntArray(2)
            pv.getLocationOnScreen(pvLoc)
            val merge = target.merge
            if (merge != null) {
                val rect = pv.rectOf(merge)
                destScale = s * 0.4f
                destX = pvLoc[0] + rect.centerX() * s - rootLoc[0] - dragGhost.width * destScale / 2f
                destY = pvLoc[1] + rect.centerY() * s - rootLoc[1] - dragGhost.height * destScale / 2f
                fade = true
                mergeItems(merge, item)
            } else {
                var placed = true
                if (target.reflow) {
                    prepareLayoutAnimation()
                    placed = store.makeRoom(
                        item, target.page, target.x, target.y, item.w, item.h, pv.width / d, pv.height / d
                    )
                }
                if (placed) {
                    destX = pvLoc[0] + target.x * d * s - rootLoc[0]
                    destY = pvLoc[1] + target.y * d * s - rootLoc[1]
                    item.page = target.page
                    item.x = target.x
                    item.y = target.y
                } else {
                    toast(R.string.no_room)
                }
            }
            store.save()
        }
        dragGhost.animate().cancel()
        dragGhost.animate()
            .translationX(destX).translationY(destY)
            .scaleX(destScale).scaleY(destScale)
            .alpha(if (fade) 0f else 1f)
            .setDuration(180)
            .withEndAction { finishDrag() }
            .start()
    }

    private fun finishDrag() {
        dragLayer.visibility = View.GONE
        dragGhost.setImageDrawable(null)
        dragItem = null
        dragTarget = null
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
    }

    private fun updateResize(rawX: Float, rawY: Float) {
        val item = touchItem ?: return
        val pv = currentPageView() ?: return
        if (pv.width <= 0 || pv.height <= 0) return
        val d = resources.displayMetrics.density
        val p = toPage(pv, rawX, rawY)
        val px = p.x / d
        val py = p.y / d
        val pw = pv.width / d
        val ph = pv.height / d

        val left = item.x
        val top = item.y
        val right = item.x + item.w
        val bottom = item.y + item.h
        var nx = left
        var ny = top
        var nw = item.w
        var nh = item.h
        var nScale = item.scale

        if (item.type == ItemType.APP || item.type == ItemType.FOLDER) {
            // Иконка и папка растягиваются пропорционально за любой угол
            val targetW = (if (resizeCorner == 0 || resizeCorner == 2) right - px else px - left)
                .coerceAtLeast(24f)
            val targetH = (if (resizeCorner == 0 || resizeCorner == 1) bottom - py else py - top)
                .coerceAtLeast(24f)
            val icon = config.iconSizeDp.toFloat()
            val byW = (targetW - 20f) / icon
            val byH = (targetH - labelBlockDp() - 12f) / icon
            nScale = max(byW, byH).coerceIn(0.5f, 4f)
            nw = boxW(nScale)
            nh = boxH(nScale)
            nx = if (resizeCorner == 0 || resizeCorner == 2) right - nw else left
            ny = if (resizeCorner == 0 || resizeCorner == 1) bottom - nh else top
        } else {
            // Виджеты и часы тянутся свободно, на любой размер
            val minSize = 56f
            var l = left
            var t = top
            var r = right
            var b = bottom
            when (resizeCorner) {
                0 -> {
                    l = min(px, right - minSize)
                    t = min(py, bottom - minSize)
                }
                1 -> {
                    r = max(px, left + minSize)
                    t = min(py, bottom - minSize)
                }
                2 -> {
                    l = min(px, right - minSize)
                    b = max(py, top + minSize)
                }
                else -> {
                    r = max(px, left + minSize)
                    b = max(py, top + minSize)
                }
            }
            l = l.coerceAtLeast(0f)
            t = t.coerceAtLeast(0f)
            r = r.coerceAtMost(pw)
            b = b.coerceAtMost(ph)
            nx = l
            ny = t
            nw = r - l
            nh = b - t
        }

        if (nx < -0.5f || ny < -0.5f || nx + nw > pw + 0.5f || ny + nh > ph + 0.5f) return
        if (abs(nx - item.x) < 0.5f && abs(ny - item.y) < 0.5f &&
            abs(nw - item.w) < 0.5f && abs(nh - item.h) < 0.5f
        ) return
        // Не хватает места — соседние объекты сами раздвигаются
        if (!store.isFree(item.page, nx, ny, nw, nh, item)) {
            if (!store.makeRoom(item, item.page, nx, ny, nw, nh, pw, ph)) return
            prepareLayoutAnimation(item.id)
        }
        item.x = nx
        item.y = ny
        item.w = nw
        item.h = nh
        item.scale = nScale

        // Обновляем уже созданные view без пересборки страницы — так без рывков
        val frame = pv.frameOf(item)
        if (frame != null && (item.type == ItemType.APP || item.type == ItemType.FOLDER)) {
            val content = frame.getChildAt(0)
            val iconPx = (config.iconSizeDp * item.scale * d).toInt()
            val icon = content.findViewById<View>(R.id.icon)
            val folderIcon = content.findViewById<View>(R.id.folderIcon)
            val target = if (item.type == ItemType.APP) icon else folderIcon
            if (target != null) setSquare(target, iconPx)
        }
        pv.requestLayout()
    }

    // ================= Батарея =================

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

    // ================= Обои =================

    private fun pickWallpaper() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(
                Intent.createChooser(intent, getString(R.string.wallpaper)), REQ_WALLPAPER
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
            if (ok) saveWallpaperCopy(uri)
            mainHandler.post {
                if (!isDestroyed) {
                    toast(if (ok) R.string.wallpaper_done else R.string.wallpaper_failed)
                    if (ok) refreshWallpaperLayers(true)
                }
            }
        }
    }

    // ================= Виджеты =================

    private fun widgetLabel(p: AppWidgetProviderInfo): String = try {
        p.loadLabel(packageManager)
    } catch (e: Exception) {
        p.provider.shortClassName
    }

    private fun widgetApp(p: AppWidgetProviderInfo): String = try {
        packageManager.getApplicationInfo(p.provider.packageName, 0)
            .loadLabel(packageManager).toString()
    } catch (e: Exception) {
        p.provider.packageName
    }

    private fun showWidgetPicker() {
        val providers: List<AppWidgetProviderInfo> = try {
            widgetManager.installedProviders
        } catch (e: Exception) {
            emptyList()
        }
        val entries = ArrayList<WidgetEntry>()
        entries.add(WidgetEntry.Header(getString(R.string.clock_widgets)))
        for (style in 0 until ClockWidgetView.STYLE_COUNT) entries.add(WidgetEntry.Clock(style))
        if (providers.isNotEmpty()) {
            entries.add(WidgetEntry.Header(getString(R.string.app_widgets)))
            providers
                .map { WidgetEntry.Provider(it, widgetLabel(it), widgetApp(it)) }
                .sortedBy { it.label.lowercase() }
                .forEach { entries.add(it) }
        }
        widgetSheet.show(getString(R.string.widgets), entries) { entry ->
            when (entry) {
                is WidgetEntry.Clock -> addClockWidget(entry.style)
                is WidgetEntry.Provider -> startAddWidget(entry.info)
                else -> {}
            }
        }
    }

    private fun addClockWidget(style: Int) {
        val (pw, _) = pageSizeDp()
        val w = when (style) {
            1 -> 150f
            2 -> pw - 20f
            else -> 180f
        }
        val h = when (style) {
            1 -> 150f
            2 -> 120f
            else -> 110f
        }
        placeNewItem(ItemType.CLOCK, w, h) { it.clockStyle = style }
    }

    private fun startAddWidget(provider: AppWidgetProviderInfo) {
        try {
            val id = widgetHost.allocateAppWidgetId()
            if (widgetManager.bindAppWidgetIdIfAllowed(id, provider.provider)) {
                configureOrAdd(id)
            } else {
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
                finishAddWidget(id)
            }
        } else {
            finishAddWidget(id)
        }
    }

    private fun finishAddWidget(id: Int) {
        val info = try { widgetManager.getAppWidgetInfo(id) } catch (e: Exception) { null }
        if (info == null) {
            toast(R.string.widget_failed)
            return
        }
        val d = resources.displayMetrics.density
        val (pw, ph) = pageSizeDp()
        val w = (info.minWidth / d).coerceIn(56f, pw - 8f)
        val h = (info.minHeight / d).coerceIn(56f, ph - 8f)
        placeNewItem(ItemType.WIDGET, w, h) { it.widgetId = id }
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

    // ================= Размер иконок и папок, стекло, обои =================

    private fun haptic(view: View, type: Int) {
        if (config.haptics) view.performHapticFeedback(type)
    }

    private fun prepareLayoutAnimation(skipId: Long = -1L) {
        for (pv in homeAdapter.allPageViews()) {
            pv.animateNextLayout = true
            pv.skipAnimationId = skipId
        }
    }

    private fun updateSizeRow() {
        val item = if (editMode) selectedItem else null
        val small = item != null && (item.type == ItemType.APP || item.type == ItemType.FOLDER)
        sizeRow.visibility = if (small) View.VISIBLE else View.GONE
        if (item != null && small) {
            val large = item.scale >= 1.5f
            chipSizeNormal.alpha = if (large) 0.5f else 1f
            chipSizeLarge.alpha = if (large) 1f else 0.5f
        }
    }

    /** Кнопки «Обычный» / «Большой» для выбранной иконки или папки. */
    private fun setSelectedSize(scale: Float) {
        val item = selectedItem ?: return
        if (item.type != ItemType.APP && item.type != ItemType.FOLDER) return
        if (abs(item.scale - scale) < 0.01f) return
        val (pw, ph) = pageSizeDp()
        val nw = boxW(scale)
        val nh = boxH(scale)
        // Иконка растёт вокруг своего центра
        val nx = (item.x + item.w / 2f - nw / 2f).coerceIn(0f, max(0f, pw - nw))
        val ny = (item.y + item.h / 2f - nh / 2f).coerceIn(0f, max(0f, ph - nh))
        if (!store.isFree(item.page, nx, ny, nw, nh, item)) {
            if (!store.makeRoom(item, item.page, nx, ny, nw, nh, pw, ph)) {
                toast(R.string.no_room)
                return
            }
        }
        prepareLayoutAnimation()
        item.scale = scale
        item.w = nw
        item.h = nh
        item.x = nx
        item.y = ny
        store.save()
        homeAdapter.notifyItemChanged(item.page)
        updateSizeRow()
    }

    private fun blurRadius(): Int = when (config.blurLevel) {
        0 -> 3
        2 -> 8
        else -> 5
    }

    private fun wallpaperBlurRadius(): Int = when (config.blurLevel) {
        0 -> 4
        2 -> 10
        else -> 7
    }

    private fun libraryBgColor(): Int =
        if (wallpaperReady || blurSupported) 0x33000000 else 0xF2101014.toInt()

    /** Размытый снимок того, что находится за папкой (рабочий стол или библиотека). */
    private fun captureBlurred(target: View): Bitmap? {
        if (target.width <= 0 || target.height <= 0) return null
        return try {
            val w = max(1, (target.width * 0.125f).toInt())
            val h = max(1, (target.height * 0.125f).toInt())
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(w.toFloat() / target.width, h.toFloat() / target.height)
            target.draw(canvas)
            BlurUtil.blur(bitmap, blurRadius())
        } catch (e: Exception) {
            null
        }
    }

    private fun showBackdrop() {
        val target = if (libraryOpen) drawer else home
        val bitmap = captureBlurred(target)
        backdropTarget = target
        backdropView.animate().cancel()
        if (bitmap == null) return
        backdropView.setImageBitmap(bitmap)
        backdropView.alpha = 0f
        backdropView.visibility = View.VISIBLE
        backdropView.animate().alpha(1f).setDuration(260)
            .withEndAction { if (folderOpen) target.visibility = View.INVISIBLE }
            .start()
    }

    private fun hideBackdrop() {
        backdropTarget?.visibility = View.VISIBLE
        backdropTarget = null
        backdropView.animate().cancel()
        backdropView.animate().alpha(0f).setDuration(220)
            .withEndAction {
                if (!folderOpen) {
                    backdropView.visibility = View.GONE
                    backdropView.setImageDrawable(null)
                }
            }
            .start()
    }

    private fun saveWallpaperCopy(uri: Uri) {
        if (WallpaperStore.save(applicationContext, uri)) {
            prefs.edit().putInt(KEY_WP_ID, WallpaperStore.currentId(applicationContext)).apply()
        }
    }

    /** Подгружает свою копию обоев, если она совпадает с текущими обоями системы. */
    private fun refreshWallpaperLayers(force: Boolean = false) {
        if (executor.isShutdown) return
        executor.execute {
            val ctx = applicationContext
            val currentId = WallpaperStore.currentId(ctx)
            val valid = WallpaperStore.file(ctx).exists() && currentId != -1 &&
                currentId == prefs.getInt(KEY_WP_ID, -2)
            if (!force && valid && wallpaperReady && currentId == loadedWallpaperId) return@execute
            if (!force && !valid && !wallpaperReady) return@execute
            if (!valid) {
                mainHandler.post { if (!isDestroyed) applyWallpaperLayers(null, null, -1) }
                return@execute
            }
            val layers = WallpaperStore.loadLayers(ctx, wallpaperBlurRadius())
            mainHandler.post {
                if (!isDestroyed) applyWallpaperLayers(layers?.first, layers?.second, currentId)
            }
        }
    }

    private fun applyWallpaperLayers(full: Bitmap?, blurred: Bitmap?, id: Int) {
        if (full == null || blurred == null) {
            wallpaperReady = false
            loadedWallpaperId = -1
            wallpaperView.visibility = View.GONE
            wallpaperView.setImageDrawable(null)
            wallpaperBlur.visibility = View.GONE
            wallpaperBlur.setImageDrawable(null)
        } else {
            wallpaperView.setImageBitmap(full)
            wallpaperView.visibility = View.VISIBLE
            wallpaperBlur.setImageBitmap(blurred)
            wallpaperBlur.alpha = 0f
            wallpaperBlur.visibility = View.VISIBLE
            wallpaperReady = true
            loadedWallpaperId = id
        }
        drawer.setBackgroundColor(libraryBgColor())
        updateBlur()
    }

    // ================= Свободное расположение =================

    /** Размер страницы рабочего стола в dp. */
    private fun pageSizeDp(): Pair<Float, Float> {
        val d = resources.displayMetrics.density
        val w = if (pager.width > 0) pager.width / d else resources.displayMetrics.widthPixels / d
        val h = if (pager.height > 0) pager.height / d
        else resources.displayMetrics.heightPixels * 0.55f / d
        return Pair(w, h)
    }

    private fun labelBlockDp(): Float =
        if (config.showLabels) (10f + config.labelSize) * 1.35f + 6f else 0f

    // Рамка иконки вплотную обхватывает значок и подпись, лишних зон нет
    private fun boxW(scale: Float): Float = max(config.iconSizeDp * scale + 20f, 68f)

    private fun boxH(scale: Float): Float = config.iconSizeDp * scale + labelBlockDp() + 12f

    private fun applyMetrics(item: HomeItem) {
        if (item.type != ItemType.APP && item.type != ItemType.FOLDER) return
        item.w = boxW(item.scale)
        item.h = boxH(item.scale)
    }

    private fun applyMetricsAll() {
        for (item in store.items) {
            if (!item.legacy) applyMetrics(item)
        }
    }

    /** Переносит расположение из старой версии (ячейки сетки) в свободные координаты. */
    private fun migrateLegacyItems() {
        if (store.items.none { it.legacy }) return
        val (pw, ph) = pageSizeDp()
        val cols = config.columns
        val rows = 5
        val pad = 12f
        val cw = (pw - 2 * pad) / cols
        val ch = (ph - 2 * pad) / rows
        for (item in store.items) {
            if (!item.legacy) continue
            item.legacy = false
            val cellX = pad + item.lcol * cw
            val cellY = pad + item.lrow * ch
            val cellW = cw * item.lsx
            val cellH = ch * item.lsy
            if (item.type == ItemType.APP || item.type == ItemType.FOLDER) {
                item.scale = max(item.lsx, item.lsy).toFloat().coerceIn(1f, 3f)
                applyMetrics(item)
                item.x = cellX + (cellW - item.w) / 2f
                item.y = cellY + (cellH - item.h) / 2f
            } else {
                item.x = cellX
                item.y = cellY
                item.w = cellW
                item.h = cellH
            }
        }
        store.fixOverlaps(pw, ph)
        store.save()
    }

    /** Кнопка «Упорядочить»: плотно расставляет всё без пустых мест. */
    private fun arrangeAll() {
        val (pw, ph) = pageSizeDp()
        applyMetricsAll()
        prepareLayoutAnimation()
        store.arrange(pw, ph)
        store.save()
        homeAdapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
    }

    /** Пока приложение открывается, рабочий стол позади чуть уходит вглубь, как на iPhone. */
    private fun applyLaunchDepth(t: Float) {
        val target = depthView ?: when {
            folderOpen -> backdropView
            libraryOpen -> drawer
            else -> home
        }.also { depthView = it }
        if (t <= 0.001f) {
            target.scaleX = 1f
            target.scaleY = 1f
            target.alpha = 1f
            depthView = null
            return
        }
        val scale = 1f - 0.06f * t
        target.scaleX = scale
        target.scaleY = scale
        target.alpha = 1f - 0.35f * t
    }

    // ================= Мелочи =================

    private fun dp(v: Int): Float = v * resources.displayMetrics.density

    private fun toast(resId: Int) = Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()

    companion object {
        private const val KEY_PINNED = "pinned"
        private const val KEY_DOCK = "dock"
        private const val KEY_WIDGETS = "widgets"
        private const val KEY_PENDING_WIDGET = "pending_widget"
        private const val KEY_WP_ID = "wallpaper_id"
        private const val DOCK_SIZE = 4
        private const val ROWS = 5
        private const val HOME_PAGE = 0
        private const val HOST_ID = 1024
        private const val EDIT_HOLD_MS = 900L
        private const val REQ_BIND = 1
        private const val REQ_CONFIGURE = 2
        private const val REQ_WALLPAPER = 3
    }
}
