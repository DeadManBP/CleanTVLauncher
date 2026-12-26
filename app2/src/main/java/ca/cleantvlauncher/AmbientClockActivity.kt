package ca.cleantvlauncher

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View

/**
 * Ambient clock screen opened when idle on Home or previewed from Settings.
 * Consumes the wake-up remote press so returning to Home never clicks a focused tile.
 */
class AmbientClockActivity : Activity() {

    private var scene: AmbientClockScene? = null
    private val wakeHandler = Handler(Looper.getMainLooper())
    private var waking = false
    private val wakeFinishRunnable = Runnable { finish() }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CleanTVTheme.applyKeepScreenAwake(this)
        val built = AmbientClockScene(this)
        scene = built
        setContentView(built.rootView)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    override fun onResume() {
        super.onResume()
        CleanTVTheme.applyKeepScreenAwake(this)
        scene?.start()
    }

    override fun onPause() {
        wakeHandler.removeCallbacks(wakeFinishRunnable)
        scene?.stop()
        super.onPause()
        finish()
    }

    override fun onDestroy() {
        wakeHandler.removeCallbacks(wakeFinishRunnable)
        scene?.stop()
        scene = null
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !waking) {
            waking = true
            // Fallback in case a fast IR pulse misses ACTION_UP.
            wakeHandler.postDelayed(wakeFinishRunnable, 180L)
        } else if (event.action == KeyEvent.ACTION_UP) {
            wakeHandler.removeCallbacks(wakeFinishRunnable)
            finish()
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent?): Boolean {
        finish()
        return true
    }

    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
