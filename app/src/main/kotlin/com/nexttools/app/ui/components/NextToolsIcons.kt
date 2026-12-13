package com.nexttools.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Iconos vectoriales nativos ligeros para evitar añadir 15 MB de material-icons-extended al APK.
 */
object NextToolsIcons {

  val HardwareChip: ImageVector by lazy {
    ImageVector.Builder(
        name = "HardwareChip",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 2f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(6f, 6f)
          lineTo(18f, 6f)
          lineTo(18f, 18f)
          lineTo(6f, 18f)
          close()
          moveTo(9f, 9f)
          lineTo(15f, 9f)
          lineTo(15f, 15f)
          lineTo(9f, 15f)
          close()
          moveTo(9f, 2f)
          lineTo(9f, 6f)
          moveTo(15f, 2f)
          lineTo(15f, 6f)
          moveTo(9f, 18f)
          lineTo(9f, 22f)
          moveTo(15f, 18f)
          lineTo(15f, 22f)
          moveTo(2f, 9f)
          lineTo(6f, 9f)
          moveTo(2f, 15f)
          lineTo(6f, 15f)
          moveTo(18f, 9f)
          lineTo(22f, 9f)
          moveTo(18f, 15f)
          lineTo(22f, 15f)
        }
      }
      .build()
  }

  val CompassSensors: ImageVector by lazy {
    ImageVector.Builder(
        name = "CompassSensors",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 2f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(12f, 2f)
          curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
          curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
          curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
          curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f)
          close()
          moveTo(16.24f, 7.76f)
          lineTo(14.12f, 14.12f)
          lineTo(7.76f, 16.24f)
          lineTo(9.88f, 9.88f)
          close()
        }
      }
      .build()
  }

  val NetworkRadar: ImageVector by lazy {
    ImageVector.Builder(
        name = "NetworkRadar",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 2f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(2f, 8.82f)
          curveTo(7.52f, 3.73f, 16.48f, 3.73f, 22f, 8.82f)
          moveTo(5.5f, 12.5f)
          curveTo(9.1f, 9.17f, 14.9f, 9.17f, 18.5f, 12.5f)
          moveTo(9f, 16.18f)
          curveTo(10.66f, 14.61f, 13.34f, 14.61f, 15f, 16.18f)
          moveTo(12f, 20f)
          lineTo(12.01f, 20f)
        }
      }
      .build()
  }

  val StorageVault: ImageVector by lazy {
    ImageVector.Builder(
        name = "StorageVault",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 2f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(4f, 6f)
          curveTo(4f, 4.34f, 7.58f, 3f, 12f, 3f)
          curveTo(16.42f, 3f, 20f, 4.34f, 20f, 6f)
          lineTo(20f, 18f)
          curveTo(20f, 19.66f, 16.42f, 21f, 12f, 21f)
          curveTo(7.58f, 21f, 4f, 19.66f, 4f, 18f)
          close()
          moveTo(4f, 12f)
          curveTo(4f, 13.66f, 7.58f, 15f, 12f, 15f)
          curveTo(16.42f, 15f, 20f, 13.66f, 20f, 12f)
        }
      }
      .build()
  }
}
