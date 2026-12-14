package com.nexttools.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.theme.NextToolsTheme

/**
 * Actividad principal de NextTools (v1.6.0) con soporte Edge-to-Edge, Material 3 dinámico
 * y enrutamiento de accesos directos nativos (App Shortcuts).
 */
class MainActivity : ComponentActivity() {

  private val pendingShortcutAction = mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    pendingShortcutAction.value = intent?.getStringExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION)

    enableEdgeToEdge()
    setContent {
      NextToolsTheme {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background,
        ) {
          MainNavigation(
            launchShortcutAction = pendingShortcutAction.value,
            onShortcutConsumed = { pendingShortcutAction.value = null },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    pendingShortcutAction.value = intent.getStringExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION)
  }
}
