package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.PdfPageCachePolicy
import com.nexttools.app.data.storage.PdfReadingMode
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlin.math.roundToInt

/**
 * Barra táctil de zoom (`Alejar −`, porcentaje actual para restablecer y `Acercar +`).
 */
@Composable
internal fun PdfZoomControlsBar(
  zoomScale: Float,
  onZoomOut: () -> Unit,
  onResetZoom: () -> Unit,
  onZoomIn: () -> Unit,
) {
  val zoomPercent = (zoomScale * 100f).roundToInt()
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    TactileOutlinedButton(
      onClick = onZoomOut,
      enabled = zoomScale > PdfPageCachePolicy.MIN_ZOOM_SCALE + 0.01f,
      modifier = Modifier.weight(1f).testTag("pdf_zoom_out_button"),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
      Text("Alejar −", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
    TactileFilledTonalButton(
      onClick = onResetZoom,
      enabled = zoomScale > PdfPageCachePolicy.MIN_ZOOM_SCALE + 0.01f,
      modifier = Modifier.weight(1f).testTag("pdf_zoom_reset_button"),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
      Text("$zoomPercent%", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
    TactileOutlinedButton(
      onClick = onZoomIn,
      enabled = zoomScale < PdfPageCachePolicy.MAX_ZOOM_SCALE - 0.01f,
      modifier = Modifier.weight(1f).testTag("pdf_zoom_in_button"),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
      Text("Acercar +", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
  }
}

/**
 * Selector instantáneo de modos de lectura (Normal, Nocturno invertido y Sepia suave) por matriz GPU.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PdfReadingModeBar(
  selectedMode: PdfReadingMode,
  onSelectMode: (PdfReadingMode) -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
    verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
  ) {
    PdfReadingMode.entries.forEach { mode ->
      TactileFilterChip(
        selected = selectedMode == mode,
        onClick = { onSelectMode(mode) },
        modifier = Modifier.testTag("pdf_mode_${mode.name.lowercase()}"),
        label = { Text(mode.label, maxLines = 1, softWrap = false) },
      )
    }
  }
}

/**
 * Barra inferior de navegación multipágina con botón directo «Ir a pág.» para documentos extensos.
 */
@Composable
internal fun PdfPageNavigationBar(
  currentPage: Int,
  pageCount: Int,
  onPrevious: () -> Unit,
  onOpenJumpDialog: () -> Unit,
  onNext: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    TactileOutlinedButton(
      onClick = onPrevious,
      enabled = currentPage > 0,
      modifier = Modifier.weight(1f).testTag("pdf_prev_page_button"),
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
      Text("Anterior", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    TactileOutlinedButton(
      onClick = onOpenJumpDialog,
      modifier = Modifier.weight(1f).testTag("pdf_jump_page_button"),
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
      Text("Ir (${currentPage + 1}/$pageCount)", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    TactileFilledTonalButton(
      onClick = onNext,
      enabled = currentPage < pageCount - 1,
      modifier = Modifier.weight(1f).testTag("pdf_next_page_button"),
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
      Text("Siguiente", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/**
 * Diálogo compacto para saltar directamente a cualquier página válida (`1..pageCount`).
 */
@Composable
internal fun PdfJumpToPageDialog(
  currentPage: Int,
  pageCount: Int,
  onJumpToZeroBasedPage: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  var rawInput by remember(currentPage, pageCount) { mutableStateOf("${currentPage + 1}") }
  var validationError by remember { mutableStateOf<String?>(null) }

  fun submitJump() {
    val parsed = PdfPageCachePolicy.parsePageJumpInput(rawInput, pageCount)
    if (parsed == null) {
      validationError = "Ingresa un número entero entre 1 y $pageCount."
      return
    }
    onJumpToZeroBasedPage(parsed)
    onDismiss()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ir a página") },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = "Escribe un número del 1 al $pageCount para saltar al instante.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
          value = rawInput,
          onValueChange = { next ->
            rawInput = next.filter { it.isDigit() }.take(6)
            validationError = null
          },
          label = { Text("Número de página") },
          singleLine = true,
          isError = validationError != null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { submitJump() }),
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth().testTag("pdf_jump_input"),
        )
        validationError?.let { msg ->
          Spacer(modifier = Modifier.height(6.dp))
          Text(text = msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
      }
    },
    confirmButton = {
      TactileButton(
        onClick = ::submitJump,
        modifier = Modifier.testTag("pdf_jump_confirm_button"),
      ) {
        Text("Ir")
      }
    },
    dismissButton = {
      TactileTextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
