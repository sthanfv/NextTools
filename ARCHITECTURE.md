# Arquitectura del Sistema — NextTools

## 1. Visión Arquitectónica

**NextTools** implementa una arquitectura limpia reactiva (**MVVM + Repositorios de Dominio**) sobre **Kotlin 2.3**, **Corrutinas (`StateFlow` / `callbackFlow`)**, **Android Gradle Plugin 9** y **Jetpack Compose Material 3** con soporte nativo de *Dynamic Color* (Material You).

```
com.nexttools.app
├── domain/
│   ├── insights/          # HumanInsightsEngine (traducción semántica a lenguaje humano + puntaje 0-100)
│   └── model/             # Modelos inmutables (HardwareSnapshot, SensorsSnapshot, GpsWeatherSnapshot, NetworkSnapshot, DiagnosticRecord)
├── data/
│   ├── governance/        # SystemGovernanceRepository (3 niveles: Estándar + Shizuku + Root/KernelSU, Linterna LED, Audio 165 Hz)
│   ├── hardware/          # HardwareRepository (Nombre comercial ro.product.marketname, CPU sysfs, RAM, StatFs, BatteryManager)
│   ├── sensors/           # SensorsRepository (SensorManager 3D, GnssStatus, LocationManager, HTTPS Open-Meteo)
│   ├── network/           # NetworkRepository (ConnectivityManager, WifiInfo, Sockets TCP, DNS, TLS Audit)
│   └── storage/           # DiagnosticDatabase (SQLiteOpenHelper parametrizado + serializador JSON/CSV con SAF)
└── ui/
    ├── components/        # Sistema visual Liquid Glass (LiquidGlassBackground, GlassCard, BentoGlassTile, HealthScoreRing, ExpandableTechnicalSection)
    ├── screens/           # Pantallas humanizadas (Mi Equipo, Herramientas, Internet, Historial)
    └── NextToolsViewModel # Orquestación reactiva controlada por ciclo de vida y pestaña activa
```

## 2. Hallazgos de Auditoría sobre Repositorios de Referencia y Correcciones Aplicadas

Durante la fase de reconocimiento se auditaron los proyectos abiertos `ZeroDroid` (MIT) y `CoreV SysInfo & Benchmark` (Apache 2.0). En lugar de copiar código vulnerable o defectuoso, se rediseñaron los motores corrigiendo **6 problemas técnicos críticos**:

1. **Bloqueo SELinux en `/proc/stat` (CoreV):** En Android 8+ sin root, SELinux deniega la lectura de `/proc/stat`, provocando que CoreV reporte siempre `0%` de CPU. **Solución:** `HardwareRepository` calcula el escalado real por núcleo desde `/sys/devices/system/cpu/cpuX/cpufreq/scaling_cur_freq` respecto a `min/max_freq`.
2. **Inconsistencia de unidades eléctricas en batería (CoreV):** Distintos fabricantes (ej. Xiaomi vs. Samsung) entregan `BATTERY_PROPERTY_CURRENT_NOW` en microamperios (`µA`) o miliamperios (`mA`). **Solución:** `normalizeBatteryCurrentToMa` normaliza automáticamente ambos rangos.
3. **Brújula sin compensación de inclinación 3D (ZeroDroid):** ZeroDroid calculaba `atan2(my, mx)` crudo desde el magnetómetro, generando lecturas erróneas al inclinar el teléfono. **Solución:** `SensorsRepository` fusiona acelerómetro + magnetómetro con `SensorManager.getRotationMatrix` y `getOrientation`, aplicando suavizado angular circular (`359° ↔ 0°`).
4. **Falso positivo de conectividad en Modo Avión (CoreV):** `InetAddress.getByName("8.8.8.8")` solo convierte texto literal a bytes en `0 ms` sin enviar paquetes de red. **Solución:** `NetworkRepository.runLatencyProbe` abre sockets TCP reales con tiempo de espera estricto y respaldo `isReachable`.
5. **Fuga de descriptores HTTP e inyección de argumentos (CoreV — OWASP):** Se reemplazaron llamadas sin cierre y ejecuciones de procesos externos `Runtime.exec("ping", host)` por sockets Java/TLS nativos con bloques `try/finally` + lista blanca estricta `HOST_ALLOWLIST_REGEX` que bloquea banderas `-` y caracteres de shell.
6. **Optimización extrema del peso del APK:** Se prescindió de `material-icons-extended` (~15 MB), `OkHttp` y procesadores de anotaciones pesados, construyendo iconos vectoriales propios en `NextToolsIcons` y persistencia nativa `SQLiteOpenHelper`.

## 3. Seguridad y Privacidad por Diseño (OWASP Mobile)

- **Tráfico en texto plano prohibido:** `network_security_config.xml` establece `cleartextTrafficPermitted="false"`, forzando TLS/HTTPS en toda conexión externa (`api.ipify.org` y `api.open-meteo.com`).
- **Cero telemetría oculta:** Ninguna conexión externa ocurre al abrir la app; tanto la IP pública como el clima GPS solo se consultan cuando el usuario pulsa explícitamente su botón.
- **Consultas SQL parametrizadas y mitigación CSV Injection:** `DiagnosticDatabase` utiliza `ContentValues` / parámetros `?` y neutraliza prefijos ejecutables (`=`, `+`, `-`, `@`) al exportar archivos `.csv`.
- **Almacenamiento sin permisos invasivos:** La exportación utiliza *Storage Access Framework (`CreateDocument`)*, evitando pedir `MANAGE_EXTERNAL_STORAGE`.
