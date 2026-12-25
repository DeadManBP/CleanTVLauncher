package ca.cleantvlauncher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Choose which installed apps appear in the App Drawer. Nothing is uninstalled. */
class HiddenAppsActivity : Activity() {

    private lateinit var list: LinearLayout
    private lateinit var count: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(38), dp(26), dp(38), dp(24))
            setBackgroundResource(R.drawable.wallpaper_gradient)
        }
        root.addView(TextView(this).apply {
            text = "CLEANTV  /  APP VISIBILITY"
            textSize = 11f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.accentColor(this@HiddenAppsActivity))
        })
        root.addView(TextView(this).apply {
            text = "Hide apps"
            textSize = 34f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(2), 0, dp(2))
        })
        root.addView(TextView(this).apply {
            text = "Hidden apps disappear from All Apps and its categories. They stay installed, and dock favourites stay available."
            textSize = 14f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, 0, 0, dp(8))
        })
        count = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.accentColor(this@HiddenAppsActivity))
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(count)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            clipChildren = false
            clipToPadding = false
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(TextView(this).apply {
            text = "BACK  /  RETURN"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, dp(12), 0, 0)
        })
        setContentView(root)
        render()
    }

    private fun render(focusPackage: String? = null) {
        list.removeAllViews()
        val apps = loadLaunchableApps(packageManager, packageName)
        val hidden = loadHiddenPackages(this).toMutableSet()
        count.text = "${hidden.size} hidden  •  ${(apps.size - hidden.size).coerceAtLeast(0)} visible"
        var focusTarget: View? = null
        apps.forEach { app ->
            val isHidden = app.packageName in hidden
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(8), dp(14), dp(8))
                isFocusable = true
                isFocusableInTouchMode = true
                isClickable = true
                background = CleanTVTheme.cardDrawable(this@HiddenAppsActivity, focused = false, radiusDp = 12)
                contentDescription = "${app.label}, ${if (isHidden) "hidden" else "visible"}. Press to toggle."
                setOnClickListener { toggle(app.packageName) }
                setOnKeyListener { _, keyCode, event ->
                    if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) &&
                        event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
                    ) {
                        toggle(app.packageName)
                        true
                    } else false
                }
                onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                    view.background = CleanTVTheme.cardDrawable(this@HiddenAppsActivity, focused = focused, radiusDp = 12)
                    view.animate().scaleX(if (focused) 1.015f else 1f)
                        .scaleY(if (focused) 1.015f else 1f)
                        .setDuration(110)
                        .start()
                }
            }

            row.addView(ImageView(this).apply {
                setImageDrawable(app.icon)
                alpha = if (isHidden) 0.45f else 1f
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(14) }
            })

            row.addView(TextView(this).apply {
                text = app.label
                textSize = 17f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                setTextColor(if (isHidden) CleanTVTheme.textSecondary else Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            row.addView(TextView(this).apply {
                text = if (isHidden) "HIDDEN" else "VISIBLE"
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.08f
                setTextColor(if (isHidden) CleanTVTheme.statusWarnText else CleanTVTheme.statusOkText)
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (isHidden) CleanTVTheme.statusWarnBg else CleanTVTheme.statusOkBg)
                    setStroke(dp(1), if (isHidden) CleanTVTheme.statusWarnStroke else CleanTVTheme.statusOkStroke)
                }
            })

            list.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { bottomMargin = dp(7) })
            if (app.packageName == focusPackage) focusTarget = row
        }
        val target = focusTarget ?: list.getChildAt(0)
        target?.post { target.requestFocus() }
    }

    private fun toggle(pkg: String) {
        val hidden = loadHiddenPackages(this).toMutableSet()
        if (!hidden.add(pkg)) hidden.remove(pkg)
        saveHiddenPackages(this, hidden)
        render(pkg)
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
