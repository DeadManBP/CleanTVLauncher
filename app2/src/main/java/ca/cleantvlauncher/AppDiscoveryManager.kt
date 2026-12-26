package ca.cleantvlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Build
import java.text.Collator
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Centralized installed-app discovery for the home screen and app-management
 * screens. Results are cached for the process lifetime and invalidated when
 * Android reports that an application package has changed.
 */
object AppDiscoveryManager {

    @Volatile
    private var cachedApps: List<AppEntry>? = null

    @Volatile
    private var receiverRegistered = false

    private val cacheLock = Any()
    private val versionCounter = AtomicLong(1L)

    fun currentVersion(): Long = versionCounter.get()

    /**
     * Register once against the application context, not an Activity, so the
     * listener cannot leak a screen. Each screen refreshes from this cache in
     * onResume; package broadcasts simply invalidate the stale snapshot.
     */
    @Synchronized
    fun ensurePackageChangeListener(context: Context) {
        if (receiverRegistered) return

        val appContext = context.applicationContext
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val externalFilter = IntentFilter().apply {
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                invalidate()
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= 33) {
                appContext.registerReceiver(receiver, packageFilter, Context.RECEIVER_NOT_EXPORTED)
                appContext.registerReceiver(receiver, externalFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(receiver, packageFilter)
                @Suppress("DEPRECATION")
                appContext.registerReceiver(receiver, externalFilter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
            // Discovery still works on devices that restrict dynamic receivers.
        }
    }

    /** Release cached app icons/banners under background memory pressure without bumping state unnecessarily. */
    fun releaseMemoryCache() {
        synchronized(cacheLock) {
            cachedApps = null
        }
    }

    fun invalidate() {
        synchronized(cacheLock) {
            cachedApps = null
            versionCounter.incrementAndGet()
        }
    }

    fun getLaunchableApps(pm: PackageManager, selfPackage: String): List<AppEntry> {
        cachedApps?.let { return it }

        synchronized(cacheLock) {
            cachedApps?.let { return it }
            val discovered = discover(pm, selfPackage)
            cachedApps = discovered
            return discovered
        }
    }

    private fun discover(pm: PackageManager, selfPackage: String): List<AppEntry> {
        // Prefer Leanback activities when a package exposes both TV and
        // standard launcher entries. One package should appear only once.
        val byPackage = LinkedHashMap<String, AppEntry>()
        val categories = listOf(
            Intent.CATEGORY_LEANBACK_LAUNCHER,
            Intent.CATEGORY_LAUNCHER
        )

        for (category in categories) {
            val queryIntent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val found: List<ResolveInfo> = try {
                pm.queryIntentActivities(queryIntent, 0)
            } catch (_: Exception) {
                emptyList()
            }

            for (ri in found) {
                val info = ri.activityInfo ?: continue
                val packageName = info.packageName ?: continue
                if (packageName == selfPackage || byPackage.containsKey(packageName)) continue
                if (!info.applicationInfo.enabled || !info.enabled) continue

                try {
                    val label = ri.loadLabel(pm)?.toString()?.trim()
                        ?.takeIf { it.isNotEmpty() } ?: packageName
                    val icon: Drawable = ri.loadIcon(pm)
                    val iconResource = info.getIconResource()
                    val hasCustomIcon = if (iconResource == 0) {
                        false
                    } else {
                        try {
                            pm.getResourcesForApplication(packageName)
                                .getResourcePackageName(iconResource) == packageName
                        } catch (_: Exception) {
                            false
                        }
                    }
                    val banner: Drawable? = try {
                        info.loadBanner(pm)
                    } catch (_: Exception) {
                        null
                    }
                    val launch = resolveTvLaunchIntent(pm, packageName, info.name, category)

                    byPackage[packageName] = AppEntry(
                        label, packageName, icon, banner, launch, hasCustomIcon
                    )
                } catch (_: Exception) {
                    // A broken/unavailable package must not abort discovery
                    // for every other installed application.
                }
            }
        }

        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }
        return byPackage.values.sortedWith { first, second ->
            collator.compare(first.label, second.label)
        }
    }

    private fun resolveTvLaunchIntent(
        pm: PackageManager,
        packageName: String,
        activityClassName: String,
        discoveredCategory: String
    ): Intent {
        val leanbackIntent = try {
            pm.getLeanbackLaunchIntentForPackage(packageName)
        } catch (_: Exception) {
            null
        }
        if (leanbackIntent != null) {
            return leanbackIntent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        val standardIntent = try {
            pm.getLaunchIntentForPackage(packageName)
        } catch (_: Exception) {
            null
        }
        if (standardIntent != null) {
            return standardIntent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        return Intent(Intent.ACTION_MAIN).apply {
            setClassName(packageName, activityClassName)
            addCategory(discoveredCategory)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }
}

/** Categories shared by the drawer and app-management controls. */
enum class AppCategory(val preferenceValue: String) {
    MEDIA("media"),
    GAMES("games"),
    TOOLS("tools");

    companion object {
        fun fromPreference(value: String?): AppCategory? =
            values().firstOrNull { it.preferenceValue == value }
    }
}

/**
 * Automatic categorization with package-specific rules before broader name
 * matching. Manual overrides are stored separately from discovery metadata,
 * so refreshing the installed-app list never erases user choices.
 */
object AppCategoryClassifier {
    private const val PREF_OVERRIDES = "app_category_overrides"

    fun categoryFor(context: Context, app: AppEntry): AppCategory =
        categoryFor(context.getSharedPreferences(CleanTVTheme.PREFS_NAME, Context.MODE_PRIVATE), app.packageName, app.label)

    fun categoryFor(context: Context, packageName: String, label: String): AppCategory =
        categoryFor(context.getSharedPreferences(CleanTVTheme.PREFS_NAME, Context.MODE_PRIVATE), packageName, label)

    fun categoryFor(prefs: android.content.SharedPreferences, packageName: String, label: String): AppCategory {
        loadOverrides(prefs)[packageName]?.let { return it }

        val pkgLower = packageName.lowercase(Locale.ROOT)
        val labelLower = label.lowercase(Locale.ROOT)
        val compact = (labelLower + " " + pkgLower).replace(Regex("[^a-z0-9]"), "")

        if (pkgLower in setOf(
                "com.google.android.play.games",
                "com.valvesoftware.android.steam.community"
            ) || listOf("game", "arcade", "minecraft", "xbox", "steam")
                .any { it in compact }
        ) return AppCategory.GAMES

        if (pkgLower.contains("sendfilestotv") ||
            pkgLower.contains("filemanager") ||
            pkgLower.contains("file.manager") ||
            listOf("sendfilestotv", "filemanager", "filebrowser", "settings",
                "browser", "utility", "cleaner", "calculator")
                .any { it in compact }
        ) return AppCategory.TOOLS

        val mediaPackages = listOf(
            "netflix", "primevideo", "amazonvideo", "disney", "youtube",
            "tivimate", "plex", "kodi", "spotify", "crunchyroll",
            "fandango", "globaltv", "cbc", "ctv", "bellmedia"
        )
        if (mediaPackages.any { it in pkgLower } ||
            listOf("video", "movie", "music", "stream", "netflix", "disney",
                "plex", "kodi", "youtube", "spotify", "tivimate", "crunchyroll",
                "prime video", "global tv", "cbc gem", "ctv")
                .any { labelLower.contains(it) }
        ) return AppCategory.MEDIA

        return AppCategory.TOOLS
    }

    fun hasManualOverride(context: Context, packageName: String): Boolean =
        hasManualOverride(context.getSharedPreferences(CleanTVTheme.PREFS_NAME, Context.MODE_PRIVATE), packageName)

    fun hasManualOverride(prefs: android.content.SharedPreferences, packageName: String): Boolean =
        loadOverrides(prefs).containsKey(packageName)

    fun saveOverride(context: Context, packageName: String, category: AppCategory?) {
        saveOverride(context.getSharedPreferences(CleanTVTheme.PREFS_NAME, Context.MODE_PRIVATE), packageName, category)
    }

    fun saveOverride(prefs: android.content.SharedPreferences, packageName: String, category: AppCategory?) {
        val overrides = loadOverrides(prefs).toMutableMap()
        if (category == null) overrides.remove(packageName)
        else overrides[packageName] = category

        val encoded = overrides.entries.joinToString(",") {
            "${it.key}=${it.value.preferenceValue}"
        }
        prefs.edit()
            .putString(PREF_OVERRIDES, encoded)
            .apply()
    }

    private fun loadOverrides(prefs: android.content.SharedPreferences): Map<String, AppCategory> {
        val raw = prefs.getString(PREF_OVERRIDES, "")
            .orEmpty()
        if (raw.isBlank()) return emptyMap()

        return raw.split(",").mapNotNull { entry ->
            val separator = entry.lastIndexOf('=')
            if (separator <= 0) return@mapNotNull null
            val packageName = entry.substring(0, separator)
            val category = AppCategory.fromPreference(entry.substring(separator + 1))
                ?: return@mapNotNull null
            packageName to category
        }.toMap()
    }
}
