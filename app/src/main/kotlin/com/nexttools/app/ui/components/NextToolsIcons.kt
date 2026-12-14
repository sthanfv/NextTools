package com.nexttools.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Iconografía vectorial propia ultraligera para evitar dependencias pesadas (~15 MB) en el APK.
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
          strokeLineWidth = 1.9f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          // Cuerpo central del microprocesador
          moveTo(7f, 7f)
          horizontalLineTo(17f)
          verticalLineTo(17f)
          horizontalLineTo(7f)
          close()
          // Núcleo interno
          moveTo(10f, 10f)
          horizontalLineTo(14f)
          verticalLineTo(14f)
          horizontalLineTo(10f)
          close()
          // Pines superiores e inferiores
          moveTo(9.5f, 4f); verticalLineTo(7f)
          moveTo(14.5f, 4f); verticalLineTo(7f)
          moveTo(9.5f, 17f); verticalLineTo(20f)
          moveTo(14.5f, 17f); verticalLineTo(20f)
          // Pines laterales
          moveTo(4f, 9.5f); horizontalLineTo(7f)
          moveTo(4f, 14.5f); horizontalLineTo(7f)
          moveTo(17f, 9.5f); horizontalLineTo(20f)
          moveTo(17f, 14.5f); horizontalLineTo(20f)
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
          strokeLineWidth = 1.9f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          // Aro circular exterior de la brújula
          moveTo(12f, 3f)
          arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
          // Aguja romboidal de orientación
          moveTo(15.8f, 8.2f)
          lineTo(13.6f, 13.6f)
          lineTo(8.2f, 15.8f)
          lineTo(10.4f, 10.4f)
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
          strokeLineWidth = 1.9f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          // Ondas Wi-Fi progresivas
          moveTo(3.5f, 9.5f)
          quadTo(12f, 3.2f, 20.5f, 9.5f)
          moveTo(6.8f, 13.2f)
          quadTo(12f, 9.2f, 17.2f, 13.2f)
          moveTo(10f, 16.7f)
          quadTo(12f, 15.1f, 14f, 16.7f)
          moveTo(12f, 19.5f)
          lineTo(12.01f, 19.5f)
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
          strokeLineWidth = 1.9f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          // Carpeta / bitácora local privada
          moveTo(4f, 6.5f)
          horizontalLineTo(9.5f)
          lineTo(11.5f, 8.5f)
          horizontalLineTo(20f)
          verticalLineTo(18.5f)
          horizontalLineTo(4f)
          close()
          moveTo(8f, 13f); horizontalLineTo(16f)
          moveTo(8f, 16f); horizontalLineTo(13f)
        }
      }
      .build()
  }
}
