# NextTools v2.0.0

**NextTools** es una suite nativa de **seguridad offline, limpieza profunda, modo juegos real, mantenimiento seguro y diagnóstico avanzado** para **Android**, construida bajo el estándar oficial por capas de Android (`core/` · `domain/` · `data/` · `ui/`) con **Kotlin**, **Jetpack Compose** y **Material 3 Liquid Glass**.

> **Estándar Inmutable de Ingeniería (`CODING_STANDARDS.md`):** Todo archivo `.kt` en `app/src/main/kotlin/` está limitado estrictamente a **≤ 450 líneas** (verificado automáticamente por `ArchitectureStandardsTest`), toda tarea pesada corre con cola serializada (`Mutex`), timeout duro, backoff exponencial y cancelación cooperativa (`TaskOrchestrator`), y la caché LRU/TTL se purga automáticamente en `onTrimMemory()`.

---

## Arquitectura de Gobernanza en 3 Niveles

1. **Nivel 1 — Estándar (Sin Root):** Antivirus/Auditor APK 100 % offline (SHA-256 en streaming + permisos tóxicos + rastreadores + consulta por hash), Limpiador SAF + Buscador de Duplicados Exactos en 3 etapas, Modo Juegos (`WifiLock` baja latencia + No Molestar + scripts ADB AOT/GameMode), Debloater con niveles UAD-NG y comandos ADB reversibles, diagnóstico profundo, sonómetro en RAM, detector de metales, widget, App Shortcuts, QS Tile y exportación PDF A4.
2. **Nivel 2 — Puente de Depuración (Shizuku):** Detección y soporte para flujos avanzados sin desbloquear bootloader.
3. **Nivel 3 — Superusuario (Root / KernelSU):** Compilación AOT real (`cmd package compile -m speed-profile -f`), `cmd game mode performance`, congelación/restauración reversible de bloatware (`pm disable-user` / `pm enable`), perfiles seguros de CPU y `fstrim` con timeout duro (`destroyForcibly()`) y escudo anti-bootloop.

---

## Módulos y Herramientas (v2.0.0)

### 1. Mi Equipo (`HardwareScreen` — 4 sub-secciones limpias)
- **Salud:** Anillo de salud con física `spring`, estado oficial **Thermal Throttling** (`PowerManager`), mosaicos Bento, salud profunda de batería (`mAh`, ciclos Android 14+, ritmo `%/h`, ETA), sparklines en vivo, alertas locales y **Chequeo Técnico Completo (7 pruebas)**.
- **Escudo (Antivirus y Auditor APK Offline):** Escaneo 100 % local cacheado por `packageName:lastUpdateTime` en `TtlLruCache`; calcula SHA-256 por bloques sin llenar RAM, detecta combinaciones tóxicas de permisos (Accesibilidad + SMS/Overlay/Instalación), origen *sideload*, firma de depuración, rastreadores embebidos, coincidencias locales conocidas y consulta opcional por hash en VirusTotal sin subir archivos.
- **Limpieza y Juegos:**
  - **Modo Juegos Real (`GameBoosterRepository`):** Activa `WifiLock` de baja latencia (liberado automáticamente en `ON_STOP`), acceso rápido a *No Molestar* y optimización AOT + GameManager por Root o script ADB copiable.
  - **Limpiador SAF + Duplicados Exactos (`DuplicateFileFinder`):** Escanea la carpeta autorizada (`OpenDocumentTree`) detectando basura segura (APKs sobrantes, temporales, carpetas vacías), **duplicados exactos por tamaño → 8 KB → SHA-256** y mapa de carpetas pesadas.
  - **Gestor y Debloater UAD-NG (`UadSafetyCatalog`):** Clasifica paquetes por nivel de seguridad (*Recomendado / Precaución / Crítico*) con notas en español, escudo anti-bootloop, congelación Root o comandos ADB reversibles.
- **Ficha y GPU:** Inspector nativo de **Pantalla** (DPI, Hz actuales/soportados, HDR10/Dolby Vision, Wide Color), **Códecs de hardware** (`AV1`, `HEVC`, `VP9`, `H.264`), **Widevine DRM (`L1/L3`)**, **Cámaras reales (`Camera2`)** y perfiles CPU.

### 2. Herramientas (`SensorsScreen` — 3 sub-secciones limpias)
- **Utilidades:** Linterna LED (**Fija / SOS / Estrobo**) + Quick Settings Tile, limpieza acústica de altavoz (165 Hz) con onda animada, **Sonómetro Ambiental (dB)** en RAM con espectro de 18 barras y **Regla Física DPI**.
- **Sensores:** **Detector de Metales** calibrable a `0 µT`, **Luxómetro**, **Barómetro/Altímetro**, acelerómetro con reinicio de pico, **Brújula 3D fluida** y **Nivel de Burbuja háptico**.
- **GPS:** Coordenadas GNSS en vivo, satélites, velocidad, clima hiperlocal opcional (bloqueado en Modo Offline), Copiar y Abrir en Mapas.

### 3. Internet (`NetworkScreen` — 3 sub-secciones limpias)
- **Estado:** Conectividad reactiva (`NetworkCallback` + `Channel.CONFLATED`), **Modo 100 % Offline**, Wi-Fi 6E/7 con Sparkline RSSI, red móvil 4G/5G/dBm e IP pública manual.
- **Pruebas:** Calidad rápida, velocidad HTTPS (2 MB en RAM), Ping, DNS y auditoría **HTTPS TLS X.509** bajo `TaskOrchestrator` con reintento exponencial y timeout duro.
- **Red Local:** Escáner LAN RFC 1918 cancelable con resolución de nombre y puertos comunes (`22`, `80`, `443`, `8080`).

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
| **Versión de la app** | `2.0.0` (`versionCode = 8`) |
| **Estándar inmutable** | [`CODING_STANDARDS.md`](CODING_STANDARDS.md) (`≤ 450` líneas por archivo `.kt`) |

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

El artefacto compilado se genera en: `app/build/outputs/apk/debug/app-debug.apk`
