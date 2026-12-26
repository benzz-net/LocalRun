package com.localrun.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Ikon vektor ringan berbasis stroke/fill sederhana agar tidak perlu
 * menambahkan dependency `material-icons-extended` yang membebani ukuran APK.
 */
object LocalRunIcons {

    val Sun: ImageVector by lazy {
        strokeIcon("Sun") {
            // Lingkaran matahari tengah
            moveTo(16f, 12f)
            curveTo(16f, 14.21f, 14.21f, 16f, 12f, 16f)
            curveTo(9.79f, 16f, 8f, 14.21f, 8f, 12f)
            curveTo(8f, 9.79f, 9.79f, 8f, 12f, 8f)
            curveTo(14.21f, 8f, 16f, 9.79f, 16f, 12f)
            close()
            // Sinar 8 arah
            moveTo(12f, 2.5f); lineTo(12f, 4.8f)
            moveTo(12f, 19.2f); lineTo(12f, 21.5f)
            moveTo(2.5f, 12f); lineTo(4.8f, 12f)
            moveTo(19.2f, 12f); lineTo(21.5f, 12f)
            moveTo(5.28f, 5.28f); lineTo(6.9f, 6.9f)
            moveTo(17.1f, 17.1f); lineTo(18.72f, 18.72f)
            moveTo(18.72f, 5.28f); lineTo(17.1f, 6.9f)
            moveTo(6.9f, 17.1f); lineTo(5.28f, 18.72f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            moveTo(20.2f, 14.8f)
            curveTo(19.1f, 15.2f, 17.9f, 15.4f, 16.6f, 15.2f)
            curveTo(12.2f, 14.5f, 9.2f, 10.4f, 9.9f, 6.0f)
            curveTo(10.1f, 4.8f, 10.5f, 3.7f, 11.2f, 2.8f)
            curveTo(6.7f, 3.3f, 3.2f, 7.2f, 3.2f, 11.9f)
            curveTo(3.2f, 16.9f, 7.3f, 21.0f, 12.3f, 21.0f)
            curveTo(16.0f, 21.0f, 19.2f, 18.7f, 20.5f, 15.4f)
            close()
        }
    }

    val MoreVert: ImageVector by lazy {
        fillIcon("MoreVert") {
            // Titik atas
            moveTo(12f, 5f)
            curveTo(12.9f, 5f, 13.6f, 5.7f, 13.6f, 6.6f)
            curveTo(13.6f, 7.5f, 12.9f, 8.2f, 12f, 8.2f)
            curveTo(11.1f, 8.2f, 10.4f, 7.5f, 10.4f, 6.6f)
            curveTo(10.4f, 5.7f, 11.1f, 5f, 12f, 5f)
            close()
            // Titik tengah
            moveTo(12f, 10.4f)
            curveTo(12.9f, 10.4f, 13.6f, 11.1f, 13.6f, 12f)
            curveTo(13.6f, 12.9f, 12.9f, 13.6f, 12f, 13.6f)
            curveTo(11.1f, 13.6f, 10.4f, 12.9f, 10.4f, 12f)
            curveTo(10.4f, 11.1f, 11.1f, 10.4f, 12f, 10.4f)
            close()
            // Titik bawah
            moveTo(12f, 15.8f)
            curveTo(12.9f, 15.8f, 13.6f, 16.5f, 13.6f, 17.4f)
            curveTo(13.6f, 18.3f, 12.9f, 19f, 12f, 19f)
            curveTo(11.1f, 19f, 10.4f, 18.3f, 10.4f, 17.4f)
            curveTo(10.4f, 16.5f, 11.1f, 15.8f, 12f, 15.8f)
            close()
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            // Persegi belakang
            moveTo(9f, 9f)
            lineTo(19f, 9f)
            lineTo(19f, 19f)
            lineTo(9f, 19f)
            close()
            // Sisi depan
            moveTo(15f, 9f)
            lineTo(15f, 5f)
            lineTo(5f, 5f)
            lineTo(5f, 15f)
            lineTo(9f, 15f)
        }
    }

    val ExternalLink: ImageVector by lazy {
        strokeIcon("ExternalLink") {
            moveTo(14f, 5f); lineTo(19f, 5f); lineTo(19f, 10f)
            moveTo(10f, 14f); lineTo(19f, 5f)
            moveTo(19f, 14f); lineTo(19f, 19f); lineTo(5f, 19f); lineTo(5f, 5f); lineTo(10f, 5f)
        }
    }

    val Download: ImageVector by lazy {
        strokeIcon("Download") {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
            moveTo(5f, 19f); lineTo(19f, 19f)
        }
    }

    val EditConfig: ImageVector by lazy {
        strokeIcon("EditConfig") {
            moveTo(4f, 20f); lineTo(8.5f, 19f); lineTo(19.2f, 8.3f)
            lineTo(15.7f, 4.8f); lineTo(5f, 15.5f); close()
            moveTo(13.5f, 7f); lineTo(17f, 10.5f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            moveTo(3.8f, 12f)
            curveTo(3.8f, 7.47f, 7.47f, 3.8f, 12f, 3.8f)
            curveTo(16.53f, 3.8f, 20.2f, 7.47f, 20.2f, 12f)
            curveTo(20.2f, 16.53f, 16.53f, 20.2f, 12f, 20.2f)
            curveTo(8.9f, 20.2f, 6.2f, 18.5f, 4.8f, 15.9f)
            moveTo(12f, 7.5f); lineTo(12f, 12.2f); lineTo(15.2f, 14f)
        }
    }

    val PortTune: ImageVector by lazy {
        strokeIcon("PortTune") {
            moveTo(4f, 8f); lineTo(20f, 8f)
            moveTo(4f, 16f); lineTo(20f, 16f)
            moveTo(9f, 5.5f); lineTo(9f, 10.5f)
            moveTo(15f, 13.5f); lineTo(15f, 18.5f)
        }
    }

    val Terminal: ImageVector by lazy {
        strokeIcon("Terminal") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(7.5f, 9.5f); lineTo(10.5f, 12f); lineTo(7.5f, 14.5f)
            moveTo(12f, 14.5f); lineTo(16.5f, 14.5f)
        }
    }

    val Send: ImageVector by lazy {
        strokeIcon("Send") {
            moveTo(21f, 3f); lineTo(10f, 14f)
            moveTo(21f, 3f); lineTo(14.5f, 21f); lineTo(10f, 14f); lineTo(3f, 9.5f); close()
        }
    }

    private fun strokeIcon(
        name: String,
        pathData: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = pathData
            )
        }.build()
    }

    private fun fillIcon(
        name: String,
        pathData: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathBuilder = pathData
            )
        }.build()
    }
}
