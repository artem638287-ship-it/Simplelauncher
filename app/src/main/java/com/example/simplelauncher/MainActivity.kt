package com.example.simplelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var homeAdapter: AppAdapter
    private lateinit var drawerAdapter: AppAdapter
    private lateinit var drawer: View
    private lateinit var search: EditText
    private lateinit var gestures: GestureDetector

    private var allApps: List<AppInfo> = emptyList()

    // Обновляем список, когда приложение установили или удалили
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            loadApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("launcher", MODE_PRIVATE)

        drawer = findViewById(R.id.drawer)
        search = findViewById(R.id.search)

        homeAdapter = AppAdapter(::launch, ::showHomeMenu)
        drawerAdapter = AppAdapter(::launch, ::showDrawerMenu)

        findViewById<RecyclerView>(R.id.homeGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 4)
            adapter = homeAdapter
        }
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

        // Свайп вверх по рабочему столу открывает список приложений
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
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packageReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(packageReceiver, filter)
        }

        loadApps()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(packageReceiver)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Нажатие кнопки "Домой" закрывает список приложений
        if (isDrawerOpen()) closeDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Лаунчер не должен закрываться по "Назад"
        if (isDrawerOpen()) closeDrawer()
    }

    // ---------- Загрузка приложений ----------

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(query, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map {
                    AppInfo(
                        label = it.loadLabel(pm).toString(),
                        component = ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                        icon = it.loadIcon(pm)
                    )
                }
                .sortedBy { it.label.lowercase() }

            runOnUiThread {
                allApps = apps
                if (!prefs.contains("pinned")) pinDefaults() else refresh()
            }
        }.start()
    }

    private fun refresh() {
        val pinned = pinnedList()
        homeAdapter.submit(pinned.mapNotNull { c -> allApps.firstOrNull { it.component == c } })
        applyFilter()
    }

    private fun applyFilter() {
        val q = search.text.toString().trim().lowercase()
        drawerAdapter.submit(
            if (q.isEmpty()) allApps else allApps.filter { it.label.lowercase().contains(q) }
        )
    }

    // ---------- Рабочий стол ----------

    private fun pinnedList(): List<ComponentName> =
        prefs.getString("pinned", "").orEmpty()
            .split(";")
            .mapNotNull { ComponentName.unflattenFromString(it) }

    private fun savePinned(list: List<ComponentName>) {
        prefs.edit().putString("pinned", list.joinToString(";") { it.flattenToString() }).apply()
        refresh()
    }

    private fun pin(app: AppInfo) {
        val list = pinnedList()
        if (app.component !in list) savePinned(list + app.component)
        Toast.makeText(this, R.string.added_to_home, Toast.LENGTH_SHORT).show()
    }

    private fun unpin(app: AppInfo) = savePinned(pinnedList() - app.component)

    // При первом запуске закрепляем телефон, сообщения, браузер и камеру
    private fun pinDefaults() {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        val result = mutableListOf<ComponentName>()
        for (intent in intents) {
            val pkg = packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
            val app = allApps.firstOrNull { it.component.packageName == pkg }
            if (app != null && app.component !in result) result.add(app.component)
        }
        savePinned(result)
    }

    // ---------- Список приложений ----------

    private fun isDrawerOpen() = drawer.visibility == View.VISIBLE

    private fun openDrawer() {
        search.setText("")
        drawer.alpha = 0f
        drawer.translationY = 200f
        drawer.visibility = View.VISIBLE
        drawer.animate().alpha(1f).translationY(0f).setDuration(200).start()
    }

    private fun closeDrawer() {
        hideKeyboard()
        drawer.animate().alpha(0f).translationY(200f).setDuration(150)
            .withEndAction { drawer.visibility = View.GONE }
            .start()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(search.windowToken, 0)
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
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showHomeMenu(app: AppInfo) =
        showMenu(app, getString(R.string.remove_from_home)) { unpin(app) }

    private fun showDrawerMenu(app: AppInfo) =
        showMenu(app, getString(R.string.add_to_home)) { pin(app) }

    private fun showMenu(app: AppInfo, firstTitle: String, firstAction: () -> Unit) {
        val items = arrayOf(firstTitle, getString(R.string.app_info), getString(R.string.uninstall))
        val uri = Uri.parse("package:${app.component.packageName}")
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> firstAction()
                    1 -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
                    2 -> startActivity(Intent(Intent.ACTION_DELETE, uri))
                }
            }
            .show()
    }
}
