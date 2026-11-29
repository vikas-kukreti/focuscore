package com.focuscore.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.focuscore.R

/**
 * Glance home screen widget showing today's top 3 tasks.
 *
 * TODO: read the top 3 tasks for today from libfocuscore (generated UniFFI
 * bindings) or DataStore. Placeholder tasks are shown until the native client
 * is wired.
 */
class TodayGlance : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val textColor = ColorProvider(Color(0xFFE5E7EB))
        val bodyStyle = TextStyle(color = textColor, fontSize = 14.sp)

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(Color(0xFF111827))
                    .padding(16.dp)
            ) {
                Text(
                    text = context.getString(R.string.app_name),
                    style = TextStyle(color = textColor, fontSize = 18.sp)
                )
                Spacer(GlanceModifier.fillMaxWidth().height(8.dp))
                Text(
                    text = context.getString(R.string.today_widget_title),
                    style = TextStyle(color = textColor, fontSize = 16.sp)
                )
                Spacer(GlanceModifier.fillMaxWidth().height(8.dp))
                // Placeholder top 3 tasks for today (wire to native once bindings are generated):
                Text(text = "Review quarterly goals", style = bodyStyle)
                Text(text = "Write weekly report", style = bodyStyle)
                Text(text = "Team sync", style = bodyStyle)
            }
        }
    }
}
