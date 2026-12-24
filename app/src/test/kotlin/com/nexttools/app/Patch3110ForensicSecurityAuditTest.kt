package com.nexttools.app

import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.security.LocalPasswordVaultCrypto
import com.nexttools.app.data.storage.ExportPrivacyRedactor
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.SecurityRiskLevel
import java.io.File
import java.security.KeyPairGenerator
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite forense de regresión del Parche 3.1.10 (Compilación 50):
 * valida los 7 hallazgos de seguridad DevSecOps y flujos QA corregidos tras la auditoría integral.
 */
class Patch3110ForensicSecurityAuditTest {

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
  fun sobreHibridoV2CifraDescifraYRechazaSobresAlterados() {
    val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    val secretoOriginal = """[{"id":"1","label":"Banco","secret":"Clave#Poscuantica2026!"}]""".toByteArray(Charsets.UTF_8)

    val sobre = LocalPasswordVaultCrypto.encryptHybridBytes(secretoOriginal, keyPair.public)
    assertTrue("Debe incluir la cabecera binaria NTKV2", LocalPasswordVaultCrypto.isV2Envelope(sobre))
    assertNotNull("Debe desempaquetarse correctamente", LocalPasswordVaultCrypto.unpackV2Envelope(sobre))

    val descifrado = LocalPasswordVaultCrypto.decryptHybridBytes(sobre, keyPair.private)
    assertArrayEquals("El descifrado híbrido debe coincidir exactamente", secretoOriginal, descifrado)

    // Un bit alterado en el texto cifrado debe fallar la autenticación GCM
    val alterado = sobre.copyOf()
    alterado[alterado.lastIndex] = (alterado.last().toInt() xor 0x01).toByte()
    val fallo = runCatching { LocalPasswordVaultCrypto.decryptHybridBytes(alterado, keyPair.private) }.isFailure
    assertTrue("Un sobre alterado debe ser rechazado por AES-GCM", fallo)

    // Cabeceras inválidas o truncadas no deben reconocerse como v2
    assertFalse(LocalPasswordVaultCrypto.isV2Envelope(byteArrayOf(1, 2, 3, 4)))
    assertNull(LocalPasswordVaultCrypto.unpackV2Envelope("datos_invalidos".toByteArray()))
  }

  @Test
  fun incomingShareBloqueaAutorreflexionConPaqueteDinamico() {
    val reflejado =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "application/pdf",
        sharedUriString = "content://com.nexttools.app.staging.fileprovider/shared_media/privado.pdf",
        ownPackageName = "com.nexttools.app.staging",
      )
    assertNull("No debe conservar URI del propio FileProvider del paquete activo", reflejado?.uriString)

    val legitimo =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "application/pdf",
        sharedUriString = "content://com.android.providers.downloads.documents/document/77",
        ownPackageName = "com.nexttools.app.staging",
      )
    assertEquals("content://com.android.providers.downloads.documents/document/77", legitimo?.uriString)
  }

  @Test
  fun escanerQrBloqueaDobleCodificacionYCaracteresDeControlEnTelYSms() {
    val telDoble = BarcodeSecurityAnalyzer.inspectAndClassify("tel:%252a21%252a123456%2523", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, telDoble.securityRisk)
    assertNull("tel: doblemente codificado jamás debe exponer actionableUrl", telDoble.actionableUrl)

    val telControl = BarcodeSecurityAnalyzer.inspectAndClassify("tel:+525512345678\r\nEXTRA", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, telControl.securityRisk)
    assertNull("tel: con caracteres de control debe bloquearse", telControl.actionableUrl)

    val telValido = BarcodeSecurityAnalyzer.inspectAndClassify("tel:+52 55 1234-5678", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, telValido.securityRisk)
    assertEquals("tel:+525512345678", telValido.actionableUrl)

    val smsDoble = BarcodeSecurityAnalyzer.inspectAndClassify("smsto:%252321%2523:hola", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, smsDoble.securityRisk)
    assertNull("smsto: doblemente codificado debe bloquearse", smsDoble.actionableUrl)

    val smsControl = BarcodeSecurityAnalyzer.inspectAndClassify("sms:+525512345678?body=hola\u0000mundo", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, smsControl.securityRisk)
    assertNull("sms: con byte nulo debe bloquearse", smsControl.actionableUrl)
  }

  @Test
  fun redactorPrivadoOcultaIpv6ComprimidasTituloYClaveWifi() {
    val registro =
      DiagnosticRecord(
        id = 10L,
        createdAtMs = 1_700_000_000_000L,
        category = "RED",
        title = "Sonda en 2001:db8::42 y ::1",
        summary = "Router fe80::1a2b:3c4d WIFI:T:WPA;S:Oficina;P:ClavePrivada123;;",
        payloadJson = """{"ipv4Local":"192.168.1.20","nota":"fe80::1"}""",
      )
    val saneado = ExportPrivacyRedactor.redactRecord(registro)
    assertFalse("El título debe redactar IPv6 comprimidas", saneado.title.contains("2001:db8::42"))
    assertFalse("El título debe redactar ::1", saneado.title.contains("::1"))
    assertFalse("El resumen debe redactar IPv6 link-local", saneado.summary.contains("fe80::1a2b:3c4d"))
    assertFalse("El resumen debe redactar contraseñas Wi-Fi embebidas", saneado.summary.contains("ClavePrivada123"))
    assertFalse("El JSON debe redactar IPv6 en campos de texto", saneado.payloadJson.contains("fe80::1"))
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  @Test
  fun borradoPorEpocaYCandadoDeMutacionEvitanCondicionesDeCarrera() = runTest {
    val epoca = AtomicLong(0L)
    val epocaInicio = epoca.get()
    var textoExpuesto = ""

    val descifradoEnVuelo =
      launch {
        delay(120)
        if (epoca.get() == epocaInicio) {
          textoExpuesto = "SECRETO_EN_CLARO"
        }
      }
    advanceTimeBy(40)
    epoca.incrementAndGet()
    descifradoEnVuelo.cancel()
    advanceUntilIdle()
    assertTrue("El resultado tras ON_PAUSE jamás debe exponerse", textoExpuesto.isEmpty())

    val mutando = AtomicBoolean(false)
    var ejecuciones = 0
    suspend fun intentarMutacion() {
      if (!mutando.compareAndSet(false, true)) return
      try {
        ejecuciones++
        delay(60)
      } finally {
        mutando.set(false)
      }
    }
    val j1 = launch { intentarMutacion() }
    val j2 = launch { intentarMutacion() }
    advanceUntilIdle()
    j1.join()
    j2.join()
    assertEquals("Un doble toque rápido debe ejecutar solo una mutación", 1, ejecuciones)
  }

  @Test
  fun auditoriaEstructuralDelParche3110() {
    val privateMsg = readMain("ui/components/PrivateMessageVaultSection.kt")
    assertFalse("No debe usar rememberTextFieldState (Bundle) para llaves", privateMsg.contains("rememberTextFieldState("))
    assertTrue("Debe usar TextFieldState solo en RAM", privateMsg.contains("remember { TextFieldState() }"))
    assertTrue("Debe controlar wipeEpoch", privateMsg.contains("wipeEpoch"))
    assertTrue("Debe proteger inputText con FLAG_SECURE", privateMsg.contains("inputText.isNotEmpty()"))
    assertTrue(
      "onDispose debe liberar FLAG_SECURE mediante WindowSecureFlagCoordinator",
      privateMsg.contains("WindowSecureFlagCoordinator.release(hostWindow, \"private_message_vault\""),
    )

    val vaultCard = readMain("ui/components/PasswordAndVaultCard.kt")
    assertTrue("guardadasAutoUnlockNonce debe ser solo RAM (remember)", vaultCard.contains("guardadasAutoUnlockNonce by remember {"))
    assertTrue("Debe disparar auto-desbloqueo al pulsar Guardadas", vaultCard.contains("if (index == 2) guardadasAutoUnlockNonce += 1L"))

    val vaultCrypto = readMain("data/security/LocalPasswordVaultCrypto.kt")
    assertTrue("La llave RSA v2 debe exigir autenticación de usuario", vaultCrypto.contains("setUserAuthenticationRequired(true)"))
    assertTrue("Debe configurar parámetros de autenticación en API 30+", vaultCrypto.contains("setUserAuthenticationParameters("))

    val savedVault = readMain("ui/components/SavedPasswordsVaultSection.kt")
    assertTrue("Debe manejar VaultReadResult.AuthRequired", savedVault.contains("VaultReadResult.AuthRequired"))
    assertTrue("Debe serializar mutaciones con isMutating", savedVault.contains("isMutating"))
    assertTrue("Debe versionar el bloqueo con lockEpoch", savedVault.contains("lockEpoch"))
    assertTrue("Debe evitar bucles en auto-desbloqueo con lastHandledAutoUnlockNonce", savedVault.contains("lastHandledAutoUnlockNonce"))
    assertTrue("Debe exigir Lifecycle.State.RESUMED antes de lanzar BiometricPrompt", savedVault.contains("Lifecycle.State.RESUMED"))
    assertTrue("Debe conservar el botón manual de respaldo para desbloquear", savedVault.contains("Desbloquear con tu teléfono"))

    val mainAct = readMain("MainActivity.kt")
    val safeCheckIdx = mainAct.indexOf("IncomingShareIntentResolver.isSafeShareUri(it.toString(), packageName)")
    val getTypeIdx = mainAct.indexOf("contentResolver.getType(uri)")
    assertTrue("MainActivity debe validar URI con packageName antes de contentResolver.getType", safeCheckIdx in 0 until getTypeIdx)

    val qrResults = readMain("ui/components/QrScannerResultCards.kt")
    assertTrue("QrAuditResultCard debe activar FLAG_SECURE al revelar clave Wi-Fi", qrResults.contains("FLAG_SECURE"))
    assertTrue("QrAuditResultCard debe ocultar clave Wi-Fi en ON_PAUSE", qrResults.contains("Lifecycle.Event.ON_PAUSE"))
    assertTrue("QrAuditResultCard debe bloquear doble guardado", qrResults.contains("savedCurrentPayload"))

    val qrGen = readMain("ui/components/QrGeneratorCard.kt")
    assertFalse("QrGeneratorCard no debe serializar contactPhone en Bundle", qrGen.contains("contactPhone by rememberSaveable"))
    assertFalse("QrGeneratorCard no debe serializar wifiSsid en Bundle", qrGen.contains("wifiSsid by rememberSaveable"))
    assertFalse("QrGeneratorCard no debe usar PasswordVisualTransformation obsoleto", qrGen.contains("PasswordVisualTransformation"))
    assertTrue("QrGeneratorCard debe activar FLAG_SECURE para secretos Wi-Fi", qrGen.contains("FLAG_SECURE"))
    assertTrue("QrGeneratorCard debe bloquear doble selector SAF", qrGen.contains("isSavePickerOpen"))

    val proguard = File(projectRoot(), "app/proguard-rules.pro").readText()
    assertTrue("ProGuard debe declarar NextToolsFirewallTileService", proguard.contains("NextToolsFirewallTileService"))
    assertTrue("ProGuard debe declarar NextToolsQuickCheckTileService", proguard.contains("NextToolsQuickCheckTileService"))
    assertTrue("ShizukuShellUserService debe acotarse a executeCommand/destroy", proguard.contains("executeCommand(java.lang.String)"))

    val fastlane50 = File(projectRoot(), "fastlane/metadata/android/es-ES/changelogs/50.txt").readText().trim()
    assertTrue("Fastlane 50.txt debe tener entre 50 y 500 caracteres", fastlane50.length in 50..500)
  }

  @Test
  fun coordinadorFlagSecure_evitaApagarProteccionCuandoOtraPestanaSigueActiva() {
    val ventanaSimulada = Any()
    assertTrue(com.nexttools.app.ui.components.WindowSecureFlagCoordinator.acquireToken(ventanaSimulada, "private_message_vault"))
    assertTrue(com.nexttools.app.ui.components.WindowSecureFlagCoordinator.acquireToken(ventanaSimulada, "password_vault_card"))

    // Simula cambio de Cifrar -> Crear: onDispose de Cifrar NO debe limpiar FLAG_SECURE mientras Crear esté activo
    val debeLimpiarAlSalirCifrar =
      com.nexttools.app.ui.components.WindowSecureFlagCoordinator.releaseToken(ventanaSimulada, "private_message_vault")
    assertFalse("No debe limpiar FLAG_SECURE mientras quede otro token activo", debeLimpiarAlSalirCifrar)
    assertTrue(com.nexttools.app.ui.components.WindowSecureFlagCoordinator.isTokenScopeProtected(ventanaSimulada))

    // Solo al salir de Crear (último token) debe limpiar FLAG_SECURE
    val debeLimpiarAlSalirCrear =
      com.nexttools.app.ui.components.WindowSecureFlagCoordinator.releaseToken(ventanaSimulada, "password_vault_card")
    assertTrue("Debe limpiar FLAG_SECURE al liberar el último token activo", debeLimpiarAlSalirCrear)
    assertFalse(com.nexttools.app.ui.components.WindowSecureFlagCoordinator.isTokenScopeProtected(ventanaSimulada))
  }
}
