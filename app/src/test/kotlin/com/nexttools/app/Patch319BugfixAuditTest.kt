package com.nexttools.app

import com.nexttools.app.data.security.LocalPasswordVaultStore
import com.nexttools.app.data.security.PasswordAndVaultCryptoEngine
import com.nexttools.app.data.security.PasswordGeneratorConfig
import com.nexttools.app.data.security.PasswordGeneratorMode
import com.nexttools.app.ui.navigation.resolveDockHiddenTranslationY
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite determinista de regresión del Parche 3.1.9 (Compilación 49):
 * valida los 7 hallazgos de privacidad de pantalla, desbloqueo de bóveda, blindaje de almacén
 * cifrado, frases de 10 palabras, radar Bluetooth BLE, barra inferior sin animaciones y audio.
 */
class Patch319BugfixAuditTest {

  private fun projectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/build.gradle.kts").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }

  private fun readMain(relPath: String): String =
    File(projectRoot(), "app/src/main/kotlin/com/nexttools/app/$relPath").readText()

  @Test
  fun frasesMemorablesSoportanHastaDiezPalabrasYCambioDeModoNormalizaLargo() {
    val cfg8 = PasswordGeneratorConfig(mode = PasswordGeneratorMode.FRASE_MEMORABLE, wordCount = 8, passphraseSeparator = "-")
    val cfg9 = cfg8.copy(wordCount = 9)
    val cfg10 = cfg8.copy(wordCount = 10)

    val phrase9 = PasswordAndVaultCryptoEngine.generate(cfg9)
    val phrase10 = PasswordAndVaultCryptoEngine.generate(cfg10)
    assertEquals(9, phrase9.split("-").size)
    assertEquals(10, phrase10.split("-").size)

    val strength8 = PasswordAndVaultCryptoEngine.evaluateStrength(PasswordAndVaultCryptoEngine.generate(cfg8), cfg8)
    val strength10 = PasswordAndVaultCryptoEngine.evaluateStrength(phrase10, cfg10)
    assertTrue(
      "Una frase de 10 palabras debe superar en bits a una de 8 palabras",
      strength10.entropyBits > strength8.entropyBits,
    )

    // Cambio desde PIN (6 dígitos) hacia Clave debe restaurar un largo válido en 12..64
    val pinCfg = PasswordGeneratorConfig(mode = PasswordGeneratorMode.PIN, length = 6)
    val backToRandom = PasswordAndVaultCryptoEngine.normalizeConfigForMode(pinCfg, PasswordGeneratorMode.ALEATORIA)
    assertEquals(PasswordGeneratorMode.ALEATORIA, backToRandom.mode)
    assertTrue("El largo al volver de PIN debe quedar en 12..64", backToRandom.length in 12..64)

    // Cambio desde Clave (24 caracteres) hacia PIN debe ajustar a 4..12
    val longRandom = PasswordGeneratorConfig(mode = PasswordGeneratorMode.ALEATORIA, length = 24)
    val toPin = PasswordAndVaultCryptoEngine.normalizeConfigForMode(longRandom, PasswordGeneratorMode.PIN)
    assertEquals(PasswordGeneratorMode.PIN, toPin.mode)
    assertTrue("El largo al cambiar a PIN debe quedar en 4..12", toPin.length in 4..12)

    // Cambio hacia Frase debe ajustar wordCount a 4..10
    val outOfRangeWords = PasswordGeneratorConfig(mode = PasswordGeneratorMode.ALEATORIA, wordCount = 15)
    val toPhrase = PasswordAndVaultCryptoEngine.normalizeConfigForMode(outOfRangeWords, PasswordGeneratorMode.FRASE_MEMORABLE)
    assertEquals(10, toPhrase.wordCount)
  }

  @Test
  fun busquedaDeBovedaNormalizaTildesYMayusculas() {
    assertEquals("credito", LocalPasswordVaultStore.normalizeSearchText("Crédito"))
    assertEquals("telefono movil", LocalPasswordVaultStore.normalizeSearchText("  Teléfono Móvil  "))
    assertEquals("clave rapida", LocalPasswordVaultStore.normalizeSearchText("CLAVE RÁPIDA"))
    assertEquals("", LocalPasswordVaultStore.normalizeSearchText("   "))
  }

  @Test
  fun barraInferiorSinAnimacionesSaleFueraDePantallaAlOcultarsePorCompleto() {
    val dockHeight = 200f
    // Con animaciones activas: desplazamiento progresivo completo
    assertEquals(0f, resolveDockHiddenTranslationY(0f, dockHeight, animatorsEnabled = true), 0.01f)
    assertEquals(112f, resolveDockHiddenTranslationY(0.5f, dockHeight, animatorsEnabled = true), 0.01f)
    assertEquals(224f, resolveDockHiddenTranslationY(1f, dockHeight, animatorsEnabled = true), 0.01f)

    // Sin animaciones del sistema: deriva suave intermedia y salida completa fuera de pantalla al concluir
    assertEquals(6f, resolveDockHiddenTranslationY(0.5f, dockHeight, animatorsEnabled = false), 0.01f)
    assertEquals(
      "Al ocultarse sin animaciones debe desplazarse fuera del área táctil",
      224f,
      resolveDockHiddenTranslationY(1f, dockHeight, animatorsEnabled = false),
      0.01f,
    )
  }

  @Test
  fun auditoriaEstructuralDeCorreccionesDelParche319() {
    val vaultCard = readMain("ui/components/PasswordAndVaultCard.kt")
    val collapsibleIdx = vaultCard.indexOf("CollapsibleGlassCard(")
    val flagSecureIdx = vaultCard.indexOf("FLAG_SECURE")
    assertTrue("CollapsibleGlassCard debe existir en PasswordAndVaultCard", collapsibleIdx >= 0)
    assertTrue(
      "FLAG_SECURE debe aplicarse dentro del cuerpo desplegado de CollapsibleGlassCard (no siempre activo)",
      flagSecureIdx > collapsibleIdx,
    )
    assertTrue(
      "PasswordAndVaultCard debe normalizar la configuración al cambiar de modo",
      vaultCard.contains("normalizeConfigForMode(config, mode)"),
    )

    val savedVault = readMain("ui/components/SavedPasswordsVaultSection.kt")
    val savedCard = readMain("ui/components/SavedPasswordEntryCard.kt")
    assertTrue("Debe refrescar isDeviceSecure en ON_RESUME", savedVault.contains("Lifecycle.Event.ON_RESUME"))
    assertTrue("Debe confirmar con AlertDialog antes de vaciar toda la bóveda", savedVault.contains("AlertDialog("))
    assertTrue("Debe usar LocalLocale observable en lugar de Locale.getDefault()", savedCard.contains("LocalLocale.current.platformLocale"))
    assertFalse("No debe usar Locale.getDefault() en SavedPasswordsVaultSection", savedVault.contains("Locale.getDefault()"))
    assertFalse("No debe usar Locale.getDefault() en SavedPasswordEntryCard", savedCard.contains("Locale.getDefault()"))
    assertTrue("Debe manejar VaultReadResult.ReadError sin fingir bóveda vacía", savedVault.contains("VaultReadResult.ReadError"))
    assertTrue(
      "ON_PAUSE solo debe bloquear una bóveda ya abierta o con carga activa sin cancelar BiometricPrompt en curso",
      savedVault.contains("if (isUnlocked || activeVaultJob?.isActive == true) lockVaultInMemory()"),
    )

    val vaultStore = readMain("data/security/LocalPasswordVaultStore.kt")
    assertTrue("LocalPasswordVaultStore debe exponer VaultReadResult", vaultStore.contains("sealed interface VaultReadResult"))
    assertTrue("LocalPasswordVaultStore debe limpiar búferes en claro con Arrays.fill", vaultStore.contains("Arrays.fill("))

    val bleCard = readMain("ui/components/BleRadarCard.kt")
    assertTrue(
      "BleRadarCard debe usar errorHandled atómico para no perder errores síncronos de arranque",
      bleCard.contains("errorHandled.compareAndSet(false, true)"),
    )

    val toolsVm = readMain("ui/viewmodel/ToolsSensorsViewModel.kt")
    val stopAudioCalls = Regex("""stopActiveAudioJobs\(\)""").findAll(toolsVm).count()
    assertTrue(
      "ToolsSensorsViewModel debe unificar la detención de pruebas de audio (encontradas: $stopAudioCalls)",
      stopAudioCalls >= 6,
    )

    val fastlane49 = File(projectRoot(), "fastlane/metadata/android/es-ES/changelogs/49.txt").readText().trim()
    assertTrue(
      "Fastlane 49.txt debe tener entre 50 y 500 caracteres (actual: ${fastlane49.length})",
      fastlane49.length in 50..500,
    )
  }
}
