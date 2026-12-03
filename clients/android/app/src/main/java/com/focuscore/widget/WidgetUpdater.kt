package com.focuscore.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Requests a widget refresh without blocking the caller. Glance's `updateAll`
 * must run off the main thread when it is triggered from data changes.
 */
object WidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            // No widget placed (or a broker error) must never crash the app.
            runCatching { TodayGlance().updateAll(app) }
        }
    }
}
