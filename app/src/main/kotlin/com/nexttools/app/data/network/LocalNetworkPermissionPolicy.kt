package com.nexttools.app.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import java.util.Locale

/**
 * Política oficial de permiso de Red Local para Android 17 (API 37+, `ACCESS_LOCAL_NETWORK`).
 *
 * Reglas oficiales de Android (`local-network-permission`):
 * - En API 26–36 no debe solicitarse `ACCESS_LOCAL_NETWORK` en tiempo de ejecución.
 * - En API 37+ (`targetSdk >= 37`), el tráfico LAN directo (escáner de subred, ping al router y
 *   pruebas manuales hacia IPs privadas o dominios `.local`) requiere comprobar y solicitar
 *   `Manifest.permission.ACCESS_LOCAL_NETWORK` (grupo `NEARBY_DEVICES` / Dispositivos cercanos).
 * - Si el usuario ya concedió otro permiso del mismo grupo (p. ej. Bluetooth BLE), Android 17 lo
 *   autoriza automáticamente sin volver a preguntar.
 * - Ante denegación o revocación, se presenta explicación clara (aprovechando el reinicio de
 *   contador de Android 17 con `shouldShowRequestPermissionRationale`) y acceso directo a Ajustes.
 */
object LocalNetworkPermissionPolicy {

  /**
   * Estado reactivo del permiso `ACCESS_LOCAL_NETWORK` (Android 17 / API 37+) para el Radar LAN.
   */
  data class UiState(
    val requiresRuntimePermission: Boolean,
    val hasPermission: Boolean,
    val shouldShowRationale: Boolean,
    val wasDenied: Boolean,
    val onRequestScanOrPermission: () -> Unit,
    val onOpenAppSettings: () -> Unit,
  )

  const val API_LEVEL_ANDROID_17 = 37
  @SuppressLint("InlinedApi")
  const val PERMISSION_ACCESS_LOCAL_NETWORK = Manifest.permission.ACCESS_LOCAL_NETWORK

  const val RATIONALE_MESSAGE_ES =
    "En Android 17, descubrir equipos en tu Wi-Fi y medir la latencia de tu router requiere el permiso de " +
      "Red local (dentro de Dispositivos cercanos). Se usa 100 % dentro de tu Wi-Fi y comparte grupo con Bluetooth cercano."

  const val DENIED_MESSAGE_ES =
    "Permiso de red local denegado. En Android 17 puedes reintentar desde aquí o activarlo en Ajustes → Permisos → Dispositivos cercanos."

  const val BLOCKED_SCAN_MESSAGE_ES =
    "Concede el permiso de red local (Dispositivos cercanos) para escanear tu Wi-Fi en Android 17."

  const val BLOCKED_LOCAL_PROBE_MESSAGE_ES =
    "En Android 17 las pruebas hacia direcciones de tu red local requieren permiso de Red local (Dispositivos cercanos)."

  /**
   * Indica si la versión actual de Android exige el permiso en tiempo de ejecución `ACCESS_LOCAL_NETWORK`.
   */
  fun requiresRuntimePermission(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= API_LEVEL_ANDROID_17

  /**
   * Evalúa si la app cuenta con acceso autorizado a la red local LAN en esta versión de Android.
   */
  fun hasPermission(
    context: Context,
    sdkInt: Int = Build.VERSION.SDK_INT,
  ): Boolean {
    if (!requiresRuntimePermission(sdkInt)) return true
    return ContextCompat.checkSelfPermission(context, PERMISSION_ACCESS_LOCAL_NETWORK) ==
      PackageManager.PERMISSION_GRANTED
  }

  /**
   * Consulta `ActivityCompat.shouldShowRequestPermissionRationale` siguiendo la guía oficial de
   * permisos en tiempo de ejecución (y la estrategia de reinicio de contador de Android 17).
   */
  fun shouldShowRationale(
    context: Context,
    sdkInt: Int = Build.VERSION.SDK_INT,
  ): Boolean {
    if (!requiresRuntimePermission(sdkInt)) return false
    val activity = findHostActivity(context) ?: return false
    return ActivityCompat.shouldShowRequestPermissionRationale(activity, PERMISSION_ACCESS_LOCAL_NETWORK)
  }

  /**
   * Determina si un host o dirección IP introducida por el usuario apunta a la red local LAN
   * (RFC 1918, enlace local 169.254.0.0/16, mDNS `.local` o IPv6 ULA/link-local), excluyendo
   * Internet público y loopback (`127.x` / `::1`) conforme a la especificación oficial de LNP.
   */
  fun isLocalNetworkHost(rawHost: String): Boolean {
    val clean = extractHostCandidate(rawHost)
    if (clean.isEmpty()) return false
    if (clean.endsWith(".local")) return true
    if (clean.contains(':')) {
      val firstHextet = clean.substringBefore(':')
      if (firstHextet.length == 4 && firstHextet.all { it in '0'..'9' || it in 'a'..'f' }) {
        val prefix2 = firstHextet.substring(0, 2)
        val prefix3 = firstHextet.substring(0, 3)
        if (prefix2 == "fc" || prefix2 == "fd" || prefix3 in setOf("fe8", "fe9", "fea", "feb")) return true
      }
      return false
    }
    if (NetworkRepository.extractPrivateSubnetPrefix(clean) != null) return true
    val parts = clean.split('.')
    if (parts.size == 4) {
      val octets = parts.map { it.toIntOrNull() ?: return false }
      if (octets.all { it in 0..255 } && octets[0] == 169 && octets[1] == 254) return true
    }
    return false
  }

  private fun extractHostCandidate(rawHost: String): String {
    val noScheme =
      rawHost
        .trim()
        .lowercase(Locale.ROOT)
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .trim()
    if (noScheme.startsWith("[")) {
      return noScheme.substringAfter('[').substringBefore(']').substringBefore('%')
    }
    val colonCount = noScheme.count { it == ':' }
    return if (colonCount >= 2) noScheme.substringBefore('%') else noScheme.substringBefore(':')
  }

  /**
   * Construye un resultado de diagnóstico claro y rápido cuando una sonda manual hacia una IP local
   * no puede ejecutarse en Android 17 sin `ACCESS_LOCAL_NETWORK`, evitando 12+ segundos de timeouts falsos.
   */
  fun buildBlockedLocalProbeResult(toolName: String, rawHost: String): NetworkDiagnosticResult {
    val host = NetworkRepository.sanitizeHostInput(rawHost).ifBlank { rawHost.trim() }
    return NetworkDiagnosticResult(
      toolName = toolName,
      targetHost = host,
      success = false,
      packetLossPercent = 100,
      reportLog =
        "$BLOCKED_LOCAL_PROBE_MESSAGE_ES\n\n" +
          "Destino local detectado: $host\n" +
          "Cómo habilitarlo:\n" +
          "1. Ve a Internet → Red Local y pulsa «Permitir y escanear red local».\n" +
          "2. O activa «Dispositivos cercanos» en Ajustes → Aplicaciones → NextTools → Permisos.\n\n" +
          "Las pruebas hacia servidores públicos de Internet (Cloudflare, Google, Quad9, etc.) siguen funcionando sin este permiso.",
    )
  }

  /**
   * Abre la pantalla de detalles de la app en Ajustes del sistema para que el usuario reactive
   * «Dispositivos cercanos / Red local» si fue revocado previamente.
   */
  fun createAppSettingsIntent(packageName: String): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.fromParts("package", packageName, null)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

  private fun findHostActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
      if (current is Activity) return current
      current = current.baseContext
    }
    return null
  }
}
