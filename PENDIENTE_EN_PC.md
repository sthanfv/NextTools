# Lista de Pasos Pendientes en PC y Publicación — NextTools (`v2.9.8` / `versionCode = 39`)

Esta guía reúne **únicamente** las tareas manuales exclusivas del propietario en GitHub, F-Droid / IzzyOnDroid y Google Play Console. Todo lo automatizable desde el PC ya fue completado y verificado.

---

## Completado y verificado

- **Validación y compilación `v2.9.8` (`versionCode = 39`):**
  - Detekt (`:app:detekt`, `:baselineprofile:detekt`), pruebas unitarias JVM, Lint y Baseline Profile aprobados.
  - Flujo ligero para desarrollo diario configurado (`gradle.properties` con `-Xmx3072m` + `org.gradle.workers.max=2` y tarea `verifyQuickLocal`).
  - APK Release R8 oficial firmado con la llave definitiva (`CN=sthanfv`, huella SHA-256 `b5bac7d7b77286369eb4c7132bbb233f214269f1a9e9a2e6d6b85e7e9d9dbb55`) y publicado en GitHub Releases (`v2.9.8-b39-amoled`).
- **Auditoría de secretos en el historial de Git:**
  - `git log --all --stat -- '*.jks' '*.keystore' '*.properties' '*.pem' '*.p12' '.env'` verificado: **0 llaves, 0 credenciales y 0 archivos `.env` / `keystore.properties` / `local.properties` en el historial** (únicamente `gradle.properties` y `gradle-wrapper.properties`).
- **Galería en `README.md` y capturas de tienda:**
  - 8 capturas limpias (sin coordenadas GPS, sin MAC/DNS del ISP y sin artefactos de desplazamiento) publicadas en `docs/screenshots/`, en la rejilla 4×2 de `README.md` y copiadas a `fastlane/metadata/android/es-ES/images/phoneScreenshots/1.jpg` … `8.jpg`.

---

## 1. Comandos útiles de referencia en tu PC

```bash
# Validación rápida diaria (~1–2 min, sin saturar la PC):
./gradlew verifyQuickLocal

# Compilar solo el APK Release instalable (~5–6 min):
./gradlew assembleRelease

# Generar paquete .aab estricto para Google Play (excluye REQUEST_INSTALL_PACKAGES):
./gradlew bundleRelease -PplayStoreStrict=true

# Validar sabor Power Root (opcional si publicas edición Root):
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest -PenablePowerRoot=true
```

---

## 2. Antes de Pasar GitHub de Privado a Público

1. **Activar canales reales de donación** en `.github/FUNDING.yml` (descomenta únicamente las cuentas que ya tengas activas: GitHub Sponsors, Ko-fi, Liberapay, Buy Me a Coffee, PayPal, etc.).
2. **Activar seguridad en GitHub:** *Settings → Code security → Private vulnerability reporting*.

---

## 3. Activos Gráficos Faltantes para F-Droid / IzzyOnDroid / Google Play

En `fastlane/metadata/android/es-ES/images/` ya están las 8 capturas (`phoneScreenshots/1.jpg` … `8.jpg`). Solo falta exportar desde tu diseño oficial:

- `fastlane/metadata/android/es-ES/images/icon.png` — **512 × 512 px** (PNG sin transparencia para Google Play).
- `fastlane/metadata/android/es-ES/images/featureGraphic.png` — **1024 × 500 px** (banner de Google Play).

*(Opcional)* Más adelante puedes reemplazar `2.jpg` (*Escudo APK*) y `4.jpg` (*Monitor de Batería*) por capturas nativas de una sola pantalla para mayor nitidez (`900 px` de ancho).

---

## 4. Requisitos Finales Exclusivos de Google Play Console

1. **URL pública HTTPS de Política de Privacidad:** activa *GitHub Pages* cuando publiques el repo (apuntando a `PRIVACY_POLICY.md`) o publica el texto en un dominio propio.
2. **Videos cortos y formularios de permisos sensibles:**
   - `BIND_VPN_SERVICE` (*Cortafuegos local 100 % en el dispositivo*).
   - `FOREGROUND_SERVICE_SPECIAL_USE` (servicio del cortafuegos mientras el usuario lo mantiene activo).
   - `PACKAGE_USAGE_STATS` (peso/caché real y consumo de red por app).
   - `REQUEST_DELETE_PACKAGES` (desinstalación iniciada por el usuario desde *Limpieza*).
   - Explicar que `ShizukuProvider` / `INTERACT_ACROSS_USERS_FULL` es una integración opcional.
3. **Cuestionario *Data Safety*:** declarar que no hay recolección, venta ni compartición automática de datos.
4. **Cuentas personales nuevas:** cumplir **12 testers durante 14 días consecutivos** antes de abrir a producción.
5. **Donaciones en versión Play:** no enlazar a Ko-fi/PayPal dentro de la compilación subida a Play Store.
