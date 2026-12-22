package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.governance.QuickOptimizationProfile
import com.nexttools.app.domain.governance.QuickProfileBindings
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Selector Material 3 Calmo de Perfiles Rápidos de Optimización (Ahorro / Equilibrado / Juego),
 * reutilizado con estado único tanto en Mi Equipo → Salud como en Limpieza y Juegos.
 */
@Composable
fun QuickOptimizationProfilesSection(
  bindings: QuickProfileBindings,
  embeddedInGroup: Boolean = false,
  sectionHeaderTitle: String = "Perfiles rápidos",
) {
  val state = bindings.state
  val content: @Composable () -> Unit = {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(
            horizontal = NextToolsSpacing.cardHorizontal,
            vertical = NextToolsSpacing.cardVertical,
          )
          .testTag("quick_profiles_section"),
    ) {
      Text(
        text = "Perfil rápido de optimización",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = state.activeProfile.shortDescription,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        QuickOptimizationProfile.entries.forEach { profile ->
          val selected = state.activeProfile == profile
          val buttonModifier =
            Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("quick_profile_${profile.name.lowercase()}")
          if (selected) {
            TactileButton(
              onClick = { bindings.onSelectProfile(profile) },
              enabled = !state.isApplying,
              modifier = buttonModifier,
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
              hapticType = TactileFeedbackType.SEGMENT,
            ) {
              Text(
                text = profile.label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          } else {
            TactileFilledTonalButton(
              onClick = { bindings.onSelectProfile(profile) },
              enabled = !state.isApplying,
              modifier = buttonModifier,
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
              hapticType = TactileFeedbackType.SEGMENT,
            ) {
              Text(
                text = profile.label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      if (state.appliedSteps.isNotEmpty() || state.omittedNotes.isNotEmpty()) {
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        state.appliedSteps.take(2).forEach { step ->
          Text(
            text = "• $step",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        state.omittedNotes.take(2).forEach { note ->
          Text(
            text = "• $note",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      state.recommendedShortcut?.let { shortcut ->
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        TactileOutlinedButton(
          onClick = { bindings.onOpenAndroidShortcut(shortcut) },
          modifier = Modifier.fillMaxWidth().testTag("quick_profile_android_shortcut_button"),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = shortcut.buttonLabel,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }

  if (embeddedInGroup) {
    content()
  } else {
    Column(modifier = Modifier.fillMaxWidth()) {
      CalmSectionHeader(title = sectionHeaderTitle)
      Spacer(modifier = Modifier.height(6.dp))
      CalmGroupedCard { content() }
    }
  }
}
