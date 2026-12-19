# Política de Seguridad — NextTools

Gracias por ayudar a mantener **NextTools** seguro para todos. La privacidad local y la seguridad verificable son prioridades absolutas del proyecto.

## Versiones con Soporte

| Versión | Soporte de seguridad |
| :--- | :--- |
| `2.9.x` (actual: `2.9.0` / `29`) | ✅ Soportada |
| `< 2.9.0` | ❌ Sin soporte (actualiza a la última versión) |

## Cómo Reportar una Vulnerabilidad

**No publiques vulnerabilidades de seguridad en un Issue público.**

Por favor, utiliza la opción privada del repositorio en GitHub:

1. Ve a la pestaña **Security** del repositorio.
2. Pulsa **Report a vulnerability** (*GitHub Security Advisories*).
3. Incluye una descripción clara, la edición afectada (**Estándar** o **Power Root**), la versión de Android y los pasos para reproducir el problema.

## Qué Áreas Son de Mayor Interés

- Cifrado local y manejo de claves en memoria (`MultiLayerVaultCipher` / `PasswordAndVaultCryptoEngine`).
- Sanitización de archivos y rutas (`PhotoExifPrivacyEngine`, `PdfPrivacyToolboxEngine`, `FileProvider`, `cacheDir/shared_media/`).
- Cortafuegos VPN local (`LocalFirewallVpnService`) y persistencia (`FirewallPersistenceReceiver`).
- Validación de comandos privilegiados (`PrivilegeCommandPolicy`, puente Shizuku Nivel 2 y backend Root Nivel 3).
- Análisis de enlaces y códigos QR (`BarcodeSecurityAnalyzer`).

## Tiempos de Respuesta Estimados

- **Acuse de recibo:** en un plazo objetivo de 72 horas.
- **Evaluación y plan de corrección:** según la gravedad (prioridad alta para fallos de cifrado, privilegios o fugas locales).
- **Divulgación coordinada:** agradecemos mantener el detalle privado hasta publicar una versión corregida en *Releases*.
