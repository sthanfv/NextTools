# NextTools v2.3.0

**NextTools** es una suite nativa de **auditoría de privacidad APK 100 % offline, escáner QR/barras anti-phishing, limpieza profunda SAF, modo juegos y diagnóstico avanzado** para **Android**, construida bajo el estándar oficial por capas de Android (`core/` · `domain/` · `data/` · `ui/`) con **Kotlin**, **Jetpack Compose**, **Material 3 Dynamic Color (Android 12+) + Liquid Glass** y **Baseline Profiles**, regulada por [`CODING_STANDARDS.md`](CODING_STANDARDS.md) y [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md).

> **Estándar Inmutable de Ingeniería (`CODING_STANDARDS.md`):** Todo archivo `.kt` en `app/src/main/kotlin/` está limitado estrictamente a **≤ 450 líneas** (verificado automáticamente por `ArchitectureStandardsTest`), toda tarea pesada corre con cola serializada (`Mutex`), timeout duro, backoff exponencial y cancelación cooperativa (`TaskOrchestrator`), y la caché LRU/TTL se purga automáticamente en `onTrimMemory()`.

---

## Arquitectura de Cumplimiento y APIs Públicas (Estándar Google Play Store)

1. **100 % APIs públicas del SDK Android:** Sin invocación de binarios `su`, sin escritura directa en nodos CPU del kernel, sin `KILL_BACKGROUND_PROCESSES` ni reflexión a interfaces no-SDK restringidas (`SystemProperties`, `PowerProfile`). `android:allowBackup="false"` garantiza almacenamiento local estricto.
2. **Material 3 Dynamic Color + Extended Icons + Buscador Rápido:** Paleta dinámica en Android 12+ (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) con opción para alternar a la paleta fija Liquid Glass, iconografía Material 3 Rounded optimizada mediante R8 y buscador global en la `TopAppBar`.
3. **Guías ADB reversibles con escudo anti-bootloop:** Los comandos de precompilación AOT/GameManager y UAD-NG permanecen disponibles únicamente como guía educativa copiable bajo acción voluntaria del usuario (`UadSafetyCatalog`).

---

## Módulos y Herramientas (v2.3.0)

### 1. Mi Equipo (`HardwareScreen` — 4 sub-secciones limpias a 120 FPS)
- **Salud:** Tarjeta resumen con jerarquía en 3 niveles, anillo `spring`, estado oficial **Thermal Throttling** (`PowerManager` en `Dispatchers.IO` cada 10 s), mosaicos Bento 2×2, salud real de batería por APIs públicas + `sysfs`, **Limpieza Rápida** honesta de caché temporal propia, interruptor de **Colores Dinámicos (Material 3)** y **Chequeo Técnico Completo (7 pruebas)**.
- **Escudo (Auditor de Privacidad y Permisos APK Offline):** Escaneo 100 % local cacheado en `TtlLruCache` y lista reciclable por paquete (`items(key=...)`); calcula SHA-256 en streaming de 64 KB (hasta `1.5 GB`), inspecciona **Split APKs (App Bundles)**, detecta combinaciones sensibles de permisos, `targetSdk` obsoleto, `FLAG_DEBUGGABLE`, origen *sideload*, rastreadores embebidos y consulta opcional por hash sin subir archivos.
- **Limpieza y Juegos:**
  - **Modo Juegos Nativo (`GameBoosterRepository`):** Activa `WifiLock` de baja latencia (liberado automáticamente en `ON_STOP`), acceso rápido a *No Molestar* y guías ADB copiables AOT + GameManager.
  - **Limpiador SAF + Duplicados Exactos (`DuplicateFileFinder`):** Escanea la carpeta autorizada (`OpenDocumentTree`) detectando basura segura, **duplicados exactos por tamaño → 8 KB → SHA-256**, borrado parcial exacto por URI y mapa de carpetas pesadas.
  - **Gestor de Apps y Guía UAD-NG (`UadSafetyCatalog`):** Clasifica paquetes por nivel de seguridad (*Recomendado / Precaución / Crítico*) con escudo anti-bootloop y guía ADB copiable.
- **Ficha y GPU:** Inspector nativo de **Pantalla**, **Códecs de hardware**, **Widevine DRM (`L1/L3`)**, **Cámaras reales (`Camera2`)**, ZRAM y frecuencias CPU.

### 2. Herramientas (`SensorsScreen` — 4 sub-secciones limpias sin relleno)
- **Utilidades:** Linterna LED (**Fija / SOS / Estrobo**) + Quick Settings Tile, expulsión acústica de agua/polvo (165 Hz) y **Sonómetro Ambiental (dB)** en RAM con espectro de 18 barras.
- **QR / Barras (CameraX + ZXing 100 % Offline):** Escaneo en vivo con marco guía y linterna o desde imagen de galería (`PickVisualMedia`), parser `WIFI:S:...` (SSID, seguridad y copia de clave), códigos comerciales (`EAN-13`, `UPC-A`, `Code-128`, `DataMatrix`, `PDF-417`), **auditoría anti-phishing** (`http://`, IP cruda, Punycode `xn--`, acortadores, `.apk`) y guardado en SQLite.
- **Sensores:** **Detector de Metales** calibrable a `0 µT`, **Luxómetro**, **Barómetro/Altímetro**, acelerómetro, **Brújula 3D fluida** y **Nivel de Burbuja háptico**.
- **GPS:** Coordenadas GNSS en vivo, mosaicos Bento satelitales e inventario deduplicado de chips físicos.

### 3. Internet (`NetworkScreen` — 3 sub-secciones equilibradas estilo WiFiman)
- **Estado:** Conectividad reactiva (`NetworkCallback` + `FLAG_INCLUDE_LOCATION_INFO`), **SSID y MAC Router (BSSID) reales**, **Modo 100 % Offline**, Wi-Fi 6E/7 con Sparkline RSSI, red móvil 4G/5G/dBm e IP pública manual.
- **Pruebas:** Calidad rápida, velocidad HTTPS (2 MB en RAM), Ping, DNS y auditoría **HTTPS TLS X.509** con mosaicos Bento de telemetría bajo `TaskOrchestrator`.
- **Red Local Enriquecida (`LanDeviceDiscoveryEngine`):** Descubre nombre real, tipo de equipo (*Windows, iPhone/Mac, Smart TV, Router, Impresora, IoT*), **MAC física y fabricante OUI** combinando **NetBIOS NBSTAT (UDP 137)**, **SSDP/UPnP (UDP 1900 + XML)**, **mDNS Bonjour (UDP 5353)**, banner HTTP y 16 puertos TCP.

### 4. Historial y Exportación (`RecordsScreen`) + Integración Nativa Android
- **SQLite v2 en modo WAL**, exportación SAF (**PDF A4**, **CSV endurecido** y **JSON**), comparador *Antes vs. Después*, **Widget Nativo Ultra-Ligero** y **App Shortcuts**.

---

## Requisitos Técnicos y Compilación

| Componente | Versión / Configuración |
| :--- | :--- |
| **Lenguaje** | Kotlin `2.3.20` (JVM target `17`) |
| **Android Gradle Plugin (AGP)** | `9.1.1` |
| **Gradle Wrapper** | `9.3.1` |
| **SDK Android** | `minSdk = 26` · `compileSdk / targetSdk = 36` |
| **UI** | Jetpack Compose BOM `2026.03.01` + Material 3 + Extended Icons |
| **Cámara / Códigos** | CameraX `1.4.2` + ZXing Core `3.5.3` + ProfileInstaller `1.4.1` |
| **Versión de la app** | `2.3.0` (`versionCode = 11`) |
| **Estándares oficiales** | [`CODING_STANDARDS.md`](CODING_STANDARDS.md) (`≤ 450` líneas `.kt`) · [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md) |

```bash
./gradlew assembleRelease
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

Los artefactos compilados se generan en `app/build/outputs/apk/release/app-release.apk` (optimizado con R8) y `app/build/outputs/apk/debug/app-debug.apk`.
