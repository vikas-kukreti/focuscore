package com.focuscore.widget

import android.content.Context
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
 * Colors use day/night providers so the widget follows the system theme just
 * like the app. Task rows are placeholders until the native client is wired.
 */
class TodayGlance : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val background = ColorProvider(R.color.focuscore_background)
        val onBackground = ColorProvider(R.color.focuscore_on_background)
        val secondary = ColorProvider(R.color.focuscore_on_surface_variant)
        val accent = ColorProvider(R.color.focuscore_primary)

        val titleStyle = TextStyle(color = onBackground, fontSize = 18.sp)
        val bodyStyle = TextStyle(color = secondary, fontSize = 14.sp)
        val captionStyle = TextStyle(color = accent, fontSize = 12.sp)

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(background)
                    .padding(16.dp)
            ) {
                Text(
                    text = context.getString(R.string.app_name),
                    style = titleStyle
                )
                Spacer(GlanceModifier.fillMaxWidth().height(4.dp))
                Text(
                    text = context.getString(R.string.today_widget_title),
                    style = captionStyle
                )
                Spacer(GlanceModifier.fillMaxWidth().height(10.dp))
                // Placeholder top 3 tasks for today (wire to native once bindings are generated):
                Text(text = "Review quarterly goals", style = bodyStyle)
                Spacer(GlanceModifier.fillMaxWidth().height(4.dp))
                Text(text = "Write weekly report", style = bodyStyle)
                Spacer(GlanceModifier.fillMaxWidth().height(4.dp))
                Text(text = "Team sync", style = bodyStyle)
            }
        }
    }
}
