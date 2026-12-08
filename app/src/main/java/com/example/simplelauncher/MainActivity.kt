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
import android.graphics.drawable.BitmapDrawable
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
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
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
import kotlin.math.min

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var config: LauncherConfig
    private lateinit var widgetManager: AppWidgetManager
    private lateinit var widgetHost: AppWidgetHost

    // Рабочий стол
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

    // Редактор
    private lateinit var editTopBar: View
    private lateinit var editPanel: View
    private lateinit var chipLabels: TextView
    private lateinit var chipHeader: TextView
    private lateinit var chipText: TextView
    private lateinit var chipSize: TextView
    private lateinit var chipGrid: TextView

    // Библиотека приложений
    private lateinit var drawer: View
    private lateinit var search: EditText
    private lateinit var categoryGrid: RecyclerView
    private lateinit var searchGrid: RecyclerView
    private lateinit var noResults: View
    private lateinit var categoryPanel: View
    private lateinit var categoryTitle: TextView
    private lateinit var categoryApps: RecyclerView

    private lateinit var pagesAdapter: PagesAdapter
    private lateinit var dockAdapter: AppAdapter
    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var searchAdapter: AppAdapter
    private lateinit var categoryAppsAdapter: AppAdapter

    private lateinit var contextMenu: AppContextMenu
    private lateinit var sheet: ListSheet
    private lateinit var launchAnimator: LaunchAnimator
    private lateinit var gestures: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val widgetViews = HashMap<Int, AppWidgetHostView>()
    private val iconCache = ConcurrentHashMap<ComponentName, AppInfo>()
    private val reloadRunnable = Runnable { loadApps() }

    private var allApps: List<AppInfo> = emptyList()
    private var desktopEmpty = true
    private var pendingWidgetId = -1
    private var editMode = false
    private var libraryOpen = false
    private var menuOpen = false
    private var sheetOpen = false
    private var blurSupported = false
    private var currentBlur = 0
    private var blurAnimator: ValueAnimator? = null
    private var packageReceiverRegistered = false
    private var batteryReceiverRegistered = false
    private var touchSlop = 0
    private var downX = 0f
    private var downY = 0f

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Сбрасываем кэш иконок только у изменившегося приложения
            val pkg = intent.data?.schemeSpecificPart
            if (pkg != null) iconCache.keys.removeAll { it.packageName == pkg }
            // Несколько событий подряд (установка) собираем в одну перезагрузку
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
        }
    }

    // Долгое нажатие (~1 с) на пустом месте открывает редактор
    private val editRunnable = Runnable {
        if (!editMode && !libraryOpen && !menuOpen && !sheetOpen && !launchAnimator.isShowing) {
            enterEditMode()
        }
    }

    // ================= Жизненный цикл =================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        config = LauncherConfig(prefs)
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
        chipLabels = findViewById(R.id.chipLabels)
        chipHeader = findViewById(R.id.chipHeader)
        chipText = findViewById(R.id.chipText)
        chipSize = findViewById(R.id.chipSize)
        chipGrid = findViewById(R.id.chipGrid)

        drawer = findViewById(R.id.drawer)
        search = findViewById(R.id.search)
        categoryGrid = findViewById(R.id.categoryGrid)
        searchGrid = findViewById(R.id.searchGrid)
        noResults = findViewById(R.id.noResults)
        categoryPanel = findViewById(R.id.categoryPanel)
        categoryTitle = findViewById(R.id.categoryTitle)
        categoryApps = findViewById(R.id.categoryApps)
    }

    private fun setupHome() {
        pagesAdapter = PagesAdapter(
            config, ::launch, ::showDesktopMenu, ::removeFromDesktop,
            ::onPageReordered, ::bindWidgets, ::showWidgetPicker
        )
        pager.adapter = pagesAdapter
        pager.setCurrentItem(HOME_PAGE, false)
        pager.registerOnPageChangeCallback(pageCallback)

        // Плавный переход между страницами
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
    }

    private fun setupLibrary() {
        drawer.setBackgroundColor(if (blurSupported) 0x73000000 else 0xF2101014.toInt())

        categoryAdapter = CategoryAdapter(::openCategory, ::launch, ::showLibraryMenu)
        categoryGrid.layoutManager = GridLayoutManager(this, 2)
        categoryGrid.adapter = categoryAdapter

        searchAdapter = AppAdapter(config, IconMode.DRAWER, ::launch, ::showLibraryMenu)
        searchGrid.layoutManager = GridLayoutManager(this, 4)
        searchGrid.adapter = searchAdapter

        categoryAppsAdapter = AppAdapter(config, IconMode.DRAWER, ::launch, ::showLibraryMenu)
        categoryApps.layoutManager = GridLayoutManager(this, 4)
        categoryApps.adapter = categoryAppsAdapter

        findViewById<View>(R.id.categoryBack).setOnClickListener { closeCategory() }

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
        sheet = ListSheet(findViewById(R.id.sheetLayer)) { open ->
            sheetOpen = open
            updateBlur()
        }
        launchAnimator = LaunchAnimator(root, findViewById(R.id.launchOverlay))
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
        chipGrid.setOnClickListener {
            config.columns = if (config.columns == 4) 5 else 4
            afterStyleChange()
        }
        updateChips()
    }

    private fun setupGestures() {
        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                if (abs(vy) < abs(vx) * 1.2f) return false
                val dy = e2.y - e1.y
                if (menuOpen || sheetOpen || launchAnimator.isShowing) return false
                if (libraryOpen) {
                    if (dy > 160 && vy > 800) {
                        if (isCategoryOpen()) {
                            if (!categoryApps.canScrollVertically(-1)) {
                                closeCategory()
                                return true
                            }
                        } else if (search.text.isEmpty() && !categoryGrid.canScrollVertically(-1)) {
                            closeDrawer()
                            return true
                        }
                    }
                } else if (!editMode && pager.currentItem != 0 && dy < -160 && vy < -600) {
                    // Свайп вверх по рабочему столу открывает библиотеку приложений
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
        val sticky = registerSystemReceiver(
            batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        batteryReceiverRegistered = true
        if (sticky != null) updateBattery(sticky)
        try { widgetHost.startListening() } catch (e: Exception) { /* ignore */ }
    }

    override fun onResume() {
        super.onResume()
        // Вернулись из приложения: оно "сжимается" обратно в иконку
        if (launchAnimator.isShowing) launchAnimator.close()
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
        blurAnimator?.cancel()
        launchAnimator.cancel()
        contextMenu.release()
        sheet.release()
        drawer.animate().cancel()
        home.animate().cancel()
        dock.animate().cancel()
        pager.animate().cancel()
        editTopBar.animate().cancel()
        editPanel.animate().cancel()
        categoryPanel.animate().cancel()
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
        sheet.hide()
        exitEditMode()
        if (libraryOpen) closeDrawer()
        if (launchAnimator.isShowing) launchAnimator.close()
        pager.setCurrentItem(HOME_PAGE, hasWindowFocus())
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            contextMenu.isShowing -> contextMenu.hide()
            sheet.isShowing -> sheet.hide()
            editMode -> exitEditMode()
            isCategoryOpen() -> closeCategory()
            libraryOpen -> closeDrawer()
            pager.currentItem != HOME_PAGE -> pager.setCurrentItem(HOME_PAGE, true)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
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
                    addWidget(id)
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
                buildCategories()
                if (!prefs.contains(KEY_DOCK)) pinDefaults() else refresh()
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
            // Иконка уже была обработана раньше — берём из кэша
            val cached = iconCache[component]
            if (cached != null) {
                result.add(cached)
                continue
            }
            try {
                val bitmap = IconFactory.build(ri.loadIcon(pm))
                val color = IconFactory.averageColor(bitmap)
                val app = AppInfo(
                    label = ri.loadLabel(pm).toString(),
                    component = component,
                    icon = BitmapDrawable(res, IconFactory.toHardware(bitmap)),
                    category = AppCategory.of(info.applicationInfo),
                    color = color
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

    // ================= Рабочий стол и док =================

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
        list.mapNotNull { c -> allApps.firstOrNull { it.component == c } }

    private fun refresh(force: Boolean = false) {
        val desktop = resolve(readList(KEY_PINNED))
        desktopEmpty = desktop.isEmpty()
        pagesAdapter.submit(desktop, force)
        dockAdapter.submit(resolve(readList(KEY_DOCK)), force)
        updateDots(pager.currentItem)
        updateHint(pager.currentItem)
        applyFilter(force)
    }

    private fun updateDots(current: Int) {
        val count = pagesAdapter.itemCount
        if (count <= 1) {
            dotsBar.removeAllViews()
            dotsBar.visibility = View.INVISIBLE
            return
        }
        dotsBar.visibility = View.VISIBLE
        // Точки пересоздаём только если изменилось число страниц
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
        emptyHint.visibility = if (desktopEmpty && page == HOME_PAGE) View.VISIBLE else View.GONE
    }

    private fun removeFrom(key: String, app: AppInfo) =
        writeList(key, readList(key) - app.component)

    private fun removeFromDesktop(app: AppInfo) = removeFrom(KEY_PINNED, app)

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

    // Порядок иконок после перетаскивания в режиме редактирования
    private fun onPageReordered(page: Int, list: List<AppInfo>) {
        val all = resolve(readList(KEY_PINNED)).map { it.component }.toMutableList()
        val start = page * pagesAdapter.pageSize
        for (i in list.indices) {
            if (start + i < all.size) all[start + i] = list[i].component
        }
        saveList(KEY_PINNED, all)
        pagesAdapter.syncPage(page, list)
    }

    // Первый запуск: на экране базовые приложения, в доке — главные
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
        saveList(KEY_PINNED, desk.map { it.component })
        writeList(KEY_DOCK, dockApps.map { it.component })
    }

    // ================= Библиотека приложений =================

    private fun isCategoryOpen() = libraryOpen && categoryPanel.visibility == View.VISIBLE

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
        if (categoryPanel.visibility == View.VISIBLE) categoryPanel.visibility = View.GONE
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
        categoryPanel.visibility = View.GONE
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
        home.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        updateBlur()
    }

    private fun closeDrawer() {
        if (!libraryOpen) return
        libraryOpen = false
        hideKeyboard()
        categoryPanel.visibility = View.GONE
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

    private fun openCategory(item: CategoryItem) {
        hideKeyboard()
        categoryTitle.text = item.title
        categoryAppsAdapter.submit(item.apps, true)
        categoryPanel.animate().cancel()
        categoryPanel.alpha = 0f
        categoryPanel.scaleX = 0.94f
        categoryPanel.scaleY = 0.94f
        categoryPanel.visibility = View.VISIBLE
        categoryPanel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
            .setInterpolator(DecelerateInterpolator(2f)).start()
    }

    private fun closeCategory() {
        if (categoryPanel.visibility != View.VISIBLE) return
        categoryPanel.animate().cancel()
        categoryPanel.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180)
            .withEndAction { categoryPanel.visibility = View.GONE }
            .start()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(search.windowToken, 0)
    }

    // ================= Размытие фона (стекло) =================

    private fun updateBlur() {
        if (!blurSupported) return
        val target = when {
            libraryOpen -> 48
            menuOpen || sheetOpen || editMode -> 26
            else -> 0
        }
        val px = dp(target).toInt()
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
        launchAnimator.open(app, source) {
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

    // ================= Меню приложений (как на iPhone) =================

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

    private fun openMenu(app: AppInfo, anchor: View, actions: List<MenuAction>) {
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        contextMenu.show(app, anchor, actions)
    }

    private fun showDesktopMenu(app: AppInfo, anchor: View) = openMenu(
        app, anchor,
        listOf(
            MenuAction(getString(R.string.remove_from_home), R.drawable.ic_remove) {
                removeFrom(KEY_PINNED, app)
            },
            MenuAction(getString(R.string.edit_home), R.drawable.ic_edit) { enterEditMode() },
            infoAction(app),
            uninstallAction(app)
        )
    )

    private fun showDockMenu(app: AppInfo, anchor: View) = openMenu(
        app, anchor,
        listOf(
            MenuAction(getString(R.string.remove_from_dock), R.drawable.ic_remove) {
                removeFrom(KEY_DOCK, app)
            },
            MenuAction(getString(R.string.edit_home), R.drawable.ic_edit) { enterEditMode() },
            infoAction(app),
            uninstallAction(app)
        )
    )

    private fun showLibraryMenu(app: AppInfo, anchor: View) = openMenu(
        app, anchor,
        listOf(
            MenuAction(getString(R.string.add_to_home), R.drawable.ic_add) { addToDesktop(app) },
            MenuAction(getString(R.string.add_to_dock), R.drawable.ic_add) { addToDock(app) },
            infoAction(app),
            uninstallAction(app)
        )
    )

    // ================= Редактор главного экрана =================

    private fun enterEditMode() {
        if (editMode || libraryOpen) return
        editMode = true
        home.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        pagesAdapter.editMode = true
        updateChips()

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
        editMode = false
        pagesAdapter.editMode = false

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

    private fun afterStyleChange() {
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
        chipGrid.text = getString(R.string.chip_grid, config.columns, PagesAdapter.ROWS)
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
            mainHandler.post {
                if (!isDestroyed) {
                    toast(if (ok) R.string.wallpaper_done else R.string.wallpaper_failed)
                }
            }
        }
    }

    // ================= Виджеты Android =================

    private fun readWidgetIds(): List<Int> =
        prefs.getString(KEY_WIDGETS, "").orEmpty().split(",").mapNotNull { it.toIntOrNull() }

    private fun writeWidgetIds(ids: List<Int>) {
        prefs.edit().putString(KEY_WIDGETS, ids.joinToString(",")).apply()
    }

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
        if (providers.isEmpty()) {
            toast(R.string.no_widgets)
            return
        }
        val entries = providers
            .map { Triple(widgetLabel(it), widgetApp(it), it) }
            .sortedBy { it.first.lowercase() }
        sheet.show(
            getString(R.string.widgets),
            entries.map { it.first to it.second }
        ) { index -> startAddWidget(entries[index].third) }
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
            )
            removeParams.setMargins(0, dp(6).toInt(), dp(6).toInt(), 0)
            card.addView(removeButton(id), removeParams)

            val cardParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            cardParams.topMargin = dp(12).toInt()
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

    private fun removeButton(id: Int): View {
        val button = TextView(this)
        button.text = "✕"
        button.gravity = Gravity.CENTER
        button.setTextColor(0xFFFFFFFF.toInt())
        button.textSize = 12f
        button.setBackgroundResource(R.drawable.bg_badge)
        button.contentDescription = getString(R.string.remove_widget)
        button.setOnClickListener { removeWidget(id) }
        return button
    }

    // ================= Мелочи =================

    private fun dp(v: Int): Float = v * resources.displayMetrics.density

    private fun toast(resId: Int) = Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()

    companion object {
        private const val KEY_PINNED = "pinned"
        private const val KEY_DOCK = "dock"
        private const val KEY_WIDGETS = "widgets"
        private const val KEY_PENDING_WIDGET = "pending_widget"
        private const val DOCK_SIZE = 4
        private const val HOME_PAGE = 1 // страница 0 — виджеты
        private const val HOST_ID = 1024
        private const val EDIT_HOLD_MS = 900L
        private const val REQ_BIND = 1
        private const val REQ_CONFIGURE = 2
        private const val REQ_WALLPAPER = 3
    }
}
