package com.focuscore.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Hand-built minimal vector icons so FocusCore stays on `material-icons-core`
 * instead of pulling in the multi-megabyte extended icon pack.
 */
object FocusIcons {
    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "Pause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 5f)
                lineTo(10f, 5f)
                lineTo(10f, 19f)
                lineTo(6f, 19f)
                close()
                moveTo(14f, 5f)
                lineTo(18f, 5f)
                lineTo(18f, 19f)
                lineTo(14f, 19f)
                close()
            }
        }.build()
    }

    val Stop: ImageVector by lazy {
        ImageVector.Builder(
            name = "Stop",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 6f)
                lineTo(18f, 6f)
                lineTo(18f, 18f)
                lineTo(6f, 18f)
                close()
            }
        }.build()
    }

    val MoreVert: ImageVector by lazy {
        ImageVector.Builder(
            name = "MoreVert",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                // Top dot
                moveTo(12f, 4.2f)
                arcTo(1.6f, 1.6f, 0f, true, false, 12f, 7.4f)
                arcTo(1.6f, 1.6f, 0f, true, false, 12f, 4.2f)
                // Middle dot
                moveTo(12f, 10.4f)
                arcTo(1.6f, 1.6f, 0f, true, false, 12f, 13.6f)
                arcTo(1.6f, 1.6f, 0f, true, false, 12f, 10.4f)
                // Bottom dot
                moveTo(12f, 16.6f)
                arcTo(1.6f, 1.6f, 0f, true, false, 12f, 19.8f)
                arcTo(1.6f, 1.6f, 0f, true, false, 12f, 16.6f)
            }
        }.build()
    }

    val Repeat: ImageVector by lazy {
        ImageVector.Builder(
            name = "Repeat",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(17f, 3.5f)
                lineTo(20f, 6.5f)
                lineTo(17f, 9.5f)
                moveTo(20f, 6.5f)
                lineTo(8.5f, 6.5f)
                arcTo(4.5f, 4.5f, 0f, false, false, 4f, 11f)
                lineTo(4f, 12f)

                moveTo(7f, 20.5f)
                lineTo(4f, 17.5f)
                lineTo(7f, 14.5f)
                moveTo(4f, 17.5f)
                lineTo(15.5f, 17.5f)
                arcTo(4.5f, 4.5f, 0f, false, false, 20f, 13f)
                lineTo(20f, 12f)
            }
        }.build()
    }

    val Stats: ImageVector by lazy {
        ImageVector.Builder(
            name = "Stats",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, false, false, 12f, 3.5f)
                moveTo(12f, 3.5f)
                lineTo(12f, 12f)
                lineTo(19f, 16.5f)
            }
        }.build()
    }

    val Today: ImageVector by lazy {
        ImageVector.Builder(
            name = "Today",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 8f)
                arcTo(4f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 16f)
                arcTo(4f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 8f)
                moveTo(12f, 2.5f); lineTo(12f, 4.5f)
                moveTo(12f, 19.5f); lineTo(12f, 21.5f)
                moveTo(2.5f, 12f); lineTo(4.5f, 12f)
                moveTo(19.5f, 12f); lineTo(21.5f, 12f)
                moveTo(5.28f, 5.28f); lineTo(6.7f, 6.7f)
                moveTo(17.3f, 17.3f); lineTo(18.72f, 18.72f)
                moveTo(5.28f, 18.72f); lineTo(6.7f, 17.3f)
                moveTo(17.3f, 6.7f); lineTo(18.72f, 5.28f)
            }
        }.build()
    }

    val Inbox: ImageVector by lazy {
        ImageVector.Builder(
            name = "Inbox",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 6f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 6f, 4f)
                lineTo(18f, 4f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 20f, 6f)
                lineTo(20f, 18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 18f, 20f)
                lineTo(6f, 20f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 4f, 18f)
                close()
                moveTo(4f, 13.5f)
                lineTo(8.5f, 13.5f)
                lineTo(9.8f, 16f)
                lineTo(14.2f, 16f)
                lineTo(15.5f, 13.5f)
                lineTo(20f, 13.5f)
            }
        }.build()
    }

    val Completed: ImageVector by lazy {
        ImageVector.Builder(
            name = "Completed",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 12f, 20.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 12f, 3.5f)
                moveTo(8.5f, 12.2f)
                lineTo(10.8f, 14.5f)
                lineTo(15.7f, 9.6f)
            }
        }.build()
    }

    val Timer: ImageVector by lazy {
        ImageVector.Builder(
            name = "Timer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.5f, 2.5f)
                lineTo(14.5f, 2.5f)
                moveTo(12f, 2.5f)
                lineTo(12f, 5.5f)
                moveTo(12f, 6f)
                arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 21f)
                arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 6f)
                moveTo(12f, 13.5f)
                lineTo(15.2f, 10.3f)
            }
        }.build()
    }

    val TasksTabOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "TasksTabOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.5f, 4f)
                lineTo(17.5f, 4f)
                arcTo(2.5f, 2.5f, 0f, false, true, 20f, 6.5f)
                lineTo(20f, 17.5f)
                arcTo(2.5f, 2.5f, 0f, false, true, 17.5f, 20f)
                lineTo(6.5f, 20f)
                arcTo(2.5f, 2.5f, 0f, false, true, 4f, 17.5f)
                lineTo(4f, 6.5f)
                arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 4f)
                close()
                moveTo(8.3f, 12.2f)
                lineTo(10.8f, 14.7f)
                lineTo(15.8f, 9.4f)
            }
        }.build()
    }

    val TasksTabFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "TasksTabFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                // Outer rounded square
                moveTo(6.5f, 3.5f)
                lineTo(17.5f, 3.5f)
                arcTo(3f, 3f, 0f, false, true, 20.5f, 6.5f)
                lineTo(20.5f, 17.5f)
                arcTo(3f, 3f, 0f, false, true, 17.5f, 20.5f)
                lineTo(6.5f, 20.5f)
                arcTo(3f, 3f, 0f, false, true, 3.5f, 17.5f)
                lineTo(3.5f, 6.5f)
                arcTo(3f, 3f, 0f, false, true, 6.5f, 3.5f)
                close()
                // Inner checkmark cutout
                moveTo(16.6f, 8.7f)
                lineTo(15.1f, 7.3f)
                lineTo(10.7f, 12.1f)
                lineTo(8.7f, 10.1f)
                lineTo(7.3f, 11.5f)
                lineTo(10.7f, 14.9f)
                close()
            }
        }.build()
    }

    val PomodoroTabOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "PomodoroTabOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
            ) {
                moveTo(12f, 4f)
                arcTo(8f, 8f, 0f, true, false, 12f, 20f)
                arcTo(8f, 8f, 0f, true, false, 12f, 4f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 8.8f)
                arcTo(3.2f, 3.2f, 0f, true, false, 12f, 15.2f)
                arcTo(3.2f, 3.2f, 0f, true, false, 12f, 8.8f)
                close()
            }
        }.build()
    }

    val PomodoroTabFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "PomodoroTabFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(12f, 3.2f)
                arcTo(8.8f, 8.8f, 0f, true, false, 12f, 20.8f)
                arcTo(8.8f, 8.8f, 0f, true, false, 12f, 3.2f)
                close()
                moveTo(12f, 6.2f)
                arcTo(5.8f, 5.8f, 0f, true, true, 12f, 17.8f)
                arcTo(5.8f, 5.8f, 0f, true, true, 12f, 6.2f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 8.4f)
                arcTo(3.6f, 3.6f, 0f, true, false, 12f, 15.6f)
                arcTo(3.6f, 3.6f, 0f, true, false, 12f, 8.4f)
                close()
            }
        }.build()
    }

    val SettingsTabOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "SettingsTabOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                lineTo(19.2f, 7.6f)
                lineTo(19.2f, 16.4f)
                lineTo(12f, 20.5f)
                lineTo(4.8f, 16.4f)
                lineTo(4.8f, 7.6f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 9.7f)
                arcTo(2.3f, 2.3f, 0f, true, false, 12f, 14.3f)
                arcTo(2.3f, 2.3f, 0f, true, false, 12f, 9.7f)
                close()
            }
        }.build()
    }

    val SettingsTabFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "SettingsTabFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(12f, 3f)
                lineTo(19.7f, 7.4f)
                lineTo(19.7f, 16.6f)
                lineTo(12f, 21f)
                lineTo(4.3f, 16.6f)
                lineTo(4.3f, 7.4f)
                close()
                moveTo(12f, 9.4f)
                arcTo(2.6f, 2.6f, 0f, true, true, 12f, 14.6f)
                arcTo(2.6f, 2.6f, 0f, true, true, 12f, 9.4f)
                close()
            }
        }.build()
    }

    val Sync: ImageVector by lazy {
        ImageVector.Builder(
            name = "Sync",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(19f, 7.5f)
                arcTo(7.5f, 7.5f, 0f, false, false, 6.2f, 7f)
                moveTo(5f, 4.5f)
                lineTo(5.8f, 7.5f)
                lineTo(8.8f, 6.7f)
                moveTo(5f, 16.5f)
                arcTo(7.5f, 7.5f, 0f, false, false, 17.8f, 17f)
                moveTo(19f, 19.5f)
                lineTo(18.2f, 16.5f)
                lineTo(15.2f, 17.3f)
            }
        }.build()
    }

    val QrCode: ImageVector by lazy {
        ImageVector.Builder(
            name = "QrCode",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
                moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
                moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(14f, 14f); lineTo(16.5f, 14f); lineTo(16.5f, 16.5f); lineTo(14f, 16.5f); close()
                moveTo(17.5f, 14f); lineTo(20f, 14f); lineTo(20f, 16.5f); lineTo(17.5f, 16.5f); close()
                moveTo(14f, 17.5f); lineTo(16.5f, 17.5f); lineTo(16.5f, 20f); lineTo(14f, 20f); close()
                moveTo(17.5f, 17.5f); lineTo(20f, 17.5f); lineTo(20f, 20f); lineTo(17.5f, 20f); close()
            }
        }.build()
    }

    val Bell: ImageVector by lazy {
        ImageVector.Builder(
            name = "Bell",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(18f, 8f)
                arcTo(6f, 6f, 0f, false, false, 6f, 8f)
                curveTo(6f, 15f, 3f, 17f, 3f, 17f)
                lineTo(21f, 17f)
                curveTo(21f, 17f, 18f, 15f, 18f, 8f)
                moveTo(13.73f, 21f)
                arcTo(2f, 2f, 0f, false, true, 10.27f, 21f)
            }
        }.build()
    }

    val Clock: ImageVector by lazy {
        ImageVector.Builder(
            name = "Clock",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 12f, 20.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 12f, 3.5f)
                moveTo(12f, 7.5f)
                lineTo(12f, 12f)
                lineTo(15.5f, 14f)
            }
        }.build()
    }
}
