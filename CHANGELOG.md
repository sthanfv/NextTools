# Registro de Cambios y Política de Versionado — NextTools

Este proyecto sigue estrictamente **Versionado Semántico (`SemVer 2.0.0`)** y el estándar oficial de versionado de Android (`versionCode` entero estrictamente creciente + `versionName` en formato `MAYOR.MENOR.PARCHE` en `app/build.gradle.kts`).

### Reglas de Versionado de NextTools
- **`MAYOR` (`X.0.0`):** Rediseño estructural mayor o cambios incompatibles de base de datos/arquitectura.
- **`MENOR` (`2.X.0`):** Nuevas herramientas, módulos o estándares de plataforma retrocompatibles.
- **`PARCHE` (`2.5.X`):** Correcciones de fallos, mejoras de resiliencia o ajustes visuales sin nuevas funciones mayores.
- **`versionCode`:** Entero único que **siempre sube en +1** con cada APK/AAB publicado en Google Play, F-Droid o GitHub Releases.
- **Fuente única de verdad:** `app/build.gradle.kts` (`defaultConfig.versionName` y `defaultConfig.versionCode`), expuesta en tiempo de compilación vía `BuildConfig` dentro de **Mi Equipo → Ficha → Acerca de NextTools y Legal** y en el pie del **Buscador Rápido**.

---

## [2.7.0] — Compilación `22` (Actual)

### Añadido
- **Eficiencia Energética Estricta (`SubTabResourcePolicy`), Resiliencia ("Modo Guerra" / `DeviceResilienceContract`) y Cumplimiento Legal (`AppLegalAndVersionCatalog` + `AboutAndLegalSection` + `VpnProminentDisclosureDialog`)** verificados en ambos sabores (Estándar + Power Root).

---

## [2.5.0–2.6.0] — Compilaciones `20–21`

### Añadido
- **Versionado visible y cumplimiento legal integral (Estándar Android / Google Play / F-Droid):**
  - Tarjeta **"Acerca de NextTools y Legal"** con versión visible (`v2.5.0 · Compilación 20`), edición (`Estándar` / `Power Root`), ID de paquete y botón para copiar datos de soporte.
  - Visor integrado 100 % offline de **Política de Privacidad**, **Términos y Condiciones**, **Transparencia de Permisos** y **Licencias de Código Abierto**.
  - **Divulgación Prominente obligatoria de `VpnService`** antes de solicitar el permiso VPN del sistema en el Cortafuegos Local.
  - Documentación legal raíz: `PRIVACY_POLICY.md`, `TERMS_OF_SERVICE.md`, `CHANGELOG.md` y `NOTICE.md` ampliado.
- **Resiliencia en Dispositivos Difíciles ("Design for Failure / Modo Guerra") y UX Educativa:**
  - Watchdogs automáticos para sensores mudos (`4 s`), GPS sin señal (`12 s` aviso / `30 s` pausa), QR oscuro o ilegible (`8 s` consejos / `45 s` pausa + respaldo a cámara frontal), micrófono en silencio plano (`5 s`) y disyuntor de linterna (`3` fallos / `10 min`).
  - Cadena de respaldo de 4 pasos para Mapas en equipos sin Google Maps (`geo:` → OpenStreetMap → compartir → portapapeles).
  - Acordeón educativo *"¿Para qué sirve cada sensor?"* en español cotidiano y **Chequeo Técnico** con pantalla dedicada de **Audio y Auricular de Llamada**, confirmación humana y estado **`No incluido`**.
- **Eficiencia energética estricta por sub-pestaña (`SubTabResourcePolicy`) y adaptación Material 3 para tablets/pantallas grandes (`AdaptiveTwoColumnCardPair`).**
- **Bloques A, B y C:** Generador QR offline, Privacidad de Fotos EXIF sin pérdida, Android 16 (NavigationRail, Atrás Predictivo, ADPF/ARR, `ProgressStyle`), Historial de Batería 7/30 días, Radar Bluetooth BLE cercano y Chequeo Técnico de 10 pruebas con rejilla táctil 4×6.

---

## [2.4.0] — Compilación `19`
- Telemetría profunda en 3 niveles (GPU OpenGL/Vulkan, velocidad de almacenamiento, consumo real de datos por app, auditoría profunda Shizuku Nivel 2 y lector Root aislado Nivel 3).
- Historial persistente del escáner QR con miniaturas locales, reputación segura en VirusTotal por SHA-256, destapador anti-SSRF y transiciones Material 3 Expressive.

## [2.3.x] — Compilaciones `16–18`
- Monitor dedicado de Batería, Consumo, Bloqueos de Reposo y Procesador.
- Gobernador adaptativo de memoria/temperatura (`ResourceBudgetGovernor`) y traducción total a lenguaje cotidiano (`HumanFriendlyLabels`).
- Frame pacing nativo a 120 FPS (Swappy) y Baseline Profiles + Macrobenchmark.
