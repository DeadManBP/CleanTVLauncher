package ca.cleantvlauncher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Edit the dock favourites on the TV.
 * Favourites first in dock order, then every other app A–Z.
 */
class FavoritesActivity : Activity() {

    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_favourites)
        findViewById<TextView>(R.id.favourites_kicker).setTextColor(CleanTVTheme.accentColor(this))
        container = findViewById(R.id.favourites_container)
        render(null, null)
    }

    /** Rebuilds the whole list; optionally restores focus to one button. */
    private fun render(focusPkg: String?, focusKind: String?) {
        val all = loadLaunchableApps(packageManager, packageName)
        val byPkg = all.associateBy { it.packageName }
        val favs = loadFavouritePackages(this)
            .filter { byPkg.containsKey(it) }
        container.removeAllViews()
        var focusView: View? = null

        container.addView(sectionHeader("DOCK ORDER  •  ${favs.size} PINNED"))
        if (favs.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "No apps pinned yet. Select ☆ on any app below to add it to the dock."
                textSize = 14f
                setTextColor(CleanTVTheme.textSecondary)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = CleanTVTheme.cardDrawable(this@FavoritesActivity, focused = false, radiusDp = 11)
            })
        }
        for ((index, pkg) in favs.withIndex()) {
            val row = makeRow(byPkg.getValue(pkg), isFav = true, index, favs.size)
            container.addView(row)
            if (pkg == focusPkg) {
                focusView = row.findViewWithTag("fav:$focusKind:$pkg")
            }
        }

        container.addView(sectionHeader("ALL OTHER APPS"))
        for (app in all) {
            if (app.packageName in favs) continue
            val row = makeRow(app, isFav = false, -1, 0)
            container.addView(row)
            if (app.packageName == focusPkg) {
                focusView = row.findViewWithTag("fav:$focusKind:${app.packageName}")
            }
        }
        if (focusView == null) {
            val firstPkg = favs.firstOrNull()
                ?: all.firstOrNull()?.packageName
            if (firstPkg != null) {
                focusView = container.findViewWithTag("fav:star:$firstPkg")
            }
        }
        val target = focusView
        target?.post { target.requestFocus() }
    }

    private fun sectionHeader(text: String): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 11f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.14f
            setTextColor(CleanTVTheme.accentColor(this@FavoritesActivity))
            val p = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            p.topMargin = dp(14)
            p.bottomMargin = dp(8)
            layoutParams = p
        }

    /** One row card: star toggle, icon + name, and up/down controls for favourites. */
    private fun makeRow(app: AppEntry, isFav: Boolean, index: Int, favCount: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = CleanTVTheme.cardDrawable(this@FavoritesActivity, focused = false, radiusDp = 12, selected = isFav)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(7) }
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val star = makePillButton(
            text = if (isFav) "★" else "☆",
            textColor = if (isFav) Color.rgb(255, 211, 77) else CleanTVTheme.textSecondary,
            enabled = true
        ).apply {
            textSize = 22f
            tag = "fav:star:${app.packageName}"
        }
        wireButton(star) { toggleFav(app.packageName) }
        row.addView(star, LinearLayout.LayoutParams(dp(46), dp(42)))

        val icon = ImageView(this).apply {
            setImageDrawable(app.icon)
            val s = dp(38)
            layoutParams = LinearLayout.LayoutParams(s, s).apply {
                marginStart = dp(14)
                marginEnd = dp(14)
            }
        }
        row.addView(icon)

        val label = TextView(this).apply {
            text = app.label
            textSize = 17f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        row.addView(label)

        if (isFav) {
            val canUp = index > 0
            val up = makePillButton("▲", Color.WHITE, canUp).apply {
                textSize = 16f
                tag = "fav:up:${app.packageName}"
            }
            wireButton(up) { moveFav(app.packageName, -1) }
            row.addView(up, LinearLayout.LayoutParams(dp(44), dp(40)).apply { marginEnd = dp(6) })

            val canDown = index < favCount - 1
            val down = makePillButton("▼", Color.WHITE, canDown).apply {
                textSize = 16f
                tag = "fav:down:${app.packageName}"
            }
            wireButton(down) { moveFav(app.packageName, 1) }
            row.addView(down, LinearLayout.LayoutParams(dp(44), dp(40)))
        }
        return row
    }

    private fun makePillButton(text: String, textColor: Int, enabled: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            setTextColor(textColor)
            isFocusable = enabled
            isFocusableInTouchMode = enabled
            alpha = if (enabled) 1f else 0.25f
            background = CleanTVTheme.cardDrawable(this@FavoritesActivity, focused = false, radiusDp = 10)
            setOnFocusChangeListener { view, focused ->
                view.background = CleanTVTheme.cardDrawable(this@FavoritesActivity, focused = focused, radiusDp = 10)
                view.animate().scaleX(if (focused) 1.08f else 1f)
                    .scaleY(if (focused) 1.08f else 1f)
                    .setDuration(110)
                    .start()
            }
        }

    private fun wireButton(view: View, onPress: () -> Unit) {
        view.setOnClickListener { onPress() }
        view.setOnKeyListener { _, keyCode, event ->
            if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        keyCode == KeyEvent.KEYCODE_ENTER) &&
                event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
            ) {
                onPress()
                true
            } else {
                false
            }
        }
    }

    private fun toggleFav(pkg: String) {
        val favs = loadFavouritePackages(this).toMutableList()
        if (favs.contains(pkg)) favs.remove(pkg) else favs.add(pkg)
        saveFavouritePackages(this, favs)
        render(pkg, "star")
    }

    private fun moveFav(pkg: String, delta: Int) {
        val favs = loadFavouritePackages(this).toMutableList()
        val i = favs.indexOf(pkg)
        val j = i + delta
        if (i < 0 || j < 0 || j >= favs.size) return
        val tmp = favs[i]
        favs[i] = favs[j]
        favs[j] = tmp
        saveFavouritePackages(this, favs)
        render(pkg, if (delta < 0) "up" else "down")
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
