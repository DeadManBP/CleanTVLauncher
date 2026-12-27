package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class AppLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent?.data?.getQueryParameter("id")?.trim().orEmpty()
        if (pkg.isNotEmpty()) {
            val launch = packageManager.getLeanbackLaunchIntentForPackage(pkg)
                ?: packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(launch) }
            }
        }
        finish()
    }
}
