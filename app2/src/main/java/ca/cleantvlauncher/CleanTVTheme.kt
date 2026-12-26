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

    val bgDeep = Color.rgb(11, 14, 20)
    val panelSurface = Color.argb(242, 17, 21, 29)
    val panelBorder = Color.argb(95, 140, 156, 178)
    val cardSurface = Color.argb(225, 25, 31, 42)
    val cardBorder = Color.argb(125, 76, 90, 110)
    val glassSurface = Color.argb(184, 16, 20, 29)
    val glassBorder = Color.argb(72, 224, 232, 244)
    val dockGlass = Color.argb(228, 13, 17, 24)
    val dockBorder = Color.argb(88, 210, 220, 235)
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
        focused: Boolean = false
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(if (focused) accentFocusFill(context) else glassSurface)
        setStroke(
            dp(context, if (focused) 2 else 1),
            if (focused) accentColor(context) else glassBorder
        )
    }

    fun dockPillDrawable(context: Context): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, 28).toFloat()
        setColor(dockGlass)
        setStroke(dp(context, 1), dockBorder)
    }

    fun cardDrawable(
        context: Context,
        focused: Boolean,
        radiusDp: Int = 12,
        selected: Boolean = false
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(
            when {
                focused -> accentFocusFill(context)
                selected -> Color.argb(235, 31, 39, 52)
                else -> cardSurface
            }
        )
        setStroke(
            dp(context, if (focused || selected) 2 else 1),
            when {
                focused -> accentColor(context)
                selected -> accentSoftBorder(context)
                else -> cardBorder
            }
        )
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
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.0"
    } catch (_: Exception) {
        "2.0"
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
