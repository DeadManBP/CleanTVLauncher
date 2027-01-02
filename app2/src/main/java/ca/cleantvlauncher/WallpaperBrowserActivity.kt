package ca.cleantvlauncher

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.BaseColumns
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Floating Control-Center-style wallpaper browser that actively indexes Downloads,
 * Send Files to TV folders, Pictures, DCIM, and USB storage on Android 11+ TVs
 * and also offers a system document picker fallback.
 */
class WallpaperBrowserActivity : Activity() {
    private val prefs by lazy { getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE) }
    private lateinit var cardSheet: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var countBadge: TextView
    private lateinit var rescanBtn: TextView
    private lateinit var browseFilesBtn: TextView
    private lateinit var permissionBtn: TextView
    private val closed = AtomicBoolean(false)
    private val scanGeneration = AtomicInteger(0)
    private val thumbnailExecutor = Executors.newFixedThreadPool(2)
    private val discoveryExecutor = Executors.newSingleThreadExecutor()
    private var lastKnownPermGranted = false
    private var askedRuntimePerm = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(prefs.getFloat("drawer_dim_amount", 0.36f).coerceIn(0.24f, 0.85f))
        window.setBackgroundDrawableResource(android.R.color.transparent)

        cardSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            isClickable = true
            background = CleanTVTheme.floatingPanelDrawable(
                this@WallpaperBrowserActivity,
                radiusDp = 22,
                alphaPercent = prefs.getInt("drawer_panel_alpha", 93)
            )
            elevation = dp(18).toFloat()
        }

        // Control-Center header row
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(22), dp(15), dp(22), dp(12))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_cc_wallpaper)
            setColorFilter(Color.rgb(225, 232, 242))
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) }
        })
        header.addView(TextView(this).apply {
            text = "Wallpaper"
            textSize = 19f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        countBadge = TextView(this).apply {
            text = "SCANNING"
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.06f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = CleanTVTheme.badgeDrawable(this@WallpaperBrowserActivity, active = false, radiusDp = 7)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(10)
                marginEnd = dp(12)
            }
        }
        header.addView(countBadge)

        header.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f))

        rescanBtn = headerActionPill("Scan Downloads") {
            discoverImagesAsync(triggerMediaScan = true)
        }
        header.addView(rescanBtn, headerPillLayoutParams(marginEndDp = 8))

        browseFilesBtn = headerActionPill("Browse files") {
            openSystemFilePicker()
        }
        header.addView(browseFilesBtn, headerPillLayoutParams(marginEndDp = 0))

        permissionBtn = headerActionPill("Grant access") {
            requestOrOpenPermissionSettings()
        }
        permissionBtn.visibility = View.GONE
        header.addView(permissionBtn, headerPillLayoutParams(marginEndDp = 0).apply { marginStart = dp(8) })

        cardSheet.addView(header)

        cardSheet.addView(View(this).apply {
            setBackgroundColor(Color.argb(34, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val scroll = TopFadeScrollView(this, Color.rgb(14, 16, 22)).apply {
            isSmoothScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            clipChildren = false
            clipToPadding = false
            addView(
                list,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        cardSheet.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        cardSheet.addView(View(this).apply {
            setBackgroundColor(Color.argb(30, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })
        cardSheet.addView(TextView(this).apply {
            text = "Newest images first  ·  Press Back to Close"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.rgb(142, 152, 170))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(10))
        })

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = true
            setOnClickListener { finish() }
        }
        val panelWidth = minOf(dp(780), (resources.displayMetrics.widthPixels * 0.84f).toInt())
        val panelHeight = minOf(dp(468), (resources.displayMetrics.heightPixels * 0.86f).toInt())
        scrim.addView(
            cardSheet,
            FrameLayout.LayoutParams(panelWidth, panelHeight, Gravity.CENTER)
        )
        setContentView(scrim)
        CleanTVTheme.applyPanelTransition(this)

        lastKnownPermGranted = hasStoragePermission()
        updatePermissionButtonVisibility()
        if (!lastKnownPermGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            askedRuntimePerm = true
            requestPermissions(arrayOf(requiredStoragePermission()), REQUEST_STORAGE)
        } else {
            discoverImagesAsync(triggerMediaScan = true)
        }
    }

    override fun onResume() {
        super.onResume()
        val nowGranted = hasStoragePermission()
        if (nowGranted != lastKnownPermGranted) {
            lastKnownPermGranted = nowGranted
            updatePermissionButtonVisibility()
            discoverImagesAsync(triggerMediaScan = true)
        }
    }

    override fun onDestroy() {
        closed.set(true)
        thumbnailExecutor.shutdownNow()
        discoveryExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_STORAGE) {
            lastKnownPermGranted = hasStoragePermission()
            updatePermissionButtonVisibility()
            discoverImagesAsync(triggerMediaScan = lastKnownPermGranted)
        }
    }

    @Deprecated("Receives result from system file picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            importImage(uri)
        }
    }

    private fun headerActionPill(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 11.5f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        maxLines = 1
        isSingleLine = true
        background = CleanTVTheme.floatingSubtleChipDrawable(
            this@WallpaperBrowserActivity,
            focused = false,
            selected = true
        )
        setOnFocusChangeListener { view, focused ->
            view.background = CleanTVTheme.floatingSubtleChipDrawable(
                this@WallpaperBrowserActivity,
                focused = focused,
                selected = true
            )
            CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 110L)
        }
        CleanTVTheme.wireConfirmAction(this, action)
    }

    private fun headerPillLayoutParams(marginEndDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(marginEndDp) }

    private fun updatePermissionButtonVisibility() {
        permissionBtn.visibility = if (hasStoragePermission()) View.GONE else View.VISIBLE
    }

    private fun requiredStoragePermission(): String =
        if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES"
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasStoragePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            checkSelfPermission(requiredStoragePermission()) == PackageManager.PERMISSION_GRANTED

    private fun requestOrOpenPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val perm = requiredStoragePermission()
            if (!askedRuntimePerm || shouldShowRequestPermissionRationale(perm)) {
                askedRuntimePerm = true
                requestPermissions(arrayOf(perm), REQUEST_STORAGE)
                return
            }
        }
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
            )
        } catch (_: Exception) {
            Toast.makeText(this, "Open Android Settings > Apps > Clean TV > Permissions to allow storage.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openSystemFilePicker() {
        val openDocIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png", "image/webp", "image/bmp", "image/*"))
        }
        try {
            startActivityForResult(openDocIntent, REQUEST_PICK_IMAGE)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to ACTION_GET_CONTENT on TV builds without DocumentsUI.
        }
        val getContentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        try {
            startActivityForResult(getContentIntent, REQUEST_PICK_IMAGE)
        } catch (_: Exception) {
            Toast.makeText(this, "System file picker unavailable on this TV; use Scan Downloads after moving images to Download.", Toast.LENGTH_LONG).show()
        }
    }

    private fun discoverImagesAsync(triggerMediaScan: Boolean) {
        val gen = scanGeneration.incrementAndGet()
        countBadge.text = "SCANNING"
        list.removeAllViews()
        list.addView(TextView(this).apply {
            text = "Scanning Downloads, Send Files to TV, Pictures & Gallery…"
            textSize = 14f
            typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(dp(14), dp(16), dp(14), dp(16))
        })

        discoveryExecutor.execute {
            if (closed.get()) return@execute
            if (triggerMediaScan && hasStoragePermission()) {
                triggerMediaScannerOnPublicFolders()
            }
            val images = queryAllImageSources()
            runOnUiThread {
                if (closed.get() || isFinishing || isDestroyed || scanGeneration.get() != gen) return@runOnUiThread
                renderDiscoveredImages(images)
            }
        }
    }

    private fun renderDiscoveredImages(images: List<DiscoveredWallpaper>) {
        list.removeAllViews()
        countBadge.text = "${images.size} ${if (images.size == 1) "IMAGE" else "IMAGES"}"

        if (images.isEmpty()) {
            list.addView(TextView(this).apply {
                text = if (hasStoragePermission()) {
                    "No images found in Downloads or Gallery yet.\n" +
                        "Make sure files end in .jpg, .png, or .webp inside Download/Pictures, select Scan Downloads above, or use Browse files."
                } else {
                    "Storage permission is required to list images in Downloads.\n" +
                        "Select Grant access above, or use Browse files to pick an image directly."
                }
                textSize = 14.5f
                setLineSpacing(dp(3).toFloat(), 1f)
                setTextColor(CleanTVTheme.textSecondary)
                setPadding(dp(16), dp(18), dp(16), dp(18))
                background = CleanTVTheme.floatingGridTileDrawable(this@WallpaperBrowserActivity, focused = false, radiusDp = 13)
            })
            val target = if (permissionBtn.visibility == View.VISIBLE) permissionBtn else browseFilesBtn
            target.post { target.requestFocus() }
            return
        }

        images.forEachIndexed { index, item ->
            val uri = Uri.parse(item.uriString)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                isClickable = true
                setPadding(dp(12), dp(9), dp(14), dp(9))
                background = CleanTVTheme.sideNavItemDrawable(this@WallpaperBrowserActivity, focused = false, active = false)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(92)
                ).apply { bottomMargin = dp(4) }
            }
            val preview = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(136), dp(74))
                clipToOutline = true
                background = CleanTVTheme.cardDrawable(this@WallpaperBrowserActivity, focused = false, radiusDp = 9)
                setImageResource(android.R.drawable.ic_menu_gallery)
            }
            CleanTVTheme.attachOutlineClip(preview, radiusDp = 9)
            loadThumbnailAsync(uri, preview)
            row.addView(preview)

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = item.displayName
                textSize = 15.5f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            textCol.addView(TextView(this).apply {
                text = "Press OK to set as home wallpaper"
                textSize = 11.5f
                setTextColor(CleanTVTheme.textSecondary)
                setPadding(0, dp(2), 0, 0)
            })
            row.addView(textCol)

            row.addView(TextView(this).apply {
                text = item.sourceLabel
                textSize = 9.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.06f
                setTextColor(CleanTVTheme.textSecondary)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = CleanTVTheme.badgeDrawable(this@WallpaperBrowserActivity, active = false, radiusDp = 7)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            })

            row.setOnFocusChangeListener { view, focused ->
                view.background = CleanTVTheme.sideNavItemDrawable(
                    this@WallpaperBrowserActivity,
                    focused = focused,
                    active = false
                )
                CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.02f, durationMs = 110L)
            }
            CleanTVTheme.wireConfirmAction(row) { importImage(uri) }
            list.addView(row)
            if (index == 0) row.tag = "first-image"
        }
        list.post { list.findViewWithTag<View>("first-image")?.requestFocus() }
    }

    /** Ask Android MediaProvider to scan Downloads, Pictures, DCIM, and USB roots so moved images are indexed immediately. */
    @Suppress("DEPRECATION")
    private fun triggerMediaScannerOnPublicFolders() {
        val candidateDirs = linkedMapOf<String, File>()
        fun addRoot(dir: File?) {
            if (dir == null || !dir.exists() || !dir.isDirectory) return
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: dir.absolutePath
            if (!candidateDirs.containsKey(canonical)) {
                candidateDirs[canonical] = dir
            }
        }

        addRoot(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        addRoot(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES))
        addRoot(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM))
        val extRoot = Environment.getExternalStorageDirectory()
        addRoot(File(extRoot, "Download"))
        addRoot(File(extRoot, "Downloads"))
        addRoot(File(extRoot, "SendFilesToTV"))
        addRoot(File("/storage/emulated/0/Download"))
        addRoot(File("/storage/emulated/0/Downloads"))
        addRoot(File("/storage/emulated/0/SendFilesToTV"))

        File("/storage").listFiles()?.forEach { vol ->
            if (vol.isDirectory && vol.name != "emulated" && vol.name != "self") {
                addRoot(vol)
                addRoot(File(vol, "Download"))
                addRoot(File(vol, "Downloads"))
                addRoot(File(vol, "Pictures"))
            }
        }

        val scanPaths = LinkedHashSet<String>()
        candidateDirs.values.forEach { dir ->
            scanPaths.add(dir.absolutePath)
        }
        candidateDirs.values.forEach { dir ->
            collectImagePathsRecursive(dir, depth = 0, maxDepth = 3, out = scanPaths, limit = 250)
        }

        if (scanPaths.isEmpty()) return
        val latch = CountDownLatch(scanPaths.size)
        try {
            MediaScannerConnection.scanFile(
                applicationContext,
                scanPaths.toTypedArray(),
                null
            ) { _, _ -> latch.countDown() }
            latch.await(900L, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            // Continue directly to MediaStore + file queries even if scanner callback times out.
        }
    }

    private fun collectImagePathsRecursive(
        dir: File,
        depth: Int,
        maxDepth: Int,
        out: MutableSet<String>,
        limit: Int
    ) {
        if (depth > maxDepth || out.size >= limit) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (out.size >= limit) break
            if (child.isDirectory) {
                if (!WallpaperDiscoveryPolicy.isIgnoredDirectoryName(child.name)) {
                    out.add(child.absolutePath)
                    collectImagePathsRecursive(child, depth + 1, maxDepth, out, limit)
                }
            } else if (child.isFile && child.canRead() && WallpaperDiscoveryPolicy.isSupportedImageName(child.name)) {
                out.add(child.absolutePath)
            }
        }
    }

    private fun queryAllImageSources(): List<DiscoveredWallpaper> {
        val collected = mutableListOf<DiscoveredWallpaper>()
        if (hasStoragePermission()) {
            queryMediaStoreImages(collected)
            queryMediaStoreFiles(collected)
            queryMediaStoreDownloads(collected)
        }
        queryDirectPublicFiles(collected)
        return WallpaperDiscoveryPolicy.mergeAndSort(collected)
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreImages(out: MutableList<DiscoveredWallpaper>) {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val cols = mutableListOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cols.add(MediaStore.MediaColumns.RELATIVE_PATH)
        }
        try {
            contentResolver.query(
                collection,
                cols.toTypedArray(),
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC, ${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(BaseColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val addIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    if (idIdx < 0) continue
                    val id = cursor.getLong(idIdx)
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx) else null
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: dataPath?.substringAfterLast('/')
                        ?: "Image"
                    if (name.startsWith(".")) continue
                    val mod = maxOf(
                        if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                        if (addIdx >= 0) cursor.getLong(addIdx) else 0L
                    )
                    val uriStr = ContentUris.withAppendedId(collection, id).toString()
                    val source = WallpaperDiscoveryPolicy.sourceLabelForPath(relPath ?: dataPath)
                    out.add(
                        DiscoveredWallpaper(
                            uriString = uriStr,
                            displayName = name,
                            sourceLabel = source,
                            modifiedEpochSec = mod,
                            dedupKey = WallpaperDiscoveryPolicy.canonicalDedupKey(dataPath, relPath, name, uriStr)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Fall through cleanly to secondary discovery queries.
        }
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreFiles(out: MutableList<DiscoveredWallpaper>) {
        val collection = MediaStore.Files.getContentUri("external")
        val cols = mutableListOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cols.add(MediaStore.MediaColumns.RELATIVE_PATH)
        }
        try {
            contentResolver.query(
                collection,
                cols.toTypedArray(),
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(BaseColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val addIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    if (idIdx < 0) continue
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx) else null
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: dataPath?.substringAfterLast('/')
                        ?: continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (!WallpaperDiscoveryPolicy.isSupportedImageMimeOrName(mime, name)) continue

                    val id = cursor.getLong(idIdx)
                    val mod = maxOf(
                        if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                        if (addIdx >= 0) cursor.getLong(addIdx) else 0L
                    )
                    val uriStr = ContentUris.withAppendedId(collection, id).toString()
                    val source = WallpaperDiscoveryPolicy.sourceLabelForPath(relPath ?: dataPath)
                    out.add(
                        DiscoveredWallpaper(
                            uriString = uriStr,
                            displayName = name,
                            sourceLabel = source,
                            modifiedEpochSec = mod,
                            dedupKey = WallpaperDiscoveryPolicy.canonicalDedupKey(dataPath, relPath, name, uriStr)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Ignore provider-specific column or permission rejections.
        }
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreDownloads(out: MutableList<DiscoveredWallpaper>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val cols = arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DATA
        )
        try {
            contentResolver.query(
                collection,
                cols,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(BaseColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val addIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)

                while (cursor.moveToNext()) {
                    if (idIdx < 0) continue
                    val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx) else "Download/"
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: dataPath?.substringAfterLast('/')
                        ?: continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (!WallpaperDiscoveryPolicy.isSupportedImageMimeOrName(mime, name)) continue

                    val id = cursor.getLong(idIdx)
                    val mod = maxOf(
                        if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                        if (addIdx >= 0) cursor.getLong(addIdx) else 0L
                    )
                    val uriStr = ContentUris.withAppendedId(collection, id).toString()
                    out.add(
                        DiscoveredWallpaper(
                            uriString = uriStr,
                            displayName = name,
                            sourceLabel = "DOWNLOADS",
                            modifiedEpochSec = mod,
                            dedupKey = WallpaperDiscoveryPolicy.canonicalDedupKey(dataPath, relPath, name, uriStr)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Downloads table may restrict cross-app rows depending on OEM scoped storage rules.
        }
    }

    @Suppress("DEPRECATION")
    private fun queryDirectPublicFiles(out: MutableList<DiscoveredWallpaper>) {
        val roots = linkedMapOf<String, File>()
        fun addRoot(dir: File?) {
            if (dir == null || !dir.exists() || !dir.isDirectory) return
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: dir.absolutePath
            if (!roots.containsKey(canonical)) {
                roots[canonical] = dir
            }
        }

        addRoot(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        addRoot(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES))
        addRoot(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM))
        val ext = Environment.getExternalStorageDirectory()
        addRoot(File(ext, "Download"))
        addRoot(File(ext, "Downloads"))
        addRoot(File(ext, "SendFilesToTV"))
        addRoot(File("/storage/emulated/0/Download"))
        addRoot(File("/storage/emulated/0/Downloads"))
        addRoot(File("/storage/emulated/0/SendFilesToTV"))

        File("/storage").listFiles()?.forEach { vol ->
            if (vol.isDirectory && vol.name != "emulated" && vol.name != "self") {
                addRoot(vol)
            }
        }

        roots.values.forEach { root ->
            collectDirectWallpapers(root, depth = 0, maxDepth = 3, out = out)
        }
    }

    private fun collectDirectWallpapers(
        dir: File,
        depth: Int,
        maxDepth: Int,
        out: MutableList<DiscoveredWallpaper>
    ) {
        if (depth > maxDepth) return
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (file.isDirectory) {
                if (!WallpaperDiscoveryPolicy.isIgnoredDirectoryName(file.name)) {
                    collectDirectWallpapers(file, depth + 1, maxDepth, out)
                }
            } else if (file.isFile && file.canRead() && WallpaperDiscoveryPolicy.isSupportedImageName(file.name)) {
                val uriStr = Uri.fromFile(file).toString()
                val canonical = runCatching { file.canonicalPath }.getOrNull() ?: file.absolutePath
                out.add(
                    DiscoveredWallpaper(
                        uriString = uriStr,
                        displayName = file.name,
                        sourceLabel = WallpaperDiscoveryPolicy.sourceLabelForPath(canonical),
                        modifiedEpochSec = file.lastModified() / 1000L,
                        dedupKey = canonical.lowercase(Locale.ROOT)
                    )
                )
            }
        }
    }

    private fun loadThumbnailAsync(uri: Uri, target: ImageView) {
        thumbnailExecutor.execute {
            if (closed.get()) return@execute
            val bmp: Bitmap? = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
                    try {
                        contentResolver.loadThumbnail(uri, android.util.Size(272, 148), null)
                    } catch (_: Exception) {
                        null
                    } ?: decodeSampledUri(uri, 272, 148)
                } else {
                    decodeSampledUri(uri, 272, 148)
                }
            } catch (_: Exception) {
                null
            }
            if (bmp != null && !closed.get()) {
                runOnUiThread {
                    if (!closed.get() && !isFinishing && !isDestroyed) {
                        target.setImageBitmap(bmp)
                    }
                }
            }
        }
    }

    private fun decodeSampledUri(uri: Uri, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun importImage(uri: Uri) {
        try {
            val temp = File(filesDir, "selected-wallpaper.tmp")
            val destination = File(filesDir, "selected-wallpaper")
            contentResolver.openInputStream(uri).use { input ->
                if (input == null) {
                    Toast.makeText(this, "Could not open image.", Toast.LENGTH_SHORT).show()
                    return
                }
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            }
            if (destination.exists()) {
                destination.delete()
            }
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
            destination.setLastModified(System.currentTimeMillis())
            prefs.edit()
                .putString("wallpaper_file_path", destination.absolutePath)
                .remove("wallpaper_uri")
                .apply()
            Toast.makeText(this, "Wallpaper updated", Toast.LENGTH_SHORT).show()
            setResult(Activity.RESULT_OK)
            finish()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not import selected image.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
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

    companion object {
        private const val REQUEST_STORAGE = 4105
        private const val REQUEST_PICK_IMAGE = 4106
    }
}
