# Lista de Pasos Pendientes en PC — NextTools (`v2.9.8` / `versionCode = 38`)

> **Nota de sincronización (v2.9.8 Comp. 38):** En este repositorio se configuró directamente **`versionName = "2.9.8"`** y **`versionCode = 38`** para que se instale limpiamente encima de tu compilación local **`v2.9.8 (37)`** sin saltar a `3.0.0`. Incluye el nuevo diálogo de novedades de 3 pestañas (*Actual / Funciones / Historial*), el acceso permanente desde *Acerca de NextTools*, el changelog `fastlane/metadata/android/es-ES/changelogs/38.txt` y las optimizaciones recientes de limpieza y orden.

Esta guía reúne **únicamente** las tareas que no pueden ejecutarse dentro de este entorno sin JDK/Android SDK, ni desde un repositorio privado.

---

## 1. Compilar y Validar el APK `v2.9.8 (38)` en tu Computador

```bash
git pull origin main

# 1. Pruebas unitarias (incl. Plan de Cura v2.9.0, visor PDF ARGB_8888, NX2, Opción B, Historial incremental y reglas)
./gradlew :app:testDebugUnitTest :app:detekt :app:compileDebugAndroidTestKotlin --no-daemon

# 2. Compilar sabor Estándar (Debug y Release)
./gradlew :app:assembleStandardDebug
./gradlew :app:assembleStandardRelease

# 3. Validar sabor Power Root (opcional si publicas edición Root)
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest -PenablePowerRoot=true

# 4. Generar paquete .aab para Google Play (cuando tengas keystore de producción)
./gradlew :app:bundleStandardRelease
```

---

## 2. Antes de Pasar GitHub de Privado a Público

1. **Revisar historial antiguo de Git** (comprobar que nunca se subieron llaves o secretos):
   ```bash
   git log --all --stat -- '*.jks' '*.keystore' '*.properties' '*.pem' '*.p12' '.env'
   ```
   Si devuelve vacío, es seguro pasar a público.
2. **Activar canales reales de donación** en `.github/FUNDING.yml` (descomenta únicamente las cuentas que ya tengas activas: GitHub Sponsors, Ko-fi, Liberapay, Buy Me a Coffee, PayPal, etc.).
3. **Activar seguridad en GitHub:** *Settings → Code security → Private vulnerability reporting*.
4. **Publicar etiqueta de versión (`git tag v2.9.3`)** y subir al *Release* el APK junto con su suma `SHA-256`:
   ```bash
   sha256sum app/build/outputs/apk/release/*.apk > SHA256SUMS.txt
   ```
5. **Añadir capturas reales en `README.md`** (4–6 imágenes en modo claro y oscuro, incluyendo el Plan de Cura Guiada al 100 % de v2.9.0).

---

## 3. Activos Gráficos para F-Droid / IzzyOnDroid / Google Play

Ya creamos los textos en `fastlane/metadata/android/es-ES/`. Solo falta agregar en esa carpeta las imágenes reales exportadas desde el teléfono o Figma/diseño:

- `fastlane/metadata/android/es-ES/images/icon.png` — **512 × 512 px** (PNG sin transparencia para Google Play).
- `fastlane/metadata/android/es-ES/images/featureGraphic.png` — **1024 × 500 px** (banner de Google Play).
- `fastlane/metadata/android/es-ES/images/phoneScreenshots/` — **4 a 8 capturas** PNG/JPG (`1.png`, `2.png`, ...) en modo claro y oscuro.

> **F-Droid / IzzyOnDroid:** `dependenciesInfo` ya quedó desactivado en `app/build.gradle.kts` para compilaciones reproducibles. Recomendación: aplica primero a **IzzyOnDroid** (más rápido) y luego a **F-Droid** oficial cuando el repo sea público.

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
5. **Donaciones en versión Play:** no enlazar a Ko-fi/PayPal dentro de la compilación subida a Play Store (usar *Google Play Billing* si en el futuro agregas pago único *Colaborador*).
