package com.nexttools.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.nexttools.app.core.cache.TtlLruCache
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.execution.runSuspendCatching
import com.nexttools.app.data.governance.GameBoosterRepository
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.data.storage.DuplicateFileFinder
import com.nexttools.app.domain.model.DuplicateFileGroup
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.domain.model.UadSafetyTier
import com.nexttools.app.ui.theme.DarkSurfaceColors
import com.nexttools.app.ui.theme.LightSurfaceColors
import com.nexttools.app.ui.theme.NextToolsDockShape
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsShapes
import com.nexttools.app.ui.theme.NextToolsSheetShape
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.ThemeStateHolder
import com.nexttools.app.ui.theme.resolveDarkTheme
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guardia automatizada del Estándar Inmutable de Arquitectura NextTools (CODING_STANDARDS.md)
 * y pruebas unitarias del núcleo core, Antivirus Offline, Duplicados SHA-256, UAD-NG y Modo Juegos.
 */
class ArchitectureStandardsTest {

  @Test
  fun todosLosArchivosKotlinPrincipalesCumplenElLimiteEstrictoDe450Lineas() {
    val sourceRoots = listOf(File("src/main/kotlin"), File("app/src/main/kotlin"))
    val kotlinDir = sourceRoots.firstOrNull { it.exists() && it.isDirectory }
    assertNotNull("No se encontró el directorio src/main/kotlin para auditar el estándar.", kotlinDir)

    val violations = mutableListOf<String>()
    kotlinDir!!.walkTopDown()
      .filter { it.isFile && it.extension == "kt" }
      .forEach { file ->
        val lineCount = file.readLines().size
        if (lineCount > MAX_LINES_PER_FILE) {
          violations.add("${file.name}: $lineCount líneas (límite máximo $MAX_LINES_PER_FILE)")
        }
      }

    assertTrue(
      "Violación del estándar inmutable (<= $MAX_LINES_PER_FILE líneas por archivo):\n${violations.joinToString("\n")}",
      violations.isEmpty(),
    )
  }

  @Test
  fun ttlLruCacheExpulsaEntradasPorCapacidadYCaducidadTtl() {
    var fakeClock = 1_000L
    val cache = TtlLruCache<String, Int>(maxEntries = 2, defaultTtlMs = 5_000L, clockMs = { fakeClock })

    cache.put("a", 1)
    cache.put("b", 2)
    assertEquals(1, cache.get("a")) // Refresca 'a' como más reciente

    cache.put("c", 3) // Debe expulsar 'b' por política LRU
    assertNull(cache.get("b"))
    assertEquals(1, cache.get("a"))
    assertEquals(3, cache.get("c"))

    fakeClock += 6_000L // Supera TTL de 5 s
    assertNull(cache.get("a"))
    cache.evictExpired()
    assertEquals(0, cache.size())
  }

  @Test
  fun taskOrchestratorSerializaCarrilReintentaYRespetaTimeoutYCancelacion() = runBlocking {
    val orchestrator = TaskOrchestrator()

    // 1. Serialización por Mutex en el mismo carril
    val trace = mutableListOf<String>()
    val first = async {
      orchestrator.execute(lane = TaskLane.STORAGE, timeoutMs = 3_000L) {
        trace.add("start-1")
        delay(60L)
        trace.add("end-1")
      }
    }
    val second = async {
      delay(15L)
      orchestrator.execute(lane = TaskLane.STORAGE, timeoutMs = 3_000L) {
        trace.add("start-2")
        trace.add("end-2")
      }
    }
    awaitAll(first, second)
    assertEquals(listOf("start-1", "end-1", "start-2", "end-2"), trace)

    // 2. Reintento con backoff exponencial hasta éxito
    var attempts = 0
    val recovered =
      orchestrator.execute(lane = TaskLane.NETWORK, timeoutMs = 3_000L, maxRetries = 2, initialBackoffMs = 20L) {
        attempts++
        if (attempts < 3) throw IllegalStateException("Fallo transitorio simulado")
        "OK"
      }
    assertEquals("OK", recovered)
    assertEquals(3, attempts)

    // 3. Timeout obligatorio impide procesos colgados
    var timedOut = false
    try {
      orchestrator.execute(lane = TaskLane.SECURITY, timeoutMs = 80L) {
        delay(2_000L)
      }
    } catch (_: TimeoutCancellationException) {
      timedOut = true
    }
    assertTrue("TaskOrchestrator debe abortar tareas colgadas al vencer timeoutMs", timedOut)

    // 4. runSuspendCatching nunca absorbe CancellationException
    var cancellationPropagated = false
    try {
      runSuspendCatching { throw CancellationException("Cancelación cooperativa") }
    } catch (_: CancellationException) {
      cancellationPropagated = true
    }
    assertTrue("CancellationException debe propagarse intacta", cancellationPropagated)
  }

  @Test
  fun antivirusEvaluaPermisosToxicosFirmaDebugYHashMalwareConUrlSoloHash() {
    val dangerousPerms =
      AppSecurityScannerRepository.extractSensitivePermissions(
        listOf(
          "android.permission.BIND_ACCESSIBILITY_SERVICE",
          "android.permission.SYSTEM_ALERT_WINDOW",
          "android.permission.REQUEST_INSTALL_PACKAGES",
        )
      )

    // Caso 1: Combinación tóxica (Accesibilidad + Overlay + Sideloading + Debug Cert)
    val suspicious =
      AppSecurityScannerRepository.evaluateRiskProfile(
        isSystemApp = false,
        isSideloaded = true,
        isDebugSigned = true,
        dangerousPerms = dangerousPerms,
        trackers = listOf("AppsFlyer", "Adjust"),
        sha256 = "",
      )
    assertEquals(SecurityRiskLevel.ALTO, suspicious.level)
    assertTrue(suspicious.score >= 70)
    assertTrue(suspicious.reasons.any { it.contains("Accesibilidad", ignoreCase = true) })

    // Caso 2: Firma exacta EICAR conocida en lista local offline
    val eicarHash = "275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f"
    val eicar =
      AppSecurityScannerRepository.evaluateRiskProfile(
        isSystemApp = false,
        isSideloaded = false,
        isDebugSigned = false,
        dangerousPerms = emptyList(),
        trackers = emptyList(),
        sha256 = eicarHash,
      )
    assertEquals(SecurityRiskLevel.ALTO, eicar.level)
    assertEquals(100, eicar.score)

    // Caso 3: URL externa a VirusTotal solo contiene el hash SHA-256 (cero subida de APKs)
    val vtUrl = AppSecurityScannerRepository.buildHashLookupUrl(eicarHash)
    assertEquals("https://www.virustotal.com/gui/file/$eicarHash", vtUrl)
    assertNull(AppSecurityScannerRepository.buildHashLookupUrl("hash-invalido"))
  }

  @Test
  fun duplicadosUadCatalogoYModoJuegosCumplenReglasDeSeguridad() {
    val file1 =
      StorageCleanCandidate("content://a", "foto.jpg", "DCIM", 1_000_000L, StorageCleanCategory.ARCHIVO_GRANDE)
    val file2 =
      StorageCleanCandidate("content://b", "foto_copia.jpg", "Download", 1_000_000L, StorageCleanCategory.ARCHIVO_GRANDE)
    val file3 =
      StorageCleanCandidate("content://c", "foto_copia2.jpg", "Download", 1_000_000L, StorageCleanCategory.ARCHIVO_GRANDE)
    val group = DuplicateFileGroup("abcd1234", 1_000_000L, listOf(file1, file2, file3))
    assertEquals(2_000_000L, DuplicateFileFinder.calculateTotalWastedBytes(listOf(group)))

    val bloatTier = UadSafetyCatalog.classifySafetyTier("com.facebook.system", isSystemApp = true)
    assertEquals(UadSafetyCatalog.describeSpecificBloatNote("com.facebook.katana", isSystemApp = false), null)
    assertNotNull(UadSafetyCatalog.describeSpecificBloatNote("com.facebook.services", isSystemApp = true))
    assertTrue(UadSafetyCatalog.isPackageSafeToTrim("androidgames.ajedrez", "com.nexttools.app"))
    assertEquals(UadSafetyTier.RECOMENDADO, bloatTier)

    val (manualLabel, isManualSideload) =
      AppSecurityScannerRepository.classifyInstallerSource("com.android.packageinstaller", isSystemApp = false)
    assertEquals("Instalación APK manual", manualLabel)
    assertTrue(isManualSideload)

    val systemUiTier = UadSafetyCatalog.classifySafetyTier("com.android.systemui", isSystemApp = true)
    assertEquals(UadSafetyTier.CRITICO, systemUiTier)

    val gameScript = GameBoosterRepository.buildAdbGameBoostScript("com.example.game")
    assertNotNull(gameScript)
    assertTrue(gameScript!!.contains("cmd package compile -m speed-profile -f com.example.game"))
    assertNull(GameBoosterRepository.buildAdbGameBoostScript("com.bad; rm -rf /"))
  }

  @Test
  fun selectorDeTemaMaterial3ResuelveCiclaYRecuperaPreferenciasConSeguridad() {
    assertEquals(ThemePreference.CLARO, ThemePreference.SISTEMA.next())
    assertEquals(ThemePreference.OSCURO, ThemePreference.CLARO.next())
    assertEquals(ThemePreference.SISTEMA, ThemePreference.OSCURO.next())

    assertEquals(ThemePreference.SISTEMA, ThemePreference.fromStoredName(null))
    assertEquals(ThemePreference.SISTEMA, ThemePreference.fromStoredName("VALOR_INEXISTENTE"))
    assertEquals(ThemePreference.CLARO, ThemePreference.fromStoredName("CLARO"))
    assertEquals(ThemePreference.OSCURO, ThemePreference.fromStoredName("OSCURO"))

    assertTrue(resolveDarkTheme(ThemePreference.SISTEMA, systemInDarkTheme = true))
    assertFalse(resolveDarkTheme(ThemePreference.SISTEMA, systemInDarkTheme = false))
    assertFalse(resolveDarkTheme(ThemePreference.CLARO, systemInDarkTheme = true))
    assertTrue(resolveDarkTheme(ThemePreference.OSCURO, systemInDarkTheme = false))
  }

  @Test
  fun tokensDeMovimientoMaterial3RespetanAccesibilidadYJerarquiaDeProfundidad() {
    assertEquals(EnterTransition.None, NextToolsMotion.accordionExpandTransition(animatorsEnabled = false))
    assertEquals(ExitTransition.None, NextToolsMotion.accordionCollapseTransition(animatorsEnabled = false))
    assertEquals(EnterTransition.None, NextToolsMotion.nestedAccordionExpandTransition(animatorsEnabled = false))
    assertEquals(ExitTransition.None, NextToolsMotion.nestedAccordionCollapseTransition(animatorsEnabled = false))

    assertTrue(NextToolsMotion.accordionExpandTransition(animatorsEnabled = true) != EnterTransition.None)
    assertTrue(NextToolsMotion.accordionCollapseTransition(animatorsEnabled = true) != ExitTransition.None)
    assertTrue(NextToolsMotion.DURATION_MEDIUM_4 > NextToolsMotion.DURATION_MEDIUM_1)

    assertEquals(3f, NextToolsMotion.resolveCardElevationDp(expanded = true, isDark = false))
    assertEquals(1f, NextToolsMotion.resolveCardElevationDp(expanded = false, isDark = false))
    assertEquals(0f, NextToolsMotion.resolveCardElevationDp(expanded = true, isDark = true))
    assertEquals(24f, NextToolsMotion.resolveCardCornerDp(expanded = true))
    assertEquals(24f, NextToolsMotion.resolveCardCornerDp(expanded = false))

    // Verifica que las superficies atómicas claro/oscuro y formas Material 3 estén completas y diferenciadas
    assertTrue(DarkSurfaceColors.canvasBase != LightSurfaceColors.canvasBase)
    assertTrue(DarkSurfaceColors.cardSurface != LightSurfaceColors.cardSurface)
    assertTrue(DarkSurfaceColors.dockSurface != LightSurfaceColors.dockSurface)
    assertNotNull(NextToolsShapes.extraSmall)
    assertNotNull(NextToolsShapes.small)
    assertNotNull(NextToolsShapes.medium)
    assertNotNull(NextToolsShapes.large)
    assertNotNull(NextToolsShapes.extraLarge)
  }

  @Test
  fun themeStateHolderCentralizadoActualizaInstantaneamenteYCacheaEsquemas() {
    var dynamicProviderCalls = 0
    val persistedEvents = mutableListOf<Pair<ThemePreference, Boolean>>()
    val customLightDynamic = lightColorScheme()
    val customDarkDynamic = darkColorScheme()

    val holder =
      ThemeStateHolder(
        initialPreference = ThemePreference.SISTEMA,
        initialDynamicColorEnabled = true,
        initialSystemInDarkTheme = false,
        dynamicColorSchemeProvider = { isDark ->
          dynamicProviderCalls++
          if (isDark) customDarkDynamic else customLightDynamic
        },
        onPersistThemeChange = { pref, dynamic -> persistedEvents.add(pref to dynamic) },
      )

    // Pre-calentamiento debe resolver exactamente 1 esquema claro y 1 oscuro (2 invocaciones totales)
    holder.prewarmColorSchemes()
    assertEquals(2, dynamicProviderCalls)
    assertFalse(holder.uiState.isDarkTheme)
    assertEquals(LightSurfaceColors, holder.uiState.surfaces)
    assertEquals(customLightDynamic, holder.resolveColorScheme())

    // Alternar repetidamente Claro <-> Oscuro usa caché O(1) sin nuevas consultas al proveedor
    assertEquals(ThemePreference.CLARO, holder.cycleThemePreference())
    assertEquals(ThemePreference.OSCURO, holder.cycleThemePreference())
    assertTrue(holder.uiState.isDarkTheme)
    assertEquals(DarkSurfaceColors, holder.uiState.surfaces)
    assertEquals(customDarkDynamic, holder.resolveColorScheme())
    assertEquals(2, dynamicProviderCalls)

    // Selección redundante no dispara persistencia duplicada
    assertFalse(holder.selectThemePreference(ThemePreference.OSCURO))
    assertEquals(2, persistedEvents.size)

    // Una carga tardía desde disco nunca sobrescribe una elección manual previa del usuario
    holder.syncFromPersistedConfig(preference = ThemePreference.CLARO, dynamicColorEnabled = false)
    assertEquals(ThemePreference.OSCURO, holder.uiState.preference)
    assertTrue(holder.uiState.dynamicColorEnabled)

    // Desactivar colores dinámicos cambia a paleta estática en el mismo paso
    assertTrue(holder.setDynamicColorEnabled(false))
    assertFalse(holder.uiState.dynamicColorEnabled)
    assertEquals(3, persistedEvents.size)

    // Volver a Sistema respeta cambios en tiempo real del modo oscuro del sistema operativo
    assertTrue(holder.selectThemePreference(ThemePreference.SISTEMA))
    holder.updateSystemInDarkTheme(false)
    assertFalse(holder.uiState.isDarkTheme)
    holder.updateSystemInDarkTheme(true)
    assertTrue(holder.uiState.isDarkTheme)
    holder.completePendingFrameTrace()
    assertFalse(holder.hasPendingFrameTrace())
  }

  @Test
  fun auditoriaDeLayoutAseguraFormasRedondeadasYEspaciadoUniforme() {
    val uiRoots =
      listOf(
        File("src/main/kotlin/com/nexttools/app/ui"),
        File("app/src/main/kotlin/com/nexttools/app/ui"),
      )
    val uiDir = uiRoots.firstOrNull { it.exists() && it.isDirectory }
    assertNotNull("No se encontró el directorio ui/ para auditar formas y espaciados.", uiDir)

    val strayRoundedShapes = mutableListOf<String>()
    val strayHardcodedColors = mutableListOf<String>()
    val undersizedIconButtons = mutableListOf<String>()
    val undersizedIconButtonRegex = Regex("""TactileIconButton\([^)]*\.size\(\s*([1-3]?\d|4[0-7])\.dp\s*\)""")
    uiDir!!.walkTopDown()
      .filter { it.isFile && it.extension == "kt" }
      .forEach { file ->
        val content = file.readText()
        if (file.name != "Theme.kt" && content.contains("RoundedCornerShape(")) {
          strayRoundedShapes.add(file.name)
        }
        val isThemeFile = file.parentFile?.name == "theme"
        if (!isThemeFile && content.contains("Color(0x")) {
          strayHardcodedColors.add(file.name)
        }
        if (undersizedIconButtonRegex.containsMatchIn(content)) {
          undersizedIconButtons.add(file.name)
        }
      }
    assertTrue(
      "Se detectaron instancias locales de RoundedCornerShape fuera de Theme.kt: $strayRoundedShapes",
      strayRoundedShapes.isEmpty(),
    )
    assertTrue(
      "Se detectaron colores hexadecimales Color(0x...) fuera de ui/theme/: $strayHardcodedColors",
      strayHardcodedColors.isEmpty(),
    )
    assertTrue(
      "Se detectaron TactileIconButton con área táctil inferior a 48.dp: $undersizedIconButtons",
      undersizedIconButtons.isEmpty(),
    )

    val mainScreens = listOf("HardwareScreen.kt", "SensorsScreen.kt", "NetworkScreen.kt", "RecordsScreen.kt")
    mainScreens.forEach { screenName ->
      val screenFile = File(uiDir, "screens/$screenName")
      assertTrue("Debe existir la pantalla principal $screenName", screenFile.exists())
      val text = screenFile.readText()
      assertTrue(
        "$screenName debe usar NextToolsSpacing.sectionGap para mantener ritmo vertical uniforme.",
        text.contains("NextToolsSpacing.sectionGap"),
      )
      assertTrue(
        "$screenName debe usar adaptiveListContentPadding() para márgenes seguros.",
        text.contains("adaptiveListContentPadding()"),
      )
    }

    // Invariantes de jerarquía de espaciado y formas oficiales
    assertTrue(NextToolsSpacing.screenHorizontal > NextToolsSpacing.sectionGap)
    assertTrue(NextToolsSpacing.sectionGap > NextToolsSpacing.bentoGap)
    assertTrue(NextToolsSpacing.bentoGap > NextToolsSpacing.controlGap)
    assertTrue(NextToolsSpacing.controlGap > NextToolsSpacing.inlineGap)
    assertTrue(NextToolsSpacing.inlineGap > NextToolsSpacing.microGap)
    assertTrue(NextToolsSpacing.cardHorizontal >= NextToolsSpacing.cardVertical)
    assertTrue(NextToolsSpacing.bottomDockClearance.value >= 96f)
    assertNotNull(NextToolsDockShape)
    assertNotNull(NextToolsSheetShape)

    // Contrato de etiquetas Perfetto / android.os.Trace (máximo obligatorio 127 caracteres)
    val traceLabels =
      listOf(
        ThemeStateHolder.TRACE_THEME_STATE_MUTATION,
        ThemeStateHolder.TRACE_THEME_APPLY,
        ThemeStateHolder.TRACE_THEME_TRANSITION_FRAME,
        ThemeStateHolder.THEME_TOGGLE_TEST_TAG,
      )
    traceLabels.forEach { label ->
      assertTrue("Etiqueta diagnóstica vacía o mayor a 127 chars: '$label'", label.isNotBlank() && label.length <= 127)
    }
  }

  @Test
  fun reglasProguardOptimizanRecorteYSalvaguardanTrazasYJni() {
    val proguardFile =
      listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro"))
        .firstOrNull { it.exists() && it.isFile }
    assertNotNull("No se encontró app/proguard-rules.pro para auditar las reglas R8.", proguardFile)
    val rules = proguardFile!!.readText()

    // Reglas personalizadas de recorte agresivo de código muerto y metadatos de depuración
    assertTrue(rules.contains("-assumenosideeffects class kotlin.jvm.internal.Intrinsics"))
    assertTrue(rules.contains("-assumenosideeffects class androidx.camera.core.Logger"))
    assertTrue(rules.contains("-assumenosideeffects class androidx.compose.runtime.ComposerKt"))
    assertTrue(rules.contains("-assumevalues class kotlinx.coroutines.DebugKt"))
    assertTrue(rules.contains("-assumevalues class com.nexttools.app.BuildConfig"))
    assertTrue(rules.contains("-keep,allowshrinking,allowobfuscation class * implements androidx.camera.core.impl.Quirk"))

    // Evita reglas excesivamente amplias que retienen módulos huérfanos de vídeo o métodos muertos
    assertFalse(
      "Evitar '-keep class * implements androidx.camera.core.impl.Quirk { *; }' que retiene quirks de vídeo no usados.",
      rules.contains("-keep class * implements androidx.camera.core.impl.Quirk { *; }"),
    )
    assertFalse(
      "Nunca eliminar android.os.Trace en Release/benchmarkRelease para no romper Macrobenchmark 120 FPS.",
      rules.contains("-assumenosideeffects class android.os.Trace"),
    )

    // Salvaguardas esenciales de JNI (.so), Swappy Frame Pacing y arranque CameraX/Compose
    assertTrue(rules.contains("native <methods>;"))
    assertTrue(rules.contains("com.google.androidgamesdk.**"))
    assertTrue(rules.contains("SwappyNativeBridge"))
    assertTrue(rules.contains("Camera2Config\$DefaultProvider"))
    assertTrue(rules.contains("PathIteratorPreApi34Impl"))
  }

  private companion object {
    const val MAX_LINES_PER_FILE = 450
  }
}
