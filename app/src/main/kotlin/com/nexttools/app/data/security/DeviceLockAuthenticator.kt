package com.nexttools.app.data.security

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Autenticación nativa sin fricción usando exactamente el mismo desbloqueo configurado en el
 * teléfono (huella, rostro, PIN, patrón o contraseña), sin librerías externas adicionales.
 */
object DeviceLockAuthenticator {

  /** Indica si el teléfono tiene un bloqueo de pantalla seguro configurado. */
  fun isDeviceSecure(context: Context): Boolean {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
    return runCatching { km.isDeviceSecure }.getOrDefault(false)
  }

  /** Abre los ajustes de seguridad del sistema para que el usuario active huella, PIN o patrón. */
  fun openSecuritySettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
      runCatching {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }
  }

  /**
   * Crea el `Intent` oficial de respaldo para API 26–29 (`KeyguardManager.createConfirmDeviceCredentialIntent`).
   */
  @Suppress("DEPRECATION")
  fun createLegacyConfirmIntent(
    context: Context,
    title: String,
    subtitle: String,
  ): Intent? {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
    return runCatching { km.createConfirmDeviceCredentialIntent(title, subtitle) }.getOrNull()
  }

  /**
   * Lanza el diálogo nativo `BiometricPrompt` en Android 11+ (API 30+) aceptando huella/rostro o
   * la credencial del propio teléfono (PIN, patrón o contraseña).
   */
  fun authenticateWithBiometricPrompt(
    context: Context,
    title: String,
    subtitle: String,
    onAuthenticated: () -> Unit,
    onFailedOrCancelled: (String?) -> Unit,
  ): CancellationSignal? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val cancellation = CancellationSignal()
    return try {
      val prompt =
        BiometricPrompt.Builder(context)
          .setTitle(title)
          .setSubtitle(subtitle)
          .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
              BiometricManager.Authenticators.DEVICE_CREDENTIAL,
          )
          .build()
      prompt.authenticate(
        cancellation,
        ContextCompat.getMainExecutor(context),
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
            onAuthenticated()
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
            val isCancel =
              errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
            onFailedOrCancelled(if (isCancel) null else errString?.toString())
          }

          override fun onAuthenticationFailed() {
            // El propio diálogo del sistema muestra el reintento de huella
          }
        },
      )
      cancellation
    } catch (_: Throwable) {
      null
    }
  }
}
