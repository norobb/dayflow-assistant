package com.dayflow.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dayflow.app.core.designsystem.DayflowTheme
import androidx.compose.runtime.mutableStateOf
import com.dayflow.app.integrations.notification.NotificationHelper
import com.dayflow.app.integrations.overlay.DayflowOverlayService
import com.dayflow.app.integrations.overlay.ScreenIntelligenceBubbleService
import com.dayflow.app.ui.navigation.DayflowApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as DayflowApplication

        // A change in the Android settings recreates the activity, so it is picked up here.
        app.applicationScope.launch { runCatching { com.dayflow.app.core.util.adoptAppLocale(app, app.preferencesRepository) } }

        // Start the ambient message-overlay service while the app is in the
        // foreground; starting it from Application.onCreate crashes when the
        // process boots in the background.
        try {
            startService(Intent(this, DayflowOverlayService::class.java))
        } catch (_: Exception) {
            // Background start not permitted right now; overlay resumes next launch.
        }

        // Same rule for the screen-intelligence bubble: it is only started
        // from a foreground context, and only if the user switched it on.
        app.applicationScope.launch {
            val enabled = runCatching {
                app.preferencesRepository.isScreenBubbleEnabled().first()
            }.getOrDefault(false)
            if (enabled) {
                runCatching {
                    startService(Intent(this@MainActivity, ScreenIntelligenceBubbleService::class.java))
                }
            }
        }

        reviewText.value = intent?.getStringExtra(NotificationHelper.EXTRA_REVIEW_TEXT)
        // Only a fresh start counts: not a rotation, not a relaunch from Recents.
        if (savedInstanceState == null) quickAdd.value = isQuickAdd(intent?.action, intent?.flags ?: 0)
        setContent {
            DayflowTheme {
                DayflowApp(
                    app = app,
                    reviewText = reviewText.value,
                    onReviewConsumed = { reviewText.value = null },
                    quickAdd = quickAdd.value,
                    onQuickAddConsumed = { quickAdd.value = false }
                )
            }
        }
    }

    private val reviewText = mutableStateOf<String?>(null)
    private val quickAdd = mutableStateOf(false)

    override fun onStart() {
        super.onStart()
        com.dayflow.app.integrations.overlay.AppVisibility.inForeground.value = true
    }

    override fun onStop() {
        com.dayflow.app.integrations.overlay.AppVisibility.inForeground.value = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(NotificationHelper.EXTRA_REVIEW_TEXT)?.let { reviewText.value = it }
        if (isQuickAdd(intent.action, intent.flags)) quickAdd.value = true
    }

    companion object {
        const val ACTION_QUICK_ADD = "com.dayflow.app.QUICK_ADD"
        const val ACTION_WIDGET_OPEN = "com.dayflow.app.WIDGET_OPEN"

        fun isQuickAdd(action: String?, flags: Int): Boolean =
            action == ACTION_QUICK_ADD && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    }
}
