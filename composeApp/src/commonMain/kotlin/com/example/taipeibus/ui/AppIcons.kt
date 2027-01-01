package com.example.taipeibus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * UI vector icons adapted from Google Material Icons / Material Symbols.
 * Licensed under the Apache License, Version 2.0 (https://fonts.google.com/icons).
 */
object AppIcons {

    val MyLocation: ImageVector by lazy {
        materialIcon("MyLocation") {
            moveTo(12f, 8f)
            curveTo(9.79f, 8f, 8f, 9.79f, 8f, 12f)
            reflectiveCurveTo(9.79f, 16f, 12f, 16f)
            reflectiveCurveTo(16f, 14.21f, 16f, 12f)
            reflectiveCurveTo(14.21f, 8f, 12f, 8f)
            close()
            moveTo(20.94f, 11f)
            curveTo(20.48f, 6.83f, 17.17f, 3.52f, 13f, 3.06f)
            verticalLineTo(1f)
            horizontalLineTo(11f)
            verticalLineTo(3.06f)
            curveTo(6.83f, 3.52f, 3.52f, 6.83f, 3.06f, 11f)
            horizontalLineTo(1f)
            verticalLineTo(13f)
            horizontalLineTo(3.06f)
            curveTo(3.52f, 17.17f, 6.83f, 20.48f, 11f, 20.94f)
            verticalLineTo(23f)
            horizontalLineTo(13f)
            verticalLineTo(20.94f)
            curveTo(17.17f, 20.48f, 20.48f, 17.17f, 20.94f, 13f)
            horizontalLineTo(23f)
            verticalLineTo(11f)
            horizontalLineTo(20.94f)
            close()
            moveTo(12f, 19f)
            curveTo(8.13f, 19f, 5f, 15.87f, 5f, 12f)
            reflectiveCurveTo(8.13f, 5f, 12f, 5f)
            reflectiveCurveTo(19f, 8.13f, 19f, 12f)
            reflectiveCurveTo(15.87f, 19f, 12f, 19f)
            close()
        }
    }

    val LocationSearching: ImageVector by lazy {
        materialIcon("LocationSearching") {
            moveTo(20.94f, 11f)
            curveTo(20.48f, 6.83f, 17.17f, 3.52f, 13f, 3.06f)
            verticalLineTo(1f)
            horizontalLineTo(11f)
            verticalLineTo(3.06f)
            curveTo(6.83f, 3.52f, 3.52f, 6.83f, 3.06f, 11f)
            horizontalLineTo(1f)
            verticalLineTo(13f)
            horizontalLineTo(3.06f)
            curveTo(3.52f, 17.17f, 6.83f, 20.48f, 11f, 20.94f)
            verticalLineTo(23f)
            horizontalLineTo(13f)
            verticalLineTo(20.94f)
            curveTo(17.17f, 20.48f, 20.48f, 17.17f, 20.94f, 13f)
            horizontalLineTo(23f)
            verticalLineTo(11f)
            horizontalLineTo(20.94f)
            close()
            moveTo(12f, 19f)
            curveTo(8.13f, 19f, 5f, 15.87f, 5f, 12f)
            reflectiveCurveTo(8.13f, 5f, 12f, 5f)
            reflectiveCurveTo(19f, 8.13f, 19f, 12f)
            reflectiveCurveTo(15.87f, 19f, 12f, 19f)
            close()
        }
    }

    val PedalBike: ImageVector by lazy {
        materialIcon("PedalBike") {
            // Rider/handlebar top & bicycle wheels + frame (Material PedalBike)
            moveTo(18.18f, 10f)
            lineTo(16.48f, 5.32f)
            curveTo(16.19f, 4.53f, 15.44f, 4f, 14.6f, 4f)
            horizontalLineTo(12f)
            verticalLineTo(6f)
            horizontalLineTo(14.6f)
            lineTo(16.06f, 10f)
            horizontalLineTo(11.24f)
            lineTo(10.88f, 9f)
            horizontalLineTo(12f)
            verticalLineTo(7f)
            horizontalLineTo(7f)
            verticalLineTo(9f)
            horizontalLineTo(8.75f)
            lineTo(10.57f, 14f)
            horizontalLineTo(9.9f)
            curveTo(9.46f, 11.77f, 7.59f, 10.12f, 5.25f, 10.01f)
            curveTo(2.45f, 9.87f, 0f, 12.2f, 0f, 15f)
            curveTo(0f, 17.8f, 2.2f, 20f, 5f, 20f)
            curveTo(7.45f, 20f, 9.44f, 18.31f, 9.9f, 16f)
            horizontalLineTo(14.1f)
            curveTo(14.56f, 18.31f, 16.55f, 20f, 19f, 20f)
            curveTo(21.8f, 20f, 24f, 17.8f, 24f, 15f)
            curveTo(24f, 12.0f, 21.15f, 9.73f, 18.18f, 10f)
            close()
            // Left wheel inner cutout
            moveTo(5f, 18f)
            curveTo(3.35f, 18f, 2f, 16.65f, 2f, 15f)
            reflectiveCurveTo(3.35f, 12f, 5f, 12f)
            reflectiveCurveTo(8f, 13.35f, 8f, 15f)
            reflectiveCurveTo(6.65f, 18f, 5f, 18f)
            close()
            // Frame center triangle cutout
            moveTo(12.7f, 14f)
            lineTo(11.97f, 12f)
            horizontalLineTo(15.49f)
            curveTo(14.66f, 12.63f, 14.18f, 13.27f, 14.1f, 14f)
            horizontalLineTo(12.7f)
            close()
            // Right wheel inner cutout
            moveTo(19f, 18f)
            curveTo(17.35f, 18f, 16f, 16.65f, 16f, 15f)
            reflectiveCurveTo(17.35f, 12f, 19f, 12f)
            reflectiveCurveTo(22f, 13.35f, 22f, 15f)
            reflectiveCurveTo(20.65f, 18f, 19f, 18f)
            close()
        }
    }

    val ElectricBolt: ImageVector by lazy {
        materialIcon("ElectricBolt") {
            moveTo(14.69f, 2.21f)
            lineTo(4.33f, 11.49f)
            curveTo(3.69f, 12.07f, 4.01f, 13.13f, 4.86f, 13.23f)
            lineTo(11.0f, 13.95f)
            lineTo(8.35f, 20.69f)
            curveTo(8.02f, 21.53f, 9.01f, 22.24f, 9.67f, 21.62f)
            lineTo(19.72f, 12.19f)
            curveTo(20.34f, 11.61f, 20.01f, 10.57f, 19.17f, 10.47f)
            lineTo(13.0f, 9.75f)
            lineTo(15.68f, 3.29f)
            curveTo(16.02f, 2.46f, 15.34f, 1.63f, 14.69f, 2.21f)
            close()
        }
    }

    val DarkMode: ImageVector by lazy {
        materialIcon("DarkMode") {
            moveTo(12f, 3f)
            curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
            reflectiveCurveTo(7.03f, 21f, 12f, 21f)
            reflectiveCurveTo(21f, 16.97f, 21f, 12f)
            curveTo(21f, 11.54f, 20.96f, 11.08f, 20.9f, 10.64f)
            curveTo(19.92f, 12.01f, 18.32f, 12.9f, 16.5f, 12.9f)
            curveTo(13.52f, 12.9f, 11.1f, 10.48f, 11.1f, 7.5f)
            curveTo(11.1f, 5.68f, 11.99f, 4.08f, 13.36f, 3.1f)
            curveTo(12.92f, 3.04f, 12.46f, 3f, 12f, 3f)
            close()
        }
    }

    val Cube3d: ImageVector by lazy {
        ImageVector.Builder(
            name = "Cube3d",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 2.5f)
                lineTo(20.5f, 7.25f)
                lineTo(20.5f, 16.75f)
                lineTo(12f, 21.5f)
                lineTo(3.5f, 16.75f)
                lineTo(3.5f, 7.25f)
                close()
                moveTo(12f, 12f)
                lineTo(20.5f, 7.25f)
                moveTo(12f, 12f)
                lineTo(3.5f, 7.25f)
                moveTo(12f, 12f)
                lineTo(12f, 21.5f)
            }
        }.build()
    }

    val Map2d: ImageVector by lazy {
        materialIcon("Map2d") {
            moveTo(20.5f, 3f)
            lineTo(20.34f, 3.03f)
            lineTo(15f, 5.1f)
            lineTo(9f, 3f)
            lineTo(3.36f, 4.9f)
            curveTo(3.15f, 4.97f, 3f, 5.15f, 3f, 5.38f)
            verticalLineTo(20.5f)
            curveTo(3f, 20.78f, 3.22f, 21f, 3.5f, 21f)
            lineTo(3.66f, 20.97f)
            lineTo(9f, 18.9f)
            lineTo(15f, 21f)
            lineTo(20.64f, 19.1f)
            curveTo(20.85f, 19.03f, 21f, 18.85f, 21f, 18.62f)
            verticalLineTo(3.5f)
            curveTo(21f, 3.22f, 20.78f, 3f, 20.5f, 3f)
            close()
            moveTo(15f, 19f)
            lineTo(9f, 16.89f)
            verticalLineTo(5f)
            lineTo(15f, 7.11f)
            verticalLineTo(19f)
            close()
        }
    }

    val Refresh: ImageVector by lazy {
        materialIcon("Refresh") {
            moveTo(17.65f, 6.35f)
            curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
            curveTo(7.58f, 4f, 4.01f, 7.58f, 4.01f, 12f)
            reflectiveCurveTo(7.58f, 20f, 12f, 20f)
            curveTo(15.73f, 20f, 18.84f, 17.45f, 19.73f, 14f)
            horizontalLineTo(17.65f)
            curveTo(16.83f, 16.33f, 14.61f, 18f, 12f, 18f)
            curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
            reflectiveCurveTo(8.69f, 6f, 12f, 6f)
            curveTo(13.66f, 6f, 15.14f, 6.69f, 16.22f, 7.78f)
            lineTo(13f, 11f)
            horizontalLineTo(20f)
            verticalLineTo(4f)
            lineTo(17.65f, 6.35f)
            close()
        }
    }

    val Settings: ImageVector by lazy {
        materialIcon("Settings") {
            moveTo(19.14f, 12.94f)
            curveTo(19.18f, 12.64f, 19.2f, 12.33f, 19.2f, 12f)
            curveTo(19.2f, 11.68f, 19.18f, 11.36f, 19.13f, 11.06f)
            lineTo(21.16f, 9.48f)
            curveTo(21.34f, 9.34f, 21.39f, 9.07f, 21.28f, 8.87f)
            lineTo(19.36f, 5.55f)
            curveTo(19.24f, 5.33f, 18.99f, 5.26f, 18.77f, 5.33f)
            lineTo(16.38f, 6.29f)
            curveTo(15.88f, 5.91f, 15.35f, 5.59f, 14.76f, 5.35f)
            lineTo(14.4f, 2.81f)
            curveTo(14.36f, 2.57f, 14.16f, 2.4f, 13.92f, 2.4f)
            horizontalLineTo(10.08f)
            curveTo(9.84f, 2.4f, 9.65f, 2.57f, 9.61f, 2.81f)
            lineTo(9.25f, 5.35f)
            curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f)
            lineTo(5.24f, 5.33f)
            curveTo(5.02f, 5.25f, 4.77f, 5.33f, 4.65f, 5.55f)
            lineTo(2.74f, 8.87f)
            curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f)
            lineTo(4.89f, 11.06f)
            curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12f)
            curveTo(4.8f, 12.31f, 4.82f, 12.64f, 4.87f, 12.94f)
            lineTo(2.84f, 14.52f)
            curveTo(2.66f, 14.66f, 2.61f, 14.93f, 2.72f, 15.13f)
            lineTo(4.64f, 18.45f)
            curveTo(4.76f, 18.67f, 5.01f, 18.74f, 5.23f, 18.67f)
            lineTo(7.62f, 17.71f)
            curveTo(8.12f, 18.09f, 8.65f, 18.41f, 9.24f, 18.65f)
            lineTo(9.6f, 21.19f)
            curveTo(9.65f, 21.43f, 9.84f, 21.6f, 10.08f, 21.6f)
            horizontalLineTo(13.92f)
            curveTo(14.16f, 21.6f, 14.36f, 21.43f, 14.39f, 21.19f)
            lineTo(14.75f, 18.65f)
            curveTo(15.34f, 18.41f, 15.88f, 18.08f, 16.37f, 17.71f)
            lineTo(18.76f, 18.67f)
            curveTo(18.98f, 18.75f, 19.23f, 18.67f, 19.35f, 18.45f)
            lineTo(21.27f, 15.13f)
            curveTo(21.39f, 14.91f, 21.34f, 14.66f, 21.15f, 14.52f)
            lineTo(19.14f, 12.94f)
            close()
            moveTo(12f, 15.6f)
            curveTo(10.02f, 15.6f, 8.4f, 13.98f, 8.4f, 12f)
            reflectiveCurveTo(10.02f, 8.4f, 12f, 8.4f)
            reflectiveCurveTo(15.6f, 10.02f, 15.6f, 12f)
            reflectiveCurveTo(13.98f, 15.6f, 12f, 15.6f)
            close()
        }
    }

    val ArrowBack: ImageVector by lazy {
        materialIcon("ArrowBack") {
            moveTo(20f, 11f)
            horizontalLineTo(7.83f)
            lineTo(13.42f, 5.41f)
            lineTo(12f, 4f)
            lineTo(4f, 12f)
            lineTo(12f, 20f)
            lineTo(13.41f, 18.59f)
            lineTo(7.83f, 13f)
            horizontalLineTo(20f)
            verticalLineTo(11f)
            close()
        }
    }

    val ChevronRight: ImageVector by lazy {
        materialIcon("ChevronRight") {
            moveTo(10f, 6f)
            lineTo(8.59f, 7.41f)
            lineTo(13.17f, 12f)
            lineTo(8.59f, 16.59f)
            lineTo(10f, 18f)
            lineTo(16f, 12f)
            close()
        }
    }

    val Navigation: ImageVector by lazy {
        materialIcon("Navigation") {
            moveTo(12f, 2f)
            lineTo(4.5f, 20.29f)
            lineTo(5.21f, 21f)
            lineTo(12f, 18f)
            lineTo(18.79f, 21f)
            lineTo(19.5f, 20.29f)
            close()
        }
    }

    val PushPin: ImageVector by lazy {
        materialIcon("PushPin") {
            moveTo(16f, 9f)
            verticalLineTo(4f)
            horizontalLineTo(17f)
            curveTo(17.55f, 4f, 18f, 3.55f, 18f, 3f)
            reflectiveCurveTo(17.55f, 2f, 17f, 2f)
            horizontalLineTo(7f)
            curveTo(6.45f, 2f, 6f, 2.45f, 6f, 3f)
            reflectiveCurveTo(6.45f, 4f, 7f, 4f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            curveTo(8f, 10.66f, 6.66f, 12f, 5f, 12f)
            verticalLineTo(14f)
            horizontalLineTo(10.97f)
            verticalLineTo(21f)
            lineTo(11.97f, 22f)
            lineTo(12.97f, 21f)
            verticalLineTo(14f)
            horizontalLineTo(19f)
            verticalLineTo(12f)
            curveTo(17.34f, 12f, 16f, 10.66f, 16f, 9f)
            close()
        }
    }

    val PushPinOutlined: ImageVector by lazy {
        materialIcon("PushPinOutlined") {
            moveTo(14f, 4f)
            verticalLineTo(9f)
            curveTo(14f, 10.12f, 14.37f, 11.16f, 15f, 12f)
            horizontalLineTo(9f)
            curveTo(9.65f, 11.14f, 10f, 10.1f, 10f, 9f)
            verticalLineTo(4f)
            horizontalLineTo(14f)
            close()
            moveTo(17f, 2f)
            horizontalLineTo(7f)
            curveTo(6.45f, 2f, 6f, 2.45f, 6f, 3f)
            reflectiveCurveTo(6.45f, 4f, 7f, 4f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            curveTo(8f, 10.66f, 6.66f, 12f, 5f, 12f)
            verticalLineTo(14f)
            horizontalLineTo(10.97f)
            verticalLineTo(21f)
            lineTo(11.97f, 22f)
            lineTo(12.97f, 21f)
            verticalLineTo(14f)
            horizontalLineTo(19f)
            verticalLineTo(12f)
            curveTo(17.34f, 12f, 16f, 10.66f, 16f, 9f)
            verticalLineTo(4f)
            horizontalLineTo(17f)
            curveTo(17.55f, 4f, 18f, 3.55f, 18f, 3f)
            reflectiveCurveTo(17.55f, 2f, 17f, 2f)
            close()
        }
    }

    val ZoomOutMap: ImageVector by lazy {
        materialIcon("ZoomOutMap") {
            moveTo(15f, 3f)
            lineTo(17.3f, 5.3f)
            lineTo(14.41f, 8.17f)
            lineTo(15.83f, 9.59f)
            lineTo(18.7f, 6.7f)
            lineTo(21f, 9f)
            verticalLineTo(3f)
            horizontalLineTo(15f)
            close()
            moveTo(3f, 9f)
            lineTo(5.3f, 6.7f)
            lineTo(8.17f, 9.59f)
            lineTo(9.59f, 8.17f)
            lineTo(6.7f, 5.3f)
            lineTo(9f, 3f)
            horizontalLineTo(3f)
            verticalLineTo(9f)
            close()
            moveTo(9f, 21f)
            lineTo(6.7f, 18.7f)
            lineTo(9.59f, 15.83f)
            lineTo(8.17f, 14.41f)
            lineTo(5.3f, 17.3f)
            lineTo(3f, 15f)
            verticalLineTo(21f)
            horizontalLineTo(9f)
            close()
            moveTo(21f, 15f)
            lineTo(18.7f, 17.3f)
            lineTo(15.83f, 14.41f)
            lineTo(14.41f, 15.83f)
            lineTo(17.3f, 18.7f)
            lineTo(15f, 21f)
            horizontalLineTo(21f)
            verticalLineTo(15f)
            close()
        }
    }

    val Close: ImageVector by lazy {
        materialIcon("Close") {
            moveTo(19f, 6.41f)
            lineTo(17.59f, 5f)
            lineTo(12f, 10.59f)
            lineTo(6.41f, 5f)
            lineTo(5f, 6.41f)
            lineTo(10.59f, 12f)
            lineTo(5f, 17.59f)
            lineTo(6.41f, 19f)
            lineTo(12f, 13.41f)
            lineTo(17.59f, 19f)
            lineTo(19f, 17.59f)
            lineTo(13.41f, 12f)
            close()
        }
    }

    val CloudDownload: ImageVector by lazy {
        materialIcon("CloudDownload") {
            moveTo(19.35f, 10.04f)
            curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
            curveTo(9.11f, 4f, 6.6f, 5.64f, 5.35f, 8.04f)
            curveTo(2.34f, 8.36f, 0f, 10.91f, 0f, 14f)
            curveTo(0f, 17.31f, 2.69f, 20f, 6f, 20f)
            horizontalLineTo(19f)
            curveTo(21.76f, 20f, 24f, 17.76f, 24f, 15f)
            curveTo(24f, 12.36f, 21.95f, 10.22f, 19.35f, 10.04f)
            close()
            moveTo(17f, 13f)
            lineTo(12f, 18f)
            lineTo(7f, 13f)
            horizontalLineTo(10f)
            verticalLineTo(9f)
            horizontalLineTo(14f)
            verticalLineTo(13f)
            horizontalLineTo(17f)
            close()
        }
    }

    val Schedule: ImageVector by lazy {
        materialIcon("Schedule") {
            moveTo(11.99f, 2f)
            curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 11.99f, 2f)
            close()
            moveTo(12f, 20f)
            curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
            reflectiveCurveTo(7.58f, 4f, 12f, 4f)
            reflectiveCurveTo(20f, 7.58f, 20f, 12f)
            reflectiveCurveTo(16.42f, 20f, 12f, 20f)
            close()
            moveTo(12.5f, 7f)
            horizontalLineTo(11f)
            verticalLineTo(13f)
            lineTo(16.25f, 16.15f)
            lineTo(17f, 14.92f)
            lineTo(12.5f, 12.25f)
            verticalLineTo(7f)
            close()
        }
    }

    val Search: ImageVector by lazy {
        materialIcon("Search") {
            moveTo(15.5f, 14f)
            horizontalLineTo(14.71f)
            lineTo(14.43f, 13.73f)
            curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f)
            curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
            reflectiveCurveTo(3f, 5.91f, 3f, 9.5f)
            reflectiveCurveTo(5.91f, 16f, 9.5f, 16f)
            curveTo(11.11f, 16f, 12.59f, 15.41f, 13.73f, 14.43f)
            lineTo(14f, 14.71f)
            verticalLineTo(15.5f)
            lineTo(19f, 20.49f)
            lineTo(20.49f, 19f)
            lineTo(15.5f, 14f)
            close()
            moveTo(9.5f, 14f)
            curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
            reflectiveCurveTo(7.01f, 5f, 9.5f, 5f)
            reflectiveCurveTo(14f, 7.01f, 14f, 9.5f)
            reflectiveCurveTo(11.99f, 14f, 9.5f, 14f)
            close()
        }
    }

    val DirectionsBus: ImageVector by lazy {
        materialIcon("DirectionsBus") {
            moveTo(4f, 16f)
            curveTo(4f, 16.88f, 4.39f, 17.67f, 5f, 18.22f)
            verticalLineTo(20f)
            curveTo(5f, 20.55f, 5.45f, 21f, 6f, 21f)
            horizontalLineTo(7f)
            curveTo(7.55f, 21f, 8f, 20.55f, 8f, 20f)
            verticalLineTo(19f)
            horizontalLineTo(16f)
            verticalLineTo(20f)
            curveTo(16f, 20.55f, 16.45f, 21f, 17f, 21f)
            horizontalLineTo(18f)
            curveTo(18.55f, 21f, 19f, 20.55f, 19f, 20f)
            verticalLineTo(18.22f)
            curveTo(19.61f, 17.67f, 20f, 16.88f, 20f, 16f)
            verticalLineTo(6f)
            curveTo(20f, 2.5f, 16.42f, 2f, 12f, 2f)
            reflectiveCurveTo(4f, 2.5f, 4f, 6f)
            verticalLineTo(16f)
            close()
            moveTo(7.5f, 17f)
            curveTo(6.67f, 17f, 6f, 16.33f, 6f, 15.5f)
            reflectiveCurveTo(6.67f, 14f, 7.5f, 14f)
            reflectiveCurveTo(9f, 14.67f, 9f, 15.5f)
            reflectiveCurveTo(8.33f, 17f, 7.5f, 17f)
            close()
            moveTo(16.5f, 17f)
            curveTo(15.67f, 17f, 15f, 16.33f, 15f, 15.5f)
            reflectiveCurveTo(15.67f, 14f, 16.5f, 14f)
            reflectiveCurveTo(18f, 14.67f, 18f, 15.5f)
            reflectiveCurveTo(17.33f, 17f, 16.5f, 17f)
            close()
            moveTo(18f, 11f)
            horizontalLineTo(6f)
            verticalLineTo(6f)
            horizontalLineTo(18f)
            verticalLineTo(11f)
            close()
        }
    }

    val FilterAlt: ImageVector by lazy {
        materialIcon("FilterAlt") {
            moveTo(4.25f, 5.61f)
            curveTo(6.27f, 8.2f, 10f, 13f, 10f, 13f)
            verticalLineTo(19f)
            curveTo(10f, 19.55f, 10.45f, 20f, 11f, 20f)
            horizontalLineTo(13f)
            curveTo(13.55f, 20f, 14f, 19.55f, 14f, 19f)
            verticalLineTo(13f)
            curveTo(14f, 13f, 17.72f, 8.2f, 19.74f, 5.61f)
            curveTo(20.25f, 4.95f, 19.78f, 4f, 18.95f, 4f)
            horizontalLineTo(5.04f)
            curveTo(4.21f, 4f, 3.74f, 4.95f, 4.25f, 5.61f)
            close()
        }
    }

    val Domain: ImageVector by lazy {
        materialIcon("Domain") {
            moveTo(12f, 7f)
            verticalLineTo(3f)
            horizontalLineTo(2f)
            verticalLineTo(21f)
            horizontalLineTo(22f)
            verticalLineTo(7f)
            horizontalLineTo(12f)
            close()
            moveTo(6f, 19f)
            horizontalLineTo(4f)
            verticalLineTo(17f)
            horizontalLineTo(6f)
            verticalLineTo(19f)
            close()
            moveTo(6f, 15f)
            horizontalLineTo(4f)
            verticalLineTo(13f)
            horizontalLineTo(6f)
            verticalLineTo(15f)
            close()
            moveTo(6f, 11f)
            horizontalLineTo(4f)
            verticalLineTo(9f)
            horizontalLineTo(6f)
            verticalLineTo(11f)
            close()
            moveTo(6f, 7f)
            horizontalLineTo(4f)
            verticalLineTo(5f)
            horizontalLineTo(6f)
            verticalLineTo(7f)
            close()
            moveTo(10f, 19f)
            horizontalLineTo(8f)
            verticalLineTo(17f)
            horizontalLineTo(10f)
            verticalLineTo(19f)
            close()
            moveTo(10f, 15f)
            horizontalLineTo(8f)
            verticalLineTo(13f)
            horizontalLineTo(10f)
            verticalLineTo(15f)
            close()
            moveTo(10f, 11f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            horizontalLineTo(10f)
            verticalLineTo(11f)
            close()
            moveTo(10f, 7f)
            horizontalLineTo(8f)
            verticalLineTo(5f)
            horizontalLineTo(10f)
            verticalLineTo(7f)
            close()
            moveTo(20f, 19f)
            horizontalLineTo(12f)
            verticalLineTo(17f)
            horizontalLineTo(14f)
            verticalLineTo(15f)
            horizontalLineTo(12f)
            verticalLineTo(13f)
            horizontalLineTo(14f)
            verticalLineTo(11f)
            horizontalLineTo(12f)
            verticalLineTo(9f)
            horizontalLineTo(20f)
            verticalLineTo(19f)
            close()
            moveTo(18f, 11f)
            horizontalLineTo(16f)
            verticalLineTo(13f)
            horizontalLineTo(18f)
            verticalLineTo(11f)
            close()
            moveTo(18f, 15f)
            horizontalLineTo(16f)
            verticalLineTo(17f)
            horizontalLineTo(18f)
            verticalLineTo(15f)
            close()
        }
    }

    val Subway: ImageVector by lazy {
        materialIcon("Subway") {
            moveTo(12f, 2f)
            curveTo(8f, 2f, 4f, 2.5f, 4f, 6f)
            verticalLineTo(15.5f)
            curveTo(4f, 17.43f, 5.57f, 19f, 7.5f, 19f)
            lineTo(6f, 20.5f)
            verticalLineTo(21f)
            horizontalLineTo(8.23f)
            lineTo(10.23f, 19f)
            horizontalLineTo(14f)
            lineTo(16f, 21f)
            horizontalLineTo(18f)
            verticalLineTo(20.5f)
            lineTo(16.5f, 19f)
            curveTo(18.43f, 19f, 20f, 17.43f, 20f, 15.5f)
            verticalLineTo(6f)
            curveTo(20f, 2.5f, 16.42f, 2f, 12f, 2f)
            close()
            moveTo(7.5f, 17f)
            curveTo(6.67f, 17f, 6f, 16.33f, 6f, 15.5f)
            reflectiveCurveTo(6.67f, 14f, 7.5f, 14f)
            reflectiveCurveTo(9f, 14.67f, 9f, 15.5f)
            reflectiveCurveTo(8.33f, 17f, 7.5f, 17f)
            close()
            moveTo(11f, 11f)
            horizontalLineTo(6f)
            verticalLineTo(6f)
            horizontalLineTo(11f)
            verticalLineTo(11f)
            close()
            moveTo(16.5f, 17f)
            curveTo(15.67f, 17f, 15f, 16.33f, 15f, 15.5f)
            reflectiveCurveTo(15.67f, 14f, 16.5f, 14f)
            reflectiveCurveTo(18f, 14.67f, 18f, 15.5f)
            reflectiveCurveTo(17.33f, 17f, 16.5f, 17f)
            close()
            moveTo(18f, 11f)
            horizontalLineTo(13f)
            verticalLineTo(6f)
            horizontalLineTo(18f)
            verticalLineTo(11f)
            close()
        }
    }

    val ExpandLess: ImageVector by lazy {
        materialIcon("ExpandLess") {
            moveTo(12f, 8f)
            lineTo(6f, 14f)
            lineTo(7.41f, 15.41f)
            lineTo(12f, 10.83f)
            lineTo(16.59f, 15.41f)
            lineTo(18f, 14f)
            close()
        }
    }

    val ExpandMore: ImageVector by lazy {
        materialIcon("ExpandMore") {
            moveTo(16.59f, 8.59f)
            lineTo(12f, 13.17f)
            lineTo(7.41f, 8.59f)
            lineTo(6f, 10f)
            lineTo(12f, 16f)
            lineTo(18f, 10f)
            close()
        }
    }

    val Groups: ImageVector by lazy {
        materialIcon("Groups") {
            moveTo(16f, 11f)
            curveTo(17.66f, 11f, 18.99f, 9.66f, 18.99f, 8f)
            curveTo(18.99f, 6.34f, 17.66f, 5f, 16f, 5f)
            curveTo(14.34f, 5f, 13f, 6.34f, 13f, 8f)
            curveTo(13f, 9.66f, 14.34f, 11f, 16f, 11f)
            close()
            moveTo(8f, 11f)
            curveTo(9.66f, 11f, 10.99f, 9.66f, 10.99f, 8f)
            curveTo(10.99f, 6.34f, 9.66f, 5f, 8f, 5f)
            curveTo(6.34f, 5f, 5f, 6.34f, 5f, 8f)
            curveTo(5f, 9.66f, 6.34f, 11f, 8f, 11f)
            close()
            moveTo(8f, 13f)
            curveTo(5.67f, 13f, 1f, 14.17f, 1f, 16.5f)
            verticalLineTo(19f)
            horizontalLineTo(15f)
            verticalLineTo(16.5f)
            curveTo(15f, 14.17f, 10.33f, 13f, 8f, 13f)
            close()
            moveTo(16f, 13f)
            curveTo(15.71f, 13f, 15.38f, 13.02f, 15.03f, 13.05f)
            curveTo(16.19f, 13.89f, 17f, 15.02f, 17f, 16.5f)
            verticalLineTo(19f)
            horizontalLineTo(23f)
            verticalLineTo(16.5f)
            curveTo(23f, 14.17f, 18.33f, 13f, 16f, 13f)
            close()
        }
    }

    val Layers: ImageVector by lazy {
        materialIcon("Layers") {
            moveTo(11.99f, 18.54f)
            lineTo(4.62f, 12.81f)
            lineTo(3f, 14.07f)
            lineTo(12f, 21.07f)
            lineTo(21f, 14.07f)
            lineTo(19.37f, 12.8f)
            lineTo(11.99f, 18.54f)
            close()
            moveTo(12f, 16f)
            lineTo(19.36f, 10.27f)
            lineTo(21f, 9f)
            lineTo(12f, 2f)
            lineTo(3f, 9f)
            lineTo(4.63f, 10.27f)
            lineTo(12f, 16f)
            close()
        }
    }

    val Star: ImageVector by lazy {
        materialIcon("Star") {
            moveTo(12f, 17.27f)
            lineTo(18.18f, 21f)
            lineTo(16.54f, 13.97f)
            lineTo(22f, 9.24f)
            lineTo(14.81f, 8.63f)
            lineTo(12f, 2f)
            lineTo(9.19f, 8.63f)
            lineTo(2f, 9.24f)
            lineTo(7.46f, 13.97f)
            lineTo(5.82f, 21f)
            close()
        }
    }

    val StarBorder: ImageVector by lazy {
        materialIcon("StarBorder") {
            moveTo(22f, 9.24f)
            lineTo(14.81f, 8.62f)
            lineTo(12f, 2f)
            lineTo(9.19f, 8.63f)
            lineTo(2f, 9.24f)
            lineTo(7.46f, 13.97f)
            lineTo(5.82f, 21f)
            lineTo(12f, 17.27f)
            lineTo(18.18f, 21f)
            lineTo(16.55f, 13.97f)
            lineTo(22f, 9.24f)
            close()
            moveTo(12f, 15.4f)
            lineTo(8.24f, 17.67f)
            lineTo(9.24f, 13.39f)
            lineTo(5.92f, 10.51f)
            lineTo(10.3f, 10.13f)
            lineTo(12f, 6.1f)
            lineTo(13.71f, 10.14f)
            lineTo(18.09f, 10.52f)
            lineTo(14.77f, 13.4f)
            lineTo(15.77f, 17.68f)
            lineTo(12f, 15.4f)
            close()
        }
    }

    val Bookmarks: ImageVector by lazy {
        materialIcon("Bookmarks") {
            moveTo(19f, 18f)
            lineTo(21f, 19f)
            verticalLineTo(3f)
            curveTo(21f, 1.9f, 20.1f, 1f, 19f, 1f)
            horizontalLineTo(8.99f)
            curveTo(7.89f, 1f, 7f, 1.9f, 7f, 3f)
            horizontalLineTo(17f)
            curveTo(18.1f, 3f, 19f, 3.9f, 19f, 5f)
            verticalLineTo(18f)
            close()
            moveTo(15f, 5f)
            horizontalLineTo(5f)
            curveTo(3.9f, 5f, 3f, 5.9f, 3f, 7f)
            verticalLineTo(23f)
            lineTo(10f, 20f)
            lineTo(17f, 23f)
            verticalLineTo(7f)
            curveTo(17f, 5.9f, 16.1f, 5f, 15f, 5f)
            close()
        }
    }

    val LocationOn: ImageVector by lazy {
        materialIcon("LocationOn") {
            moveTo(12f, 2f)
            curveTo(8.13f, 2f, 5f, 5.13f, 5f, 9f)
            curveTo(5f, 14.25f, 12f, 22f, 12f, 22f)
            reflectiveCurveTo(19f, 14.25f, 19f, 9f)
            curveTo(19f, 5.13f, 15.87f, 2f, 12f, 2f)
            close()
            moveTo(12f, 11.5f)
            curveTo(10.62f, 11.5f, 9.5f, 10.38f, 9.5f, 9f)
            reflectiveCurveTo(10.62f, 6.5f, 12f, 6.5f)
            reflectiveCurveTo(14.5f, 7.62f, 14.5f, 9f)
            reflectiveCurveTo(13.38f, 11.5f, 12f, 11.5f)
            close()
        }
    }

    val Add: ImageVector by lazy {
        materialIcon("Add") {
            moveTo(19f, 13f)
            horizontalLineTo(13f)
            verticalLineTo(19f)
            horizontalLineTo(11f)
            verticalLineTo(13f)
            horizontalLineTo(5f)
            verticalLineTo(11f)
            horizontalLineTo(11f)
            verticalLineTo(5f)
            horizontalLineTo(13f)
            verticalLineTo(11f)
            horizontalLineTo(19f)
            verticalLineTo(13f)
            close()
        }
    }

    val Edit: ImageVector by lazy {
        materialIcon("Edit") {
            moveTo(3f, 17.25f)
            verticalLineTo(21f)
            horizontalLineTo(6.75f)
            lineTo(17.81f, 9.94f)
            lineTo(14.06f, 6.19f)
            lineTo(3f, 17.25f)
            close()
            moveTo(20.71f, 7.04f)
            curveTo(21.1f, 6.65f, 21.1f, 6.02f, 20.71f, 5.63f)
            lineTo(18.37f, 3.29f)
            curveTo(17.98f, 2.9f, 17.35f, 2.9f, 16.96f, 3.29f)
            lineTo(15.13f, 5.12f)
            lineTo(18.88f, 8.87f)
            lineTo(20.71f, 7.04f)
            close()
        }
    }

    val Delete: ImageVector by lazy {
        materialIcon("Delete") {
            moveTo(6f, 19f)
            curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f)
            horizontalLineTo(16f)
            curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f)
            verticalLineTo(7f)
            horizontalLineTo(6f)
            verticalLineTo(19f)
            close()
            moveTo(19f, 4f)
            horizontalLineTo(15.5f)
            lineTo(14.5f, 3f)
            horizontalLineTo(9.5f)
            lineTo(8.5f, 4f)
            horizontalLineTo(5f)
            verticalLineTo(6f)
            horizontalLineTo(19f)
            verticalLineTo(4f)
            close()
        }
    }

    val Check: ImageVector by lazy {
        materialIcon("Check") {
            moveTo(9f, 16.17f)
            lineTo(4.83f, 12f)
            lineTo(3.41f, 13.41f)
            lineTo(9f, 19f)
            lineTo(21f, 7f)
            lineTo(19.59f, 5.59f)
            close()
        }
    }

    val Folder: ImageVector by lazy {
        materialIcon("Folder") {
            moveTo(10f, 4f)
            horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2.01f, 4.9f, 2.01f, 6f)
            lineTo(2f, 18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
            horizontalLineTo(20f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
            verticalLineTo(8f)
            curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f)
            horizontalLineTo(12f)
            lineTo(10f, 4f)
            close()
        }
    }

    val History: ImageVector by lazy {
        materialIcon("History") {
            moveTo(13f, 3f)
            curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f)
            horizontalLineTo(1f)
            lineTo(4.89f, 15.89f)
            lineTo(4.96f, 16.03f)
            lineTo(9f, 12f)
            horizontalLineTo(6f)
            curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f)
            reflectiveCurveTo(20f, 8.13f, 20f, 12f)
            reflectiveCurveTo(16.87f, 19f, 13f, 19f)
            curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f)
            lineTo(6.64f, 18.36f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
            curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f)
            reflectiveCurveTo(17.97f, 3f, 13f, 3f)
            close()
            moveTo(12f, 8f)
            verticalLineTo(13f)
            lineTo(16.25f, 15.52f)
            lineTo(17.02f, 14.24f)
            lineTo(13.5f, 12.15f)
            verticalLineTo(8f)
            horizontalLineTo(12f)
            close()
        }
    }

    private inline fun materialIcon(
        name: String,
        pathBlock: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathBuilder = pathBlock,
            )
        }.build()
    }
}
