package ca.cleantvlauncher

import android.content.Context
import android.content.pm.PackageInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue

/**
 * Shared visual tokens and surface builders for CleanTV 2.0.
 * Keeps the dark gunmetal glass aesthetic consistent across every screen
 * while dynamically applying the user's chosen accent colour.
 */
object CleanTVTheme {
    const val PREFS_NAME = "clean_tv_prefs"
    const val KEY_THEME_ACCENT = "theme_accent"
    const val KEY_DYNAMIC_GLOW = "dynamic_app_glow"
    const val KEY_REDUCED_MOTION = "reduced_motion"
    const val KEY_IDLE_CLOCK_MINUTES = "idle_clock_minutes"
    const val KEY_KEEP_SCREEN_AWAKE = KeepAwakePolicy.PREF_KEY
    const val KEY_HOME_LAYOUT = "home_layout_mode"
    const val KEY_QUICK_STRIP = "home_quick_strip"
    const val KEY_HERO_STYLE = "hero_style"
    const val KEY_SHOW_BRAND_LOGO = "show_brand_logo"
    const val KEY_SHOW_NETWORK_PILL = "show_network_pill"

    val bgDeep = Color.rgb(11, 14, 20)
    val panelSurface = Color.argb(242, 17, 21, 29)
    val panelBorder = Color.argb(95, 140, 156, 178)
    val cardSurface = Color.argb(225, 25, 31, 42)
    val cardBorder = Color.argb(125, 76, 90, 110)
    val glassSurface = Color.argb(176, 14, 18, 26)
    val glassBorder = Color.argb(76, 224, 232, 244)
    val dockGlass = Color.argb(214, 12, 15, 22)
    val dockBorder = Color.argb(92, 210, 220, 235)
    val dividerColor = Color.argb(58, 255, 255, 255)

    val textPrimary = Color.WHITE
    val textSecondary = Color.rgb(172, 182, 198)
    val textMuted = Color.rgb(122, 133, 150)

    val statusOkBg = Color.rgb(22, 44, 38)
    val statusOkStroke = Color.rgb(54, 108, 84)
    val statusOkText = Color.rgb(126, 214, 164)

    val statusWarnBg = Color.rgb(52, 35, 24)
    val statusWarnStroke = Color.rgb(128, 82, 48)
    val statusWarnText = Color.rgb(242, 178, 108)

    fun accentKey(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME_ACCENT, "crimson") ?: "crimson"

    fun homeLayoutMode(context: Context): HomeLayoutMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HOME_LAYOUT, null)
        return HomeLayoutMode.fromPref(raw)
    }

    fun quickStripMode(context: Context): QuickStripMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUICK_STRIP, null)
        return QuickStripMode.fromPref(raw)
    }

    fun heroStyle(context: Context): HeroStyle {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_HERO_STYLE, null)
        val legacyVisible = prefs.getBoolean("hero_visible", true)
        return HeroStyle.fromPref(raw, legacyVisible)
    }

    fun isBrandLogoVisible(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_BRAND_LOGO, true)

    fun isNetworkPillVisible(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_NETWORK_PILL, true)

    fun isDynamicGlowEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DYNAMIC_GLOW, true)

    fun isReducedMotionEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REDUCED_MOTION, false)

    fun idleClockMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_IDLE_CLOCK_MINUTES, 0)

    fun isKeepScreenAwakeEnabled(context: Context): Boolean =
        KeepAwakePolicy.isEnabled(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    fun applyKeepScreenAwake(activity: android.app.Activity) {
        if (isKeepScreenAwakeEnabled(activity)) {
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun accentColor(context: Context): Int = when (accentKey(context)) {
        "blue" -> Color.rgb(66, 158, 245)
        "green" -> Color.rgb(58, 192, 138)
        else -> Color.rgb(220, 56, 74)
    }

    fun accentFocusFill(context: Context): Int = when (accentKey(context)) {
        "blue" -> Color.argb(238, 22, 43, 68)
        "green" -> Color.argb(238, 20, 50, 42)
        else -> Color.argb(238, 56, 22, 32)
    }

    fun accentSoftBorder(context: Context): Int = when (accentKey(context)) {
        "blue" -> Color.argb(120, 66, 158, 245)
        "green" -> Color.argb(120, 58, 192, 138)
        else -> Color.argb(120, 220, 56, 74)
    }

    fun glassPanelDrawable(
        context: Context,
        radiusDp: Int = 20,
        focused: Boolean = false,
        accentOverride: Int? = null
    ): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, radiusDp).toFloat()
        val accent = accentOverride ?: accentColor(context)
        val fill = if (focused) {
            if (accentOverride != null) ArtworkColorSampler.darkCardGradientFromAccent(accent).first
            else accentFocusFill(context)
        } else {
            glassSurface
        }
        val stroke = when {
            focused -> accent
            accentOverride != null -> ArtworkColorSampler.withAlpha(accentOverride, 132)
            else -> glassBorder
        }
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            setStroke(dp(context, if (focused) 2 else 1), stroke)
        }
        return withTopSpecularSheen(context, base, radiusPx, topAlpha = if (focused) 34 else 22)
    }

    fun dockPillDrawable(context: Context, radiusDp: Int = 22): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, radiusDp).toFloat()
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.argb(182, 15, 17, 23))
            setStroke(dp(context, 1), Color.argb(92, 240, 244, 252))
        }
        return withTopSpecularSheen(context, base, radiusPx, topAlpha = 26)
    }

    fun navCapsuleDrawable(context: Context, radiusDp: Int = 22): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, radiusDp).toFloat()
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.argb(178, 12, 14, 19))
            setStroke(dp(context, 1), Color.argb(72, 235, 240, 248))
        }
        return withTopSpecularSheen(context, base, radiusPx, topAlpha = 20)
    }

    fun sideNavItemDrawable(
        context: Context,
        focused: Boolean,
        active: Boolean
    ): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, 13).toFloat()
        val accent = accentColor(context)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(
                when {
                    focused -> ArtworkColorSampler.withAlpha(accent, 96)
                    active -> ArtworkColorSampler.withAlpha(accent, 42)
                    else -> Color.TRANSPARENT
                }
            )
            if (focused) {
                setStroke(dp(context, 2), accent)
            } else if (active) {
                setStroke(dp(context, 1), ArtworkColorSampler.withAlpha(accent, 145))
            }
        }
    }

    fun heroOpenPillDrawable(
        context: Context,
        focused: Boolean,
        accentOverride: Int? = null
    ): android.graphics.drawable.Drawable {
        val accent = accentOverride ?: accentColor(context)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 99).toFloat()
            setColor(
                if (focused) ArtworkColorSampler.withAlpha(accent, 215)
                else Color.argb(148, 16, 19, 26)
            )
            setStroke(
                dp(context, if (focused) 2 else 1),
                if (focused) Color.argb(235, 255, 224, 228) else Color.argb(115, 255, 255, 255)
            )
        }
    }

    fun bannerFocusFrameDrawable(
        context: Context,
        focused: Boolean,
        radiusDp: Int = 14,
        accentOverride: Int? = null
    ): GradientDrawable {
        val accent = accentOverride ?: accentColor(context)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(
                dp(context, if (focused) 3 else 1),
                if (focused) accent else Color.argb(56, 255, 255, 255)
            )
        }
    }

    fun floatingControlSheetDrawable(context: Context): GradientDrawable =
        floatingPanelDrawable(context, radiusDp = 20, alphaPercent = 93)

    fun floatingPanelDrawable(
        context: Context,
        radiusDp: Int = 20,
        alphaPercent: Int = 93
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        val alpha = (alphaPercent.coerceIn(78, 99) * 255) / 100
        setColor(Color.argb(alpha, 14, 16, 22))
        setStroke(dp(context, 1), Color.argb(82, 220, 228, 242))
    }

    fun floatingGridTileDrawable(
        context: Context,
        focused: Boolean,
        radiusDp: Int = 14,
        accentOverride: Int? = null
    ): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, radiusDp).toFloat()
        val accent = accentOverride ?: accentColor(context)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(
                if (focused) ArtworkColorSampler.withAlpha(accent, 88)
                else Color.TRANSPARENT
            )
            if (focused) {
                setStroke(dp(context, 2), accent)
            } else {
                setStroke(dp(context, 1), Color.argb(24, 255, 255, 255))
            }
        }
    }

    fun floatingSubtleChipDrawable(
        context: Context,
        focused: Boolean,
        selected: Boolean
    ): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, 13).toFloat()
        val accent = accentColor(context)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(
                when {
                    focused -> ArtworkColorSampler.withAlpha(accent, 110)
                    selected -> Color.argb(46, 255, 255, 255)
                    else -> Color.TRANSPARENT
                }
            )
            if (focused) {
                setStroke(dp(context, 2), accent)
            } else if (selected) {
                setStroke(dp(context, 1), Color.argb(95, 255, 255, 255))
            }
        }
    }

    fun cardDrawable(
        context: Context,
        focused: Boolean,
        radiusDp: Int = 12,
        selected: Boolean = false,
        accentOverride: Int? = null
    ): android.graphics.drawable.Drawable {
        val radiusPx = dp(context, radiusDp).toFloat()
        val accent = accentOverride ?: accentColor(context)
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(
                when {
                    focused && accentOverride != null ->
                        ArtworkColorSampler.darkCardGradientFromAccent(accent).first
                    focused -> accentFocusFill(context)
                    selected -> Color.argb(228, 28, 34, 46)
                    else -> Color.argb(214, 18, 22, 30)
                }
            )
            setStroke(
                dp(context, if (focused || selected) 2 else 1),
                when {
                    focused -> accent
                    selected -> ArtworkColorSampler.withAlpha(accent, 145)
                    else -> Color.argb(72, 220, 228, 242)
                }
            )
        }
        return if (focused) withTopSpecularSheen(context, base, radiusPx, topAlpha = 34) else base
    }

    private fun withTopSpecularSheen(
        context: Context,
        base: GradientDrawable,
        radiusPx: Float,
        topAlpha: Int
    ): android.graphics.drawable.LayerDrawable {
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(topAlpha, 255, 255, 255), Color.TRANSPARENT)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
        }
        return android.graphics.drawable.LayerDrawable(arrayOf(base, sheen)).apply {
            setLayerInset(1, dp(context, 1), dp(context, 1), dp(context, 1), dp(context, 16))
        }
    }

    fun animateFocusScale(
        view: android.view.View,
        focused: Boolean,
        focusScale: Float = 1.06f,
        durationMs: Long = 135L
    ) {
        view.animate().cancel()
        val reduced = isReducedMotionEnabled(view.context)
        val scale = if (focused) focusScale else 1f
        val anim = view.animate()
            .scaleX(scale)
            .scaleY(scale)
            .setDuration(if (reduced) 75L else durationMs)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.35f))
        if (!reduced) {
            anim.withLayer()
        }
        anim.start()
    }

    fun attachOutlineClip(view: android.view.View, radiusDp: Int) {
        val radiusPx = dp(view.context, radiusDp).toFloat()
        view.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: android.view.View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    @Suppress("DEPRECATION")
    fun applyPanelTransition(activity: android.app.Activity) {
        if (!isReducedMotionEnabled(activity)) {
            activity.overridePendingTransition(R.anim.panel_enter, R.anim.panel_exit)
        }
    }

    fun chipDrawable(context: Context, focused: Boolean, selected: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 20).toFloat()
            setColor(
                when {
                    focused -> accentFocusFill(context)
                    selected -> Color.rgb(34, 42, 56)
                    else -> Color.rgb(23, 29, 39)
                }
            )
            setStroke(
                dp(context, if (focused || selected) 2 else 1),
                when {
                    focused || selected -> accentColor(context)
                    else -> Color.rgb(74, 88, 108)
                }
            )
        }

    fun overlaySheetDrawable(
        context: Context,
        leftCornerDp: Int = 24,
        alphaPercent: Int = 95
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        val r = dp(context, leftCornerDp).toFloat()
        cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        val alpha = (alphaPercent.coerceIn(75, 100) * 255) / 100
        setColor(Color.argb(alpha, 16, 20, 28))
        setStroke(dp(context, 1), accentSoftBorder(context))
    }

    fun badgeDrawable(context: Context, active: Boolean, radiusDp: Int = 8): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            if (active) {
                setColor(accentFocusFill(context))
                setStroke(dp(context, 1), accentColor(context))
            } else {
                setColor(Color.argb(180, 34, 42, 56))
                setStroke(dp(context, 1), Color.argb(110, 120, 134, 156))
            }
        }

    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun installedVersionCode(context: Context): Long = try {
        val info: PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    } catch (_: Exception) {
        1L
    }

    fun installedVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "3.0"
    } catch (_: Exception) {
        "3.0"
    }

    fun isConfirmKey(keyCode: Int): Boolean = RemoteInputKeys.isConfirmKey(keyCode)

    fun isQuickMenuKey(keyCode: Int): Boolean = RemoteInputKeys.isQuickMenuKey(keyCode)

    /**
     * Wire immediate ACTION_DOWN activation for TV remotes (supporting DPAD_CENTER,
     * ENTER, NUMPAD_ENTER, and gamepad select keys) plus standard touch click fallback.
     */
    fun wireConfirmAction(view: android.view.View, action: () -> Unit) {
        view.setOnClickListener { action() }
        view.setOnKeyListener { v, keyCode, event ->
            if (isConfirmKey(keyCode)) {
                when (event.action) {
                    android.view.KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            v.isPressed = true
                            action()
                        }
                        true
                    }
                    android.view.KeyEvent.ACTION_UP -> {
                        v.isPressed = false
                        true
                    }
                    else -> true
                }
            } else {
                false
            }
        }
    }
}

object RemoteInputKeys {
    fun isConfirmKey(keyCode: Int): Boolean =
        keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A ||
            keyCode == android.view.KeyEvent.KEYCODE_BUTTON_SELECT

    fun isQuickMenuKey(keyCode: Int): Boolean =
        keyCode == android.view.KeyEvent.KEYCODE_MENU ||
            keyCode == android.view.KeyEvent.KEYCODE_INFO ||
            keyCode == android.view.KeyEvent.KEYCODE_BOOKMARK ||
            keyCode == android.view.KeyEvent.KEYCODE_BUTTON_X ||
            keyCode == android.view.KeyEvent.KEYCODE_BUTTON_Y
}
