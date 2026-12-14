# NextTools v2.2.0

**NextTools** es una suite nativa de **seguridad offline, limpieza profunda, modo juegos real, mantenimiento seguro y diagnóstico avanzado** para **Android**, construida bajo el estándar oficial por capas de Android (`core/` · `domain/` · `data/` · `ui/`) con **Kotlin**, **Jetpack Compose** y **Material 3 Liquid Glass** regulado por [`CODING_STANDARDS.md`](CODING_STANDARDS.md) y [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md).

> **Estándar Inmutable de Ingeniería (`CODING_STANDARDS.md`):** Todo archivo `.kt` en `app/src/main/kotlin/` está limitado estrictamente a **≤ 450 líneas** (verificado automáticamente por `ArchitectureStandardsTest`), toda tarea pesada corre con cola serializada (`Mutex`), timeout duro, backoff exponencial y cancelación cooperativa (`TaskOrchestrator`), y la caché LRU/TTL se purga automáticamente en `onTrimMemory()`.

---

## Arquitectura de Gobernanza en 3 Niveles

1. **Nivel 1 — Estándar (Sin Root):** Antivirus/Auditor APK 100 % offline (SHA-256 en streaming + permisos tóxicos + rastreadores + consulta por hash), Limpiador SAF + Buscador de Duplicados Exactos en 3 etapas, Modo Juegos (`WifiLock` baja latencia + No Molestar + scripts ADB AOT/GameMode), Debloater con niveles UAD-NG y comandos ADB reversibles, diagnóstico profundo, sonómetro en RAM, detector de metales, widget, App Shortcuts, QS Tile y exportación PDF A4.
2. **Nivel 2 — Puente de Depuración (Shizuku):** Detección y soporte para flujos avanzados sin desbloquear bootloader.
3. **Nivel 3 — Superusuario (Root / KernelSU):** Compilación AOT real (`cmd package compile -m speed-profile -f`), `cmd game mode performance`, congelación/restauración reversible de bloatware (`pm disable-user` / `pm enable`), perfiles seguros de CPU y `fstrim` con timeout duro (`destroyForcibly()`) y escudo anti-bootloop.

---

## Módulos y Herramientas (v2.2.0)

### 1. Mi Equipo (`HardwareScreen` — 4 sub-secciones limpias y sin saturación)
- **Salud:** Tarjeta resumen con jerarquía en 3 niveles, anillo `spring`, estado oficial **Thermal Throttling** (`PowerManager`), mosaicos Bento 2×2 sin métricas repetidas, salud real de batería calibrada contra capacidad nominal (`PowerProfile` / `sysfs`, ciclos Android 14+, ritmo `%/h`, voltaje `mV`), gráficas y alertas colapsables, y **Chequeo Técnico Completo (7 pruebas)**.
- **Escudo (Antivirus y Auditor APK Offline):** Escaneo 100 % local cacheado en `TtlLruCache`; calcula SHA-256 en streaming de 64 KB (hasta `1.5 GB`), inspecciona **Split APKs (App Bundles)**, detecta combinaciones tóxicas de permisos, `targetSdk` obsoleto, `FLAG_DEBUGGABLE`, origen *sideload*, rastreadores embebidos, filtro rápido **Con avisos / Todas** y consulta opcional por hash en VirusTotal sin subir archivos.
- **Limpieza y Juegos:**
  - **Modo Juegos Real (`GameBoosterRepository`):** Activa `WifiLock` de baja latencia (liberado automáticamente en `ON_STOP`), acceso rápido a *No Molestar* y optimización AOT + GameManager por Root o script ADB copiable.
  - **Limpiador SAF + Duplicados Exactos (`DuplicateFileFinder`):** Escanea la carpeta autorizada (`OpenDocumentTree`) detectando basura segura (APKs sobrantes, temporales, carpetas vacías), **duplicados exactos por tamaño → 8 KB → SHA-256** y mapa de carpetas pesadas.
  - **Gestor y Debloater UAD-NG (`UadSafetyCatalog`):** Clasifica paquetes por nivel de seguridad (*Recomendado / Precaución / Crítico*) con notas en español, escudo anti-bootloop, congelación Root o comandos ADB reversibles.
- **Ficha y GPU:** Inspector nativo de **Pantalla** (DPI, Hz actuales/soportados, HDR10/Dolby Vision, Wide Color), **Códecs de hardware** (`AV1`, `HEVC`, `VP9`, `H.264`), **Widevine DRM (`L1/L3`)**, **Cámaras reales (`Camera2`)** y perfiles CPU.

### 2. Herramientas (`SensorsScreen` — 3 sub-secciones limpias sin relleno)
- **Utilidades:** Linterna LED (**Fija / SOS / Estrobo**) + Quick Settings Tile, expulsión acústica de agua/polvo (165 Hz) con onda animada, mosaicos Bento óptico/acústicos y **Sonómetro Ambiental (dB)** en RAM con espectro de 18 barras y escala OMS.
- **Sensores:** **Detector de Metales** calibrable a `0 µT`, **Luxómetro**, **Barómetro/Altímetro**, acelerómetro con reinicio de pico, **Brújula 3D fluida** y **Nivel de Burbuja háptico**.
- **GPS:** Coordenadas GNSS en vivo, mosaicos Bento satelitales (`Satélites`, `Precisión`, `Altitud/Rumbo`, `Clima`), inventario deduplicado de chips físicos, Copiar y Abrir en Mapas.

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
| **UI** | Jetpack Compose BOM `2026.03.01` + Material 3 |
| **Versión de la app** | `2.2.0` (`versionCode = 10`) |
| **Estándares oficiales** | [`CODING_STANDARDS.md`](CODING_STANDARDS.md) (`≤ 450` líneas `.kt`) · [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md) |

```bash
./gradlew assembleRelease
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

Los artefactos compilados se generan en `app/build/outputs/apk/release/app-release.apk` (optimizado con R8) y `app/build/outputs/apk/debug/app-debug.apk`.
