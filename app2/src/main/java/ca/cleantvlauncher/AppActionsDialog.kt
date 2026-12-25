package ca.cleantvlauncher

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Dependency-free DPAD quick-action sheet for any installed app tile
 * (opened via Menu key or long-press OK on the Dock or App Drawer).
 */
object AppActionsDialog {

    fun show(
        activity: Activity,
        app: AppEntry,
        onLaunch: () -> Unit,
        onChanged: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.68f)
            setBackgroundDrawableResource(android.R.color.transparent)
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 24), dp(activity, 22), dp(activity, 24), dp(activity, 18))
            background = CleanTVTheme.overlaySheetDrawable(activity, leftCornerDp = 20, alphaPercent = 98).apply {
                val r = dp(activity, 20).toFloat()
                cornerRadius = r
            }
            elevation = dp(activity, 20).toFloat()
            isClickable = true
        }

        fun rebuild(focusTag: String?) {
            container.removeAllViews()

            // Header with icon + name
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(activity, 14))
            }
            header.addView(ImageView(activity).apply {
                setImageDrawable(app.icon)
                layoutParams = LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 44)).apply {
                    marginEnd = dp(activity, 14)
                }
            })
            val titleCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(TextView(activity).apply {
                text = app.label
                textSize = 20f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            titleCol.addView(TextView(activity).apply {
                text = app.packageName
                textSize = 11f
                setTextColor(CleanTVTheme.textMuted)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            header.addView(titleCol)
            container.addView(header)

            fun addAction(
                key: String,
                title: String,
                subtitle: String,
                badge: String? = null,
                active: Boolean = false,
                onClick: () -> Unit
            ) {
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(activity, 15), dp(activity, 11), dp(activity, 15), dp(activity, 11))
                    isFocusable = true
                    isFocusableInTouchMode = true
                    isClickable = true
                    tag = key
                    background = CleanTVTheme.cardDrawable(activity, focused = false, radiusDp = 11, selected = active)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 8) }
                }

                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                textCol.addView(TextView(activity).apply {
                    text = title
                    textSize = 15f
                    typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    setTextColor(Color.WHITE)
                })
                textCol.addView(TextView(activity).apply {
                    text = subtitle
                    textSize = 12f
                    setTextColor(CleanTVTheme.textSecondary)
                })
                card.addView(textCol)

                if (!badge.isNullOrBlank()) {
                    card.addView(TextView(activity).apply {
                        text = badge
                        textSize = 10f
                        letterSpacing = 0.08f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(if (active) Color.WHITE else CleanTVTheme.textSecondary)
                        setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4))
                        background = CleanTVTheme.badgeDrawable(activity, active = active, radiusDp = 8)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginStart = dp(activity, 10) }
                    })
                }

                card.setOnFocusChangeListener { view, focused ->
                    view.background = CleanTVTheme.cardDrawable(activity, focused = focused, radiusDp = 11, selected = active)
                    view.animate().scaleX(if (focused) 1.02f else 1f)
                        .scaleY(if (focused) 1.02f else 1f)
                        .setDuration(100)
                        .start()
                }
                card.setOnClickListener { onClick() }
                card.setOnKeyListener { _, keyCode, event ->
                    if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) &&
                        event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
                    ) {
                        onClick()
                        true
                    } else false
                }
                container.addView(card)
            }

            val isPinned = app.packageName in loadFavouritePackages(activity)
            val isHidden = app.packageName in loadHiddenPackages(activity)
            val category = AppCategoryClassifier.categoryFor(activity, app)

            addAction(
                "launch",
                "Open ${app.label}",
                "Launch app now"
            ) {
                dialog.dismiss()
                onLaunch()
            }

            addAction(
                "pin",
                if (isPinned) "Remove from Home dock" else "Pin to Home dock",
                if (isPinned) "Remove from your pinned favourites bar" else "Add this app to your Home dock",
                badge = if (isPinned) "PINNED" else null,
                active = isPinned
            ) {
                val favs = loadFavouritePackages(activity).toMutableList()
                if (isPinned) favs.remove(app.packageName) else favs.add(app.packageName)
                saveFavouritePackages(activity, favs)
                onChanged()
                rebuild("pin")
            }

            addAction(
                "category",
                "Drawer category",
                "Cycle Media, Games, or Tools filter tab",
                badge = category.name,
                active = AppCategoryClassifier.hasManualOverride(activity, app.packageName)
            ) {
                val next = when (category) {
                    AppCategory.MEDIA -> AppCategory.GAMES
                    AppCategory.GAMES -> AppCategory.TOOLS
                    AppCategory.TOOLS -> AppCategory.MEDIA
                }
                AppCategoryClassifier.saveOverride(activity, app.packageName, next)
                onChanged()
                rebuild("category")
            }

            addAction(
                "hide",
                if (isHidden) "Show in All Apps" else "Hide from All Apps",
                if (isHidden) "Make visible in the App Drawer again" else "Hide from the App Drawer without uninstalling",
                badge = if (isHidden) "HIDDEN" else "VISIBLE",
                active = isHidden
            ) {
                val hidden = loadHiddenPackages(activity).toMutableSet()
                if (isHidden) hidden.remove(app.packageName) else hidden.add(app.packageName)
                saveHiddenPackages(activity, hidden)
                onChanged()
                rebuild("hide")
            }

            addAction(
                "app-info",
                "Android App Info",
                "Force stop, clear cache, or uninstall in Android TV Settings"
            ) {
                dialog.dismiss()
                try {
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.packageName}")
                        )
                    )
                } catch (_: Exception) {
                    Toast.makeText(activity, "App Info unavailable on this TV.", Toast.LENGTH_SHORT).show()
                }
            }

            container.addView(TextView(activity).apply {
                text = "BACK  /  CLOSE"
                textSize = 11f
                letterSpacing = 0.12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(CleanTVTheme.textMuted)
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 8), 0, 0)
            })

            val focusView = focusTag?.let { container.findViewWithTag<View>(it) } ?: container.findViewWithTag("launch")
            focusView?.post { focusView.requestFocus() }
        }

        val rootFrame = android.widget.FrameLayout(activity).apply {
            isFocusable = false
            isClickable = true
            setOnClickListener { dialog.dismiss() }
            addView(
                container,
                android.widget.FrameLayout.LayoutParams(
                    minOf(dp(activity, 460), (activity.resources.displayMetrics.widthPixels * 0.56f).toInt()),
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
        }

        dialog.setContentView(rootFrame)
        dialog.setOnKeyListener { _, keyCode, event ->
            if ((keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) &&
                event.action == KeyEvent.ACTION_UP
            ) {
                dialog.dismiss()
                true
            } else false
        }
        rebuild("launch")
        dialog.show()
    }

    private fun dp(activity: Activity, value: Int): Int = CleanTVTheme.dp(activity, value)
}
