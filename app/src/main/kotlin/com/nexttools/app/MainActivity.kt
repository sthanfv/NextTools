package com.nexttools.app

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.animation.doOnEnd
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.WhatsNewChangelogDialog
import com.nexttools.app.ui.theme.NextToolsTheme
import com.nexttools.app.ui.theme.rememberThemeStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Actividad principal de NextTools (v2.3.2) con AndroidX Core SplashScreen API,
 * transición suave hacia Jetpack Compose Edge-to-Edge, contenedor de estado centralizado de tema
 * ([rememberThemeStateHolder]), reporte TTFD ([ReportDrawnWhen]), Material 3 Dynamic Color y App Shortcuts.
 */
class MainActivity : ComponentActivity() {

  private val rootViewModel: NextToolsViewModel by viewModels()
  private val pendingShortcutAction = mutableStateOf<String?>(null)
  private var incomingShareJob: Job? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    // Regla oficial Google AndroidX SplashScreen: installSplashScreen() debe ejecutarse antes de super.onCreate()
    val splashScreen = installSplashScreen()
    super.onCreate(savedInstanceState)

    configureSplashTransition(splashScreen)
    handleIncomingIntent(intent)

    val initialConfig = rootViewModel.container.alertPreferencesRepository.currentConfig
    enableEdgeToEdge()
    setContent {
      val themeStateHolder =
        rememberThemeStateHolder(
          initialPreference = initialConfig.themePreference,
          initialDynamicColorEnabled = initialConfig.dynamicColorEnabled,
          initialAmoledBlackEnabled = initialConfig.amoledBlackEnabled,
          systemInDarkTheme = isSystemInDarkTheme(),
          onPersistThemeChange = rootViewModel::persistThemeSettings,
          onPersistAmoledChange = rootViewModel::persistAmoledBlackEnabled,
        )

      // Hidrata el state holder al finalizar la carga inicial en Dispatchers.IO sin sobrescribir toques del usuario
      LaunchedEffect(rootViewModel, themeStateHolder) {
        rootViewModel.alertConfig
          .map { Triple(it.themePreference, it.dynamicColorEnabled, it.amoledBlackEnabled) }
          .distinctUntilChanged()
          .collect { (preference, dynamicColor, amoledBlack) ->
            themeStateHolder.syncFromPersistedConfig(
              preference = preference,
              dynamicColorEnabled = dynamicColor,
              amoledBlackEnabled = amoledBlack,
            )
          }
      }

      val isStartupReady by rootViewModel.isStartupReady.collectAsStateWithLifecycle()
      val effectiveDarkTheme = themeStateHolder.uiState.isDarkTheme

      // Sincroniza dinámicamente el contraste de íconos en barra de estado y barra de navegación en el mismo frame
      DisposableEffect(effectiveDarkTheme) {
        val barStyle =
          if (effectiveDarkTheme) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
          } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
          }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        onDispose {}
      }

      // Reporta TTFD (Time To Full Display) al sistema Android y a Macrobenchmark StartupTimingMetric
      ReportDrawnWhen { isStartupReady }

      NextToolsTheme(stateHolder = themeStateHolder) {
        var showWhatsNewDialog by rememberSaveable { mutableStateOf(false) }
        var lastSeenVersionCode by rememberSaveable { mutableIntStateOf(0) }
        val uiScope = rememberCoroutineScope()
        val markWhatsNewSeen: () -> Unit = {
          showWhatsNewDialog = false
          uiScope.launch(Dispatchers.IO) {
            getSharedPreferences(WHATS_NEW_PREFS, MODE_PRIVATE)
              .edit { putInt(KEY_LAST_SEEN_VERSION, BuildConfig.VERSION_CODE) }
          }
        }

        LaunchedEffect(isStartupReady) {
          if (isStartupReady) {
            val lastSeen =
              withContext(Dispatchers.IO) {
                getSharedPreferences(WHATS_NEW_PREFS, MODE_PRIVATE).getInt(KEY_LAST_SEEN_VERSION, 0)
              }
            if (WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeen, BuildConfig.VERSION_CODE)) {
              lastSeenVersionCode = lastSeen
              showWhatsNewDialog = true
            }
          }
        }

        MainNavigation(
          launchShortcutAction = pendingShortcutAction.value,
          onShortcutConsumed = { pendingShortcutAction.value = null },
          viewModel = rootViewModel,
        )

        if (showWhatsNewDialog) {
          WhatsNewChangelogDialog(
            entry = WhatsNewChangelogCatalog.resolveForVersion(BuildConfig.VERSION_CODE),
            pendingEntries = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode, BuildConfig.VERSION_CODE),
            onSelectTool = { tool ->
              rootViewModel.navigateToTool(
                tab = tool.targetTab,
                subTab = tool.targetSubTab,
                opensHardwareCheck = tool.opensHardwareCheck,
                opensPowerMonitor = tool.opensPowerMonitor,
              )
            },
            onDismiss = markWhatsNewSeen,
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingIntent(intent)
  }

  /**
   * Mantiene el estado activo de Jetpack Compose al redimensionar ventanas libres en Modo Escritorio
   * (Android 16), pantalla dividida o plegables sin destruir ni reiniciar la actividad.
   */
  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
  }

  /**
   * Extrae de forma segura accesos directos o cargas útiles de Compartir / "Abrir con..." (`PendingSharePayload`)
   * protegiendo la Activity exportada frente a Intents malformados (`BadParcelableException`) y resolviendo
   * lecturas de archivos `.txt` (`content://`) en `Dispatchers.IO` para cumplir `StrictMode`.
   */
  private fun handleIncomingIntent(incomingIntent: Intent?) {
    val explicitShortcut =
      runCatching {
        incomingIntent?.getStringExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION)
      }.getOrNull()?.let(NextToolsViewModel::sanitizeLaunchShortcut)
    if (explicitShortcut != null) {
      pendingShortcutAction.value = explicitShortcut
      return
    }

    val intentSnapshot = incomingIntent ?: return
    val action = intentSnapshot.action
    if (action != IncomingShareIntentResolver.ACTION_SEND && action != IncomingShareIntentResolver.ACTION_VIEW) {
      return
    }

    incomingShareJob?.cancel()
    incomingShareJob =
      lifecycleScope.launch {
        val payload = withContext(Dispatchers.IO) { extractSafeSharePayloadIo(intentSnapshot) } ?: return@launch
        rootViewModel.submitIncomingShare(payload)
      }
  }

  private fun extractSafeSharePayloadIo(intentRef: Intent): PendingSharePayload? =
    runCatching {
      val streamUri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          intentRef.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
          @Suppress("DEPRECATION")
          intentRef.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        }
      val rawUri = streamUri ?: intentRef.data
      // Defensa en profundidad: valida esquema content:// y autoridad antes de consultar ContentResolver
      val safeUri =
        rawUri?.takeIf { IncomingShareIntentResolver.isSafeShareUri(it.toString(), packageName) }
      if (rawUri != null && safeUri == null) return@runCatching null

      val rawMime =
        intentRef.type?.takeIf { it.isNotBlank() }
          ?: safeUri?.let { uri -> runCatching { contentResolver.getType(uri) }.getOrNull() }
      val effectiveMime = inferBundleMimeFromDisplayName(safeUri, rawMime)

      val inlineText = intentRef.getStringExtra(Intent.EXTRA_TEXT)
      val effectiveText =
        if (!inlineText.isNullOrBlank()) {
          inlineText
        } else if (effectiveMime?.startsWith("text/", ignoreCase = true) == true && safeUri != null) {
          readBoundedTextFromUri(safeUri)
        } else {
          null
        }

      IncomingShareIntentResolver.resolvePayload(
        action = intentRef.action,
        mimeType = effectiveMime,
        sharedText = effectiveText,
        sharedUriString = safeUri?.toString(),
        ownPackageName = packageName,
      )
    }.getOrNull()

  private fun readBoundedTextFromUri(uri: Uri): String? {
    if (!IncomingShareIntentResolver.isSafeShareUri(uri.toString(), packageName)) return null
    return runCatching {
      contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4 * 1024)
        var total = 0
        val maxBytes = IncomingShareIntentResolver.MAX_SHARED_TEXT_CHARS * 2
        while (total < maxBytes) {
          val read = input.read(buf, 0, (maxBytes - total).coerceAtMost(buf.size))
          if (read <= 0) break
          out.write(buf, 0, read)
          total += read
        }
        out.toString(Charsets.UTF_8.name())
      }
    }.getOrNull()
  }

  private fun inferBundleMimeFromDisplayName(uri: Uri?, rawMime: String?): String? {
    if (uri == null) return rawMime
    val lowerMime = rawMime?.lowercase().orEmpty()
    val shouldInspectName = lowerMime.isEmpty() || lowerMime == "application/octet-stream" || lowerMime == "application/zip"
    if (!shouldInspectName) return rawMime
    val name =
      runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
          if (c.moveToFirst()) c.getString(0) else null
        }
      }.getOrNull()?.lowercase().orEmpty()
    return when {
      name.endsWith(".apk") || name.endsWith(".apks") -> IncomingShareIntentResolver.MIME_ANDROID_APK
      name.endsWith(".apkm") -> IncomingShareIntentResolver.MIME_APKM_BUNDLE
      name.endsWith(".xapk") -> IncomingShareIntentResolver.MIME_XAPK_BUNDLE
      name.endsWith(".pdf") -> "application/pdf"
      else -> rawMime
    }
  }

  /**
   * Mantiene el Splash Screen visible brevemente hasta hidratar las preferencias de tema en Dispatchers.IO
   * y aplica una salida acelerada por hardware a 120 FPS respetando la accesibilidad de animaciones del sistema.
   */
  private fun configureSplashTransition(splashScreen: SplashScreen) {
    splashScreen.setKeepOnScreenCondition { !rootViewModel.isStartupReady.value }

    splashScreen.setOnExitAnimationListener { splashProvider ->
      if (!ValueAnimator.areAnimatorsEnabled()) {
        splashProvider.remove()
        return@setOnExitAnimationListener
      }

      val exitResult = runCatching {
        val splashView = splashProvider.view
        val iconView: View? = runCatching { splashProvider.iconView }.getOrNull()
        val emphasizedEasing = PathInterpolator(0.2f, 0f, 0f, 1f)

        val fadeOutBg = ObjectAnimator.ofFloat(splashView, View.ALPHA, 1f, 0f).apply {
          duration = SPLASH_EXIT_DURATION_MS
          interpolator = emphasizedEasing
        }

        val animatorSet = AnimatorSet()
        if (iconView != null) {
          val scaleX = ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, SPLASH_ICON_EXIT_SCALE).apply {
            duration = SPLASH_EXIT_DURATION_MS
            interpolator = emphasizedEasing
          }
          val scaleY = ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, SPLASH_ICON_EXIT_SCALE).apply {
            duration = SPLASH_EXIT_DURATION_MS
            interpolator = emphasizedEasing
          }
          val fadeIcon = ObjectAnimator.ofFloat(iconView, View.ALPHA, 1f, 0f).apply {
            duration = SPLASH_ICON_FADE_MS
            interpolator = emphasizedEasing
          }
          animatorSet.playTogether(fadeOutBg, scaleX, scaleY, fadeIcon)
        } else {
          animatorSet.play(fadeOutBg)
        }

        animatorSet.doOnEnd { splashProvider.remove() }
        animatorSet.start()
      }

      if (exitResult.isFailure) {
        runCatching { splashProvider.remove() }
      }
    }
  }

  private companion object {
    const val WHATS_NEW_PREFS = "nexttools_whats_new_prefs"
    const val KEY_LAST_SEEN_VERSION = "last_seen_version_code"
    const val SPLASH_EXIT_DURATION_MS = 240L
    const val SPLASH_ICON_FADE_MS = 180L
    const val SPLASH_ICON_EXIT_SCALE = 1.08f
  }
}
