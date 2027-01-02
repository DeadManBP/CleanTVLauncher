package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * CleanTV 3.0 App Drawer styled to match the floating Control Center glass aesthetic.
 */
class AppDrawerActivity : Activity() {

    private enum class Filter(val title: String) {
        ALL("All"),
        FAVOURITES("Favourites"),
        RECENT("Recent"),
        MEDIA("Media"),
        GAMES("Games"),
        TOOLS("Tools")
    }

    private var activeFilter = Filter.ALL
    private var lastLaunchAt = 0L
    private var lastLaunchPkg = ""
    private var lastFocusedPkg: String? = null
    private lateinit var allApps: List<AppEntry>
    private lateinit var scrim: View
    private lateinit var drawerPanel: View
    private lateinit var container: LinearLayout
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var filterScroll: View
    private lateinit var filterRow: LinearLayout
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        setContentView(R.layout.activity_drawer)

        scrim = findViewById(R.id.drawer_scrim)
        drawerPanel = findViewById(R.id.drawer_panel)
        container = findViewById(R.id.drawer_container)
        title = findViewById(R.id.drawer_title)
        subtitle = findViewById(R.id.drawer_subtitle)
        filterScroll = findViewById(R.id.drawer_filter_scroll)
        filterRow = findViewById(R.id.drawer_filters)

        scrim.setOnClickListener { finish() }

        applyDrawerTheme()
        CleanTVTheme.applyPanelTransition(this)
        allApps = loadLaunchableApps(packageManager, packageName)
        buildFilters()
        renderApps(focusFirst = true)
    }

    override fun onResume() {
        super.onResume()
        applyDrawerTheme()
        allApps = loadLaunchableApps(packageManager, packageName)
        buildFilters()
        renderApps(focusFirst = currentFocus == null)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun applyDrawerTheme() {
        val prefs = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
        window.setDimAmount(prefs.getFloat("drawer_dim_amount", 0.36f).coerceIn(0.24f, 0.85f))
        val panelAlpha = prefs.getInt("drawer_panel_alpha", 93)
        drawerPanel.background = CleanTVTheme.floatingPanelDrawable(this, radiusDp = 22, alphaPercent = panelAlpha)
        drawerPanel.elevation = dp(18).toFloat()

        val panelWidth = minOf(dp(836), (resources.displayMetrics.widthPixels * 0.86f).toInt())
        val panelHeight = minOf(dp(470), (resources.displayMetrics.heightPixels * 0.86f).toInt())
        drawerPanel.layoutParams = FrameLayout.LayoutParams(
            panelWidth,
            panelHeight,
            Gravity.CENTER
        )

        filterScroll.background = CleanTVTheme.navCapsuleDrawable(this, radiusDp = 15)
        subtitle.background = CleanTVTheme.badgeDrawable(this, active = false, radiusDp = 7)
    }

    private fun buildFilters() {
        filterRow.removeAllViews()
        Filter.values().forEach { filter ->
            val selected = filter == activeFilter
            val chip = TextView(this).apply {
                text = filter.title
                textSize = 12f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.WHITE else CleanTVTheme.textSecondary)
                setPadding(dp(14), dp(4), dp(14), dp(4))
                isFocusable = true
                isFocusableInTouchMode = true
                isClickable = true
                maxLines = 1
                isSingleLine = true
                contentDescription = "Show ${filter.title.lowercase()} apps"
                background = CleanTVTheme.floatingSubtleChipDrawable(
                    this@AppDrawerActivity,
                    focused = false,
                    selected = selected
                )
                CleanTVTheme.wireConfirmAction(this) { selectFilter(filter) }
                onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                    CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 110L)
                    val isCurrent = filter == activeFilter
                    view.background = CleanTVTheme.floatingSubtleChipDrawable(
                        this@AppDrawerActivity,
                        focused = focused,
                        selected = isCurrent
                    )
                    setTextColor(if (focused || isCurrent) Color.WHITE else CleanTVTheme.textSecondary)
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply {
                marginEnd = dp(4)
            }
            filterRow.addView(chip, params)
        }
    }

    private fun selectFilter(filter: Filter) {
        activeFilter = filter
        lastFocusedPkg = null
        buildFilters()
        renderApps(focusFirst = true)
        filterRow.getChildAt(Filter.values().indexOf(filter))?.requestFocus()
    }

    private fun renderApps(focusFirst: Boolean) {
        container.removeAllViews()
        val hidden = loadHiddenPackages(this)
        val visibleApps = allApps.filter { it.packageName !in hidden }
        val favourites = loadFavouritePackages(this).toSet()
        val recent = loadRecentPackages(this)
        val filtered = when (activeFilter) {
            Filter.ALL -> visibleApps
            Filter.FAVOURITES -> visibleApps.filter { it.packageName in favourites }
            Filter.RECENT -> recent.mapNotNull { pkg -> visibleApps.find { it.packageName == pkg } }
            Filter.MEDIA -> visibleApps.filter { categoryFor(it) == Filter.MEDIA }
            Filter.GAMES -> visibleApps.filter { categoryFor(it) == Filter.GAMES }
            Filter.TOOLS -> visibleApps.filter { categoryFor(it) == Filter.TOOLS }
        }

        val entries = ArrayList<AppEntry>()
        if (activeFilter == Filter.ALL || activeFilter == Filter.FAVOURITES) {
            val editIcon = getDrawable(R.drawable.ic_edit_favourites)
                ?: getDrawable(android.R.drawable.ic_menu_edit)!!
            entries.add(
                AppEntry(
                    "Edit favourites",
                    "ca.cleantvlauncher.favourites",
                    editIcon,
                    null,
                    Intent(this, FavoritesActivity::class.java)
                )
            )
        }
        entries.addAll(filtered)

        title.text = when (activeFilter) {
            Filter.ALL -> "Apps"
            Filter.FAVOURITES -> "Favourites"
            Filter.RECENT -> "Recent"
            Filter.MEDIA -> "Media"
            Filter.GAMES -> "Games"
            Filter.TOOLS -> "Tools"
        }
        subtitle.text = "${filtered.size} ${if (filtered.size == 1) "APP" else "APPS"}"

        if (entries.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (activeFilter == Filter.RECENT) "Apps you launch will appear here."
                else "No apps in this category."
                setTextColor(CleanTVTheme.textSecondary)
                textSize = 15f
                typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(42), dp(24), dp(42))
            }
            container.addView(empty)
            return
        }

        val cols = 5
        var firstTile: View? = null
        var restoreTile: View? = null
        entries.chunked(cols).forEach { row ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            row.forEach { app ->
                val isUtility = app.packageName == "ca.cleantvlauncher.favourites"
                val tile = LayoutInflater.from(this)
                    .inflate(R.layout.item_drawer_app, rowLayout, false)
                tile.background = CleanTVTheme.floatingGridTileDrawable(this, focused = false, radiusDp = 14)
                CleanTVTheme.attachOutlineClip(tile, radiusDp = 14)

                val iconView = tile.findViewById<ImageView>(R.id.drawer_app_banner)
                CleanTVTheme.attachOutlineClip(iconView, radiusDp = 16)
                val iconDrawable = if (app.hasCustomIcon) app.icon else createFallbackIcon(app.label)
                if (isUtility) {
                    iconView.background = CleanTVTheme.badgeDrawable(this, active = true, radiusDp = 16)
                    iconView.setColorFilter(Color.WHITE)
                } else {
                    iconView.clearColorFilter()
                    iconView.background = CleanTVArtwork.tintedIconCardDrawable(
                        this,
                        app.packageName,
                        iconDrawable,
                        radiusDp = 16,
                        accentFallback = CleanTVTheme.accentColor(this)
                    )
                }
                iconView.setImageDrawable(iconDrawable)

                val labelView = tile.findViewById<TextView>(R.id.drawer_app_label).apply {
                    text = app.label
                    typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    setTextColor(if (isUtility) Color.WHITE else Color.rgb(218, 226, 238))
                }
                tile.contentDescription = app.label
                tile.tag = app
                tile.isFocusable = true
                tile.isFocusableInTouchMode = true
                val params = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply {
                    marginStart = dp(5)
                    marginEnd = dp(5)
                    topMargin = dp(4)
                    bottomMargin = dp(4)
                }
                tile.layoutParams = params

                tile.setOnClickListener { launchApp(app) }
                if (!isUtility) {
                    tile.setOnLongClickListener {
                        openAppActions(app)
                        true
                    }
                }
                tile.setOnKeyListener { view, keyCode, event ->
                    if (!isUtility && CleanTVTheme.isQuickMenuKey(keyCode)) {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            openAppActions(app)
                        }
                        return@setOnKeyListener true
                    }
                    if (CleanTVTheme.isConfirmKey(keyCode)) {
                        when (event.action) {
                            KeyEvent.ACTION_DOWN -> {
                                if (event.repeatCount == 0) {
                                    view.isPressed = true
                                    launchApp(app)
                                }
                                return@setOnKeyListener true
                            }
                            KeyEvent.ACTION_UP -> {
                                view.isPressed = false
                                return@setOnKeyListener true
                            }
                        }
                    }
                    false
                }
                tile.onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                    if (!focused) {
                        view.isPressed = false
                    }
                    CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.05f, durationMs = 120L)
                    view.elevation = if (focused) dp(6).toFloat() else 0f
                    val focusAccent = if (focused && !isUtility && CleanTVTheme.isDynamicGlowEnabled(this)) {
                        CleanTVArtwork.accentForApp(app.packageName, iconDrawable, CleanTVTheme.accentColor(this))
                    } else null
                    view.background = CleanTVTheme.floatingGridTileDrawable(
                        this,
                        focused = focused,
                        radiusDp = 14,
                        accentOverride = focusAccent
                    )
                    labelView.setTextColor(
                        if (focused || isUtility) Color.WHITE else Color.rgb(218, 226, 238)
                    )
                    if (focused) lastFocusedPkg = app.packageName
                }
                rowLayout.addView(tile)
                if (firstTile == null && !isUtility) {
                    firstTile = tile
                }
                if (app.packageName == lastFocusedPkg) {
                    restoreTile = tile
                }
            }
            repeat(cols - row.size) {
                rowLayout.addView(
                    View(this),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = dp(5)
                        marginEnd = dp(5)
                    }
                )
            }
            container.addView(rowLayout)
        }
        val focusTarget = restoreTile ?: if (focusFirst) firstTile else null
        focusTarget?.post { focusTarget.requestFocus() }
    }

    private fun openAppActions(app: AppEntry) {
        if (app.packageName == "ca.cleantvlauncher.favourites") return
        AppActionsDialog.show(
            this,
            app,
            onLaunch = { launchApp(app) },
            onChanged = { renderApps(focusFirst = false) }
        )
    }

    /** Draw a consistent CleanTV monogram for apps with generic system icons. */
    private fun createFallbackIcon(label: String): BitmapDrawable {
        val size = dp(96).coerceAtLeast(96)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bounds = RectF(2f, 2f, size - 2f, size - 2f)
        val radius = size * 0.22f

        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(27, 34, 45)
        }
        canvas.drawRoundRect(bounds, radius, radius, background)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CleanTVTheme.accentColor(this@AppDrawerActivity)
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
        }
        canvas.drawRoundRect(bounds, radius, radius, border)

        val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = size * 0.48f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        }
        val baseline = size / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(initial, size / 2f, baseline, textPaint)
        return BitmapDrawable(resources, bitmap)
    }

    private fun categoryFor(app: AppEntry): Filter =
        when (AppCategoryClassifier.categoryFor(this, app)) {
            AppCategory.MEDIA -> Filter.MEDIA
            AppCategory.GAMES -> Filter.GAMES
            AppCategory.TOOLS -> Filter.TOOLS
        }

    private fun launchApp(app: AppEntry) {
        val now = SystemClock.uptimeMillis()
        if (app.packageName == lastLaunchPkg && now - lastLaunchAt < 500) return
        lastLaunchAt = now
        lastLaunchPkg = app.packageName
        lastFocusedPkg = app.packageName
        try {
            startActivity(app.launch)
            recordAppLaunch(this, app.packageName)
            if (app.packageName != "ca.cleantvlauncher.favourites") {
                finish()
            }
        } catch (_: Exception) {
            // A broken launch intent must never close the drawer.
        }
    }

    private fun restoreFocus(): Boolean {
        val restorePkg = lastFocusedPkg
        var fallback: View? = null
        for (i in 0 until container.childCount) {
            val row = container.getChildAt(i) as? LinearLayout ?: continue
            for (j in 0 until row.childCount) {
                val child = row.getChildAt(j) ?: continue
                if (!child.isFocusable) continue
                val app = child.tag as? AppEntry
                if (restorePkg != null && app?.packageName == restorePkg) {
                    return child.requestFocus()
                }
                if (fallback == null) fallback = child
            }
        }
        if (fallback != null) return fallback.requestFocus()
        val selectedFilter = filterRow.getChildAt(Filter.values().indexOf(activeFilter))
        return selectedFilter?.requestFocus() ?: false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && currentFocus == null) {
            restoreFocus()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && currentFocus == null) {
            val code = event.keyCode
            if (code == KeyEvent.KEYCODE_DPAD_UP ||
                code == KeyEvent.KEYCODE_DPAD_DOWN ||
                code == KeyEvent.KEYCODE_DPAD_LEFT ||
                code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                code == KeyEvent.KEYCODE_TAB ||
                CleanTVTheme.isConfirmKey(code) ||
                CleanTVTheme.isQuickMenuKey(code)
            ) {
                if (restoreFocus()) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (CleanTVTheme.isQuickMenuKey(keyCode) && event?.repeatCount == 0) {
            val focusedApp = currentFocus?.tag as? AppEntry
            if (focusedApp != null && focusedApp.packageName != "ca.cleantvlauncher.favourites") {
                openAppActions(focusedApp)
                return true
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun finish() {
        super.finish()
        CleanTVTheme.applyPanelTransition(this)
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
