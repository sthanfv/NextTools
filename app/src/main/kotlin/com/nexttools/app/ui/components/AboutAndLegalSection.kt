package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexttools.app.BuildConfig
import com.nexttools.app.core.legal.AppLegalAndVersionCatalog
import com.nexttools.app.core.legal.AppVersionMetadata
import com.nexttools.app.core.legal.LegalDocumentTab
import com.nexttools.app.core.legal.LegalSectionEntry
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import com.nexttools.app.ui.viewmodel.AppUpdateBindings

private val LegalTabLabels = LegalDocumentTab.entries.map { it.label }

/**
 * Resuelve en tiempo de ejecución la versión y edición reales desde `BuildConfig` (fuente única).
 */
fun resolveRuntimeAppVersion(): AppVersionMetadata =
  AppLegalAndVersionCatalog.buildMetadata(
    versionName = BuildConfig.VERSION_NAME,
    versionCode = BuildConfig.VERSION_CODE,
    applicationId = BuildConfig.APPLICATION_ID,
    editionLabel = BuildConfig.EDITION_LABEL,
    buildType = BuildConfig.BUILD_TYPE,
  )

/**
 * Tarjeta oficial "Acerca de NextTools y Legal":
 * Muestra versionado SemVer + número de compilación, edición y acceso 100 % offline a
 * Política de Privacidad, Términos y Condiciones, Transparencia de Permisos y Licencias Open Source.
 */
@Composable
fun AboutAndLegalCard(
  modifier: Modifier = Modifier,
  appUpdate: AppUpdateBindings = AppUpdateBindings(),
  onNotify: (String) -> Unit = {},
  onOpenTool: ((QuickToolCatalogItem) -> Unit)? = null,
) {
  val context = LocalContext.current
  val version = remember { resolveRuntimeAppVersion() }
  var openLegalTab by rememberSaveable { mutableStateOf<Int?>(null) }
  var showWhatsNewCatalog by rememberSaveable { mutableStateOf(false) }

  openLegalTab?.let { selectedIdx ->
    LegalDocumentViewerDialog(
      initialTabIndex = selectedIdx,
      version = version,
      onDismiss = { openLegalTab = null },
    )
  }

  if (showWhatsNewCatalog) {
    WhatsNewChangelogDialog(
      entry = WhatsNewChangelogCatalog.resolveForVersion(version.versionCode),
      onSelectTool = onOpenTool,
      onDismiss = { showWhatsNewCatalog = false },
    )
  }

  CollapsibleGlassCard(
    title = "Acerca de NextTools y Legal",
    subtitle = "Versión, compatibilidad Android 8–17, privacidad 100 % local y licencias",
    summaryBadge = version.formatCompact(),
    initialExpanded = true,
    modifier = modifier,
  ) {
    MetricKeyValueRow("Versión instalada", "v${version.versionName} (Compilación ${version.versionCode})")
    MetricKeyValueRow("Edición", version.editionLabel)
    MetricKeyValueRow("Paquete", version.applicationId)
    MetricKeyValueRow("Compatibilidad", "Android 8–17 (API 26–37)")
    MetricKeyValueRow("Documentos legales", "Rev. ${version.legalRevision} (${AppLegalAndVersionCatalog.LEGAL_UPDATED_DATE})")

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    TactileFilledTonalButton(
      onClick = { showWhatsNewCatalog = true },
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text("Novedades e índice de funciones", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }

    AppUpdateSection(bindings = appUpdate, onNotify = onNotify)

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    AdaptiveActionRow(
      primary = { mod ->
        TactileFilledTonalButton(
          onClick = { openLegalTab = LegalDocumentTab.PRIVACIDAD.ordinal },
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text("Privacidad", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
      secondary = { mod ->
        TactileFilledTonalButton(
          onClick = { openLegalTab = LegalDocumentTab.TERMINOS.ordinal },
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text("Términos", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    AdaptiveActionRow(
      primary = { mod ->
        TactileOutlinedButton(
          onClick = { openLegalTab = LegalDocumentTab.PERMISOS.ordinal },
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text("Permisos", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
      secondary = { mod ->
        TactileOutlinedButton(
          onClick = { openLegalTab = LegalDocumentTab.LICENCIAS.ordinal },
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text("Licencias", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    TactileTextButton(
      onClick = {
        val summary = version.formatSupportSummary()
        runCatching {
          val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          cb.setPrimaryClip(ClipData.newPlainText("Versión NextTools", summary))
        }
        onNotify("Datos de versión copiados: ${version.formatCompact()}")
      },
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text("Copiar versión y datos de soporte")
    }
  }
}

/**
 * Visor modal 100 % offline para Política de Privacidad, Términos, Permisos y Licencias Open Source.
 */
@Composable
fun LegalDocumentViewerDialog(
  initialTabIndex: Int,
  version: AppVersionMetadata,
  onDismiss: () -> Unit,
) {
  var activeTab by rememberSaveable(initialTabIndex) {
    mutableIntStateOf(initialTabIndex.coerceIn(0, LegalTabLabels.lastIndex))
  }
  val scrollState = rememberScrollState()
  LaunchedEffect(activeTab) { scrollState.scrollTo(0) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(nextToolsSemanticColors().scrimStrong)
          .padding(NextToolsSpacing.screenHorizontal),
      contentAlignment = Alignment.Center,
    ) {
      GlassCard(
        title = "Información Legal y Licencias",
        subtitle = "${version.appName} ${version.formatCompact()} • Rev. ${version.legalRevision}",
        modifier = Modifier.widthIn(max = 560.dp),
      ) {
        GlassSegmentedControl(
          options = LegalTabLabels,
          selectedIndex = activeTab,
          onSelect = { activeTab = it },
        )
        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

        Column(
          modifier = Modifier.heightIn(max = 400.dp).verticalScroll(scrollState),
          verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
        ) {
          when (LegalDocumentTab.entries[activeTab]) {
            LegalDocumentTab.PRIVACIDAD -> LegalSectionsList(AppLegalAndVersionCatalog.privacyPolicySections)
            LegalDocumentTab.TERMINOS -> LegalSectionsList(AppLegalAndVersionCatalog.termsOfServiceSections)
            LegalDocumentTab.PERMISOS -> LegalSectionsList(AppLegalAndVersionCatalog.permissionsTransparencySections)
            LegalDocumentTab.LICENCIAS -> {
              AppLegalAndVersionCatalog.openSourceLicenses.forEachIndexed { idx, lic ->
                Text(
                  text = "${lic.libraryName} (${lic.licenseName})",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = lic.purpose,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (idx < AppLegalAndVersionCatalog.openSourceLicenses.lastIndex) {
                  HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
        TactileButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
          Text("Cerrar")
        }
      }
    }
  }
}

@Composable
private fun LegalSectionsList(sections: List<LegalSectionEntry>) {
  sections.forEachIndexed { idx, section ->
    Text(
      text = section.title,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.primary,
    )
    Text(
      text = section.body,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
    if (idx < sections.lastIndex) {
      HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    }
  }
}

/**
 * Diálogo de Divulgación Prominente obligatorio de Google Play antes de solicitar permiso `VpnService`.
 * Explica de forma clara e inequívoca que el filtro es 100 % local y requiere consentimiento expreso.
 */
@Composable
fun VpnProminentDisclosureDialog(
  onAcceptAndContinue: () -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(nextToolsSemanticColors().scrimStrong)
          .padding(NextToolsSpacing.screenHorizontal),
      contentAlignment = Alignment.Center,
    ) {
      GlassCard(
        title = AppLegalAndVersionCatalog.vpnProminentDisclosureTitle,
        subtitle = "Transparencia de privacidad • Cortafuegos 100 % local",
        modifier = Modifier.widthIn(max = 520.dp),
      ) {
        Text(
          text = AppLegalAndVersionCatalog.vpnProminentDisclosureBody,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
        AdaptiveActionRow(
          primary = { mod ->
            TactileButton(
              onClick = onAcceptAndContinue,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Entiendo y continuar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
          secondary = { mod ->
            TactileOutlinedButton(
              onClick = onDismiss,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Cancelar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
        )
      }
    }
  }
}
