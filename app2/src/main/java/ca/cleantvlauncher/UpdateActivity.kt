package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Right-side CleanTV 2.0 Software Update panel.
 * Checks GitHub Releases, downloads the matching APK, and launches the TV's
 * package installer directly with zero PC or Steam Deck required.
 */
class UpdateActivity : Activity() {

    private enum class UiState {
        CHECKING,
        UP_TO_DATE,
        AVAILABLE,
        DOWNLOADING,
        NEEDS_PERMISSION,
        READY_TO_INSTALL,
        ERROR
    }

    private var state = UiState.CHECKING
    private var availableRelease: ReleaseInfo? = null
    private var latestKnown: ReleaseInfo? = null
    private var statusDetail: String = "Checking GitHub Releases…"
    private val busy = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private var lastActionAt = 0L

    private lateinit var statusCard: LinearLayout
    private lateinit var statusBadge: TextView
    private lateinit var statusMessage: TextView
    private lateinit var notesCard: LinearLayout
    private lateinit var notesBody: TextView
    private lateinit var primaryButton: LinearLayout
    private lateinit var primaryTitle: TextView
    private lateinit var primaryDesc: TextView
    private lateinit var checkButton: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.58f)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = true
            setOnClickListener { finish() }
        }
        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(28), dp(26), dp(28), dp(22))
        }

        side.addView(TextView(this).apply {
            text = "CLEANTV  /  SOFTWARE UPDATE"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.16f
            setTextColor(CleanTVTheme.accentColor(this@UpdateActivity))
        })
        side.addView(TextView(this).apply {
            text = "CleanTV Updates"
            textSize = 30f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(3), 0, dp(2))
        })
        side.addView(TextView(this).apply {
            text = "Download and install signed CleanTV 2.0 updates directly on your TV."
            textSize = 13f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, 0, 0, dp(14))
        })

        // Installed build info card
        val isDev = packageName.endsWith(".dev")
        val installedCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = CleanTVTheme.cardDrawable(this@UpdateActivity, focused = false, radiusDp = 11)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        installedCard.addView(TextView(this).apply {
            text = "INSTALLED VERSION"
            textSize = 10f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.textMuted)
        })
        installedCard.addView(TextView(this).apply {
            text = "${CleanTVTheme.installedVersionName(this@UpdateActivity)}  ·  Build ${CleanTVTheme.installedVersionCode(this@UpdateActivity)}"
            textSize = 17f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(3), 0, dp(2))
        })
        installedCard.addView(TextView(this).apply {
            text = "Channel: ${if (isDev) "Development ($packageName)" else "Release ($packageName)"}"
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
        })
        side.addView(installedCard)

        // Status card
        statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        statusBadge = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.10f
        }
        statusMessage = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, 0)
        }
        statusCard.addView(statusBadge)
        statusCard.addView(statusMessage)
        side.addView(statusCard)

        // Release notes card (shown when a release is found)
        notesCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = CleanTVTheme.cardDrawable(this@UpdateActivity, focused = false, radiusDp = 11)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
            visibility = View.GONE
        }
        notesCard.addView(TextView(this).apply {
            text = "RELEASE DETAILS"
            textSize = 10f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.textMuted)
        })
        notesBody = TextView(this).apply {
            textSize = 13f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(4), 0, 0)
        }
        notesCard.addView(notesBody)
        side.addView(notesCard)

        // Primary action card
        primaryTitle = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        primaryDesc = TextView(this).apply {
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(2), 0, 0)
        }
        primaryButton = makeCardButton(primaryTitle, primaryDesc) { onPrimaryAction() }
        side.addView(primaryButton)

        // Secondary check again button
        val checkTitle = TextView(this).apply {
            text = "Check again"
            textSize = 15f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val checkDesc = TextView(this).apply {
            text = "Query DeadManBP/CleanTVLauncher on GitHub Releases"
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(2), 0, 0)
        }
        checkButton = makeCardButton(checkTitle, checkDesc) { startCheck() }
        side.addView(checkButton)

        val sysTitle = TextView(this).apply {
            text = "Device & app diagnostics"
            textSize = 15f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val sysDesc = TextView(this).apply {
            text = "View Android version, Wi-Fi status, and build info"
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(2), 0, 0)
        }
        side.addView(makeCardButton(sysTitle, sysDesc) {
            val now = SystemClock.uptimeMillis()
            if (now - lastActionAt >= 450L) {
                lastActionAt = now
                startActivity(Intent(this, SystemInformationActivity::class.java))
            }
        })

        side.addView(TextView(this).apply {
            text = "BACK  /  CLOSE"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.12f
            setTextColor(CleanTVTheme.textMuted)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipChildren = false
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            background = CleanTVTheme.overlaySheetDrawable(this@UpdateActivity, leftCornerDp = 22, alphaPercent = 96)
            elevation = dp(18).toFloat()
            addView(side, ViewGroup.LayoutParams(-1, -2))
        }
        val width = minOf(dp(520), (resources.displayMetrics.widthPixels * 0.48f).toInt())
        scrim.addView(scroll, FrameLayout.LayoutParams(width, -1, Gravity.END))
        setContentView(scrim)

        renderState()
        startCheck()
    }

    override fun onResume() {
        super.onResume()
        if (state == UiState.NEEDS_PERMISSION && AppUpdateManager.canInstallPackages(this)) {
            state = UiState.READY_TO_INSTALL
            statusDetail = "Install permission granted. Ready to install the downloaded update."
            renderState()
        }
    }

    override fun onDestroy() {
        cancelled.set(true)
        super.onDestroy()
    }

    private fun makeCardButton(titleView: TextView, descView: TextView, action: () -> Unit): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(11), dp(15), dp(11))
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            background = CleanTVTheme.cardDrawable(this@UpdateActivity, focused = false, radiusDp = 11)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }
        card.addView(titleView)
        card.addView(descView)
        card.setOnFocusChangeListener { view, focused ->
            view.background = CleanTVTheme.cardDrawable(this@UpdateActivity, focused = focused, radiusDp = 11)
            view.animate().scaleX(if (focused) 1.02f else 1f)
                .scaleY(if (focused) 1.02f else 1f)
                .setDuration(110)
                .start()
        }
        card.setOnClickListener { action() }
        card.setOnKeyListener { _, keyCode, event ->
            if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) &&
                event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
            ) {
                action()
                true
            } else false
        }
        return card
    }

    private fun renderState() {
        val isPositive = state == UiState.UP_TO_DATE || state == UiState.READY_TO_INSTALL
        val isWarning = state == UiState.NEEDS_PERMISSION || state == UiState.ERROR

        statusCard.background = GradientDrawable().apply {
            cornerRadius = dp(11).toFloat()
            when {
                isPositive -> {
                    setColor(CleanTVTheme.statusOkBg)
                    setStroke(dp(1), CleanTVTheme.statusOkStroke)
                }
                isWarning -> {
                    setColor(CleanTVTheme.statusWarnBg)
                    setStroke(dp(1), CleanTVTheme.statusWarnStroke)
                }
                else -> {
                    setColor(CleanTVTheme.cardSurface)
                    setStroke(dp(1), CleanTVTheme.accentSoftBorder(this@UpdateActivity))
                }
            }
        }
        statusBadge.setTextColor(
            when {
                isPositive -> CleanTVTheme.statusOkText
                isWarning -> CleanTVTheme.statusWarnText
                else -> CleanTVTheme.accentColor(this)
            }
        )
        statusBadge.text = when (state) {
            UiState.CHECKING -> "CHECKING"
            UiState.UP_TO_DATE -> "UP TO DATE"
            UiState.AVAILABLE -> "UPDATE AVAILABLE"
            UiState.DOWNLOADING -> "DOWNLOADING"
            UiState.NEEDS_PERMISSION -> "PERMISSION REQUIRED"
            UiState.READY_TO_INSTALL -> "READY TO INSTALL"
            UiState.ERROR -> "CHECK FAILED"
        }
        statusMessage.text = statusDetail

        val release = availableRelease ?: latestKnown
        if (release != null) {
            notesCard.visibility = View.VISIBLE
            notesBody.text = "${release.title} (${release.tagName})\nAsset: ${release.assetName}\n\n${release.notes}"
        } else {
            notesCard.visibility = View.GONE
        }

        when (state) {
            UiState.AVAILABLE -> {
                val r = availableRelease!!
                primaryButton.visibility = View.VISIBLE
                primaryTitle.text = "Download & install ${r.tagName}"
                primaryDesc.text = "Downloads ${r.assetName} (${formatMb(r.sizeBytes)}) and opens the TV installer"
                primaryButton.post { primaryButton.requestFocus() }
            }
            UiState.NEEDS_PERMISSION -> {
                primaryButton.visibility = View.VISIBLE
                primaryTitle.text = "Allow CleanTV to install updates"
                primaryDesc.text = "Opens Android TV permission settings once so CleanTV can install APKs"
                primaryButton.post { primaryButton.requestFocus() }
            }
            UiState.READY_TO_INSTALL -> {
                primaryButton.visibility = View.VISIBLE
                primaryTitle.text = "Install downloaded update"
                primaryDesc.text = "Open Android's installer prompt and click Install"
                primaryButton.post { primaryButton.requestFocus() }
            }
            UiState.DOWNLOADING -> {
                primaryButton.visibility = View.GONE
            }
            else -> {
                primaryButton.visibility = View.GONE
                checkButton.post { checkButton.requestFocus() }
            }
        }
    }

    private fun onPrimaryAction() {
        when (state) {
            UiState.AVAILABLE -> availableRelease?.let { startDownloadAndInstall(it) }
            UiState.NEEDS_PERMISSION -> {
                if (!AppUpdateManager.openInstallPermissionSettings(this)) {
                    statusDetail = "Open Android TV Settings > Apps > Security & restrictions > Unknown sources and enable CleanTV."
                    renderState()
                }
            }
            UiState.READY_TO_INSTALL -> launchInstaller()
            else -> startCheck()
        }
    }

    private fun startCheck() {
        if (!busy.compareAndSet(false, true)) return
        cancelled.set(false)
        state = UiState.CHECKING
        availableRelease = null
        statusDetail = "Checking GitHub Releases for CleanTV 2.0…"
        renderState()
        Thread {
            val result = AppUpdateManager.checkForUpdate(this)
            runOnUiThread {
                busy.set(false)
                if (isFinishing || isDestroyed || cancelled.get()) return@runOnUiThread
                when (result) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        availableRelease = result.release
                        latestKnown = result.release
                        state = UiState.AVAILABLE
                        statusDetail = "New build available: ${result.release.title} (Build ${result.release.versionCode}, installed Build ${result.installedCode})."
                    }
                    is UpdateCheckResult.UpToDate -> {
                        availableRelease = null
                        latestKnown = result.latest
                        state = UiState.UP_TO_DATE
                        statusDetail = if (result.latest != null) {
                            "CleanTV is up to date (Build ${result.installedCode} · latest ${result.latest.tagName})."
                        } else {
                            "No newer CleanTV 2.0 releases published yet (installed Build ${result.installedCode})."
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        state = UiState.ERROR
                        statusDetail = "${result.message}. Make sure the TV is connected to Wi-Fi."
                    }
                }
                renderState()
            }
        }.start()
    }

    private fun startDownloadAndInstall(release: ReleaseInfo) {
        if (!busy.compareAndSet(false, true)) return
        cancelled.set(false)
        state = UiState.DOWNLOADING
        statusDetail = "Starting download of ${release.assetName}…"
        renderState()
        Thread {
            try {
                AppUpdateManager.downloadReleaseApk(this, release, cancelled) { downloaded, total ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed || cancelled.get()) return@runOnUiThread
                        val pct = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else -1
                        statusDetail = if (pct >= 0) {
                            "Downloading ${release.assetName}… $pct% (${formatMb(downloaded)} / ${formatMb(total)})"
                        } else {
                            "Downloading ${release.assetName}… ${formatMb(downloaded)}"
                        }
                        statusMessage.text = statusDetail
                    }
                }
                runOnUiThread {
                    busy.set(false)
                    if (!isFinishing && !isDestroyed && !cancelled.get()) {
                        launchInstaller()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    busy.set(false)
                    if (isFinishing || isDestroyed || cancelled.get()) return@runOnUiThread
                    state = UiState.ERROR
                    statusDetail = "Download failed: ${e.message ?: "Network error"}"
                    renderState()
                }
            }
        }.start()
    }

    private fun launchInstaller() {
        when (val result = AppUpdateManager.triggerApkInstall(this)) {
            InstallTriggerResult.LaunchedInstaller -> {
                state = UiState.READY_TO_INSTALL
                statusDetail = "Installer opened. Confirm Install on the TV prompt."
                renderState()
            }
            InstallTriggerResult.NeedsUnknownSourcesPermission -> {
                state = UiState.NEEDS_PERMISSION
                statusDetail = "Allow CleanTV to install updates once, then press Back to install."
                renderState()
            }
            is InstallTriggerResult.Failed -> {
                state = UiState.ERROR
                statusDetail = result.message
                renderState()
            }
        }
    }

    private fun formatMb(bytes: Long): String =
        if (bytes <= 0L) "APK"
        else String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            cancelled.set(true)
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Back closes the update panel")
    override fun onBackPressed() {
        cancelled.set(true)
        finish()
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
