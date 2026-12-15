# Estándar Inmutable de Ingeniería Android — NextTools

Este documento define las **reglas arquitectónicas obligatorias e inmutables** para todo el código fuente de **NextTools** (`com.nexttools.app`). Cualquier cambio futuro debe respetar estas restricciones y pasar la prueba automatizada `ArchitectureStandardsTest`.

---

## 1. Límite Estricto de Tamaño por Archivo (Regla Dura)

- **Límite máximo absoluto:** **450 líneas por archivo `.kt`** dentro de `app/src/main/kotlin/`.
- **Objetivo recomendado:** entre **120 y 320 líneas** por archivo, con una sola responsabilidad clara (SRP).
- **Verificación automática:** `ArchitectureStandardsTest.todosLosArchivosKotlin_respetanLimiteMaximoDeLineas()` escanea todo `app/src/main/kotlin` en cada ejecución de pruebas y falla el build si cualquier archivo supera las 450 líneas.

---

## 2. Arquitectura en Capas (Google Guide to App Architecture)

1. **`core/` (Infraestructura transversal):**
   - `core/execution/TaskOrchestrator.kt`: motor único de colas serializadas por carril (`TaskLane`), timeouts duros (`withTimeout`), reintentos con *backoff* exponencial y cancelación cooperativa real (`runSuspendCatching`).
   - `core/cache/TtlLruCache.kt`: caché LRU acotada en RAM con expiración TTL y purga automática ante `onTrimMemory()`.
   - `core/di/AppContainer.kt`: contenedor único de inyección de dependencias creado en `NextToolsApplication`.
2. **`domain/` (Contratos y lógica pura):**
   - Modelos de estado anotados con `@Immutable` (sin dependencias de `Context` ni APIs Android).
   - Catálogos y reglas de evaluación puras (`HumanInsightsEngine`, `UadSafetyCatalog`).
3. **`data/` (Repositorios y acceso nativo):**
   - Cada repositorio gestiona un único dominio técnico (`hardware`, `security`, `storage`, `governance`, `sensors`, `network`).
   - Todo recurso nativo (`MediaDrm`, `AudioRecord`, `AudioTrack`, `Cursor`, `ZipFile`, `Process`, `WifiLock`) debe liberarse de forma determinística (`use` / `finally` / `destroyForcibly()`).
4. **`ui/` (Presentación UDF — Flujo Unidireccional):**
   - **Prohibido el "God ViewModel":** cada pestaña o dominio tiene su propio `ViewModel` enfocado (`HardwareViewModel`, `ToolsViewModel`, `NetworkViewModel`, `RecordsViewModel`), inyectado desde `AppContainer`.
   - Pantallas compuestas en sub-módulos cohesivos por sub-sección para mantener archivos cortos y recomposiciones mínimas.

---

## 3. Reglas Inmutables de Concurrencia, Caché y Cero Procesos Colgados

1. **Nunca silenciar `CancellationException`:** dentro de funciones `suspend` queda prohibido tragar `CancellationException`; usar siempre `runSuspendCatching`.
2. **Nada corre sin techo de tiempo:** toda operación de red, escaneo SAF, hashing SHA-256, auditoría de APKs o comando de sistema debe ejecutarse bajo `TaskOrchestrator` con `timeoutMs` explícito y carril (`TaskLane`) dedicado.
3. **Colas por recurso:** dos tareas pesadas del mismo carril (`STORAGE`, `SECURITY`, `NETWORK`, `GOVERNANCE`) nunca compiten en paralelo; se serializan mediante `Mutex` o cancelan la anterior de forma explícita.
4. **Cancelación real para el usuario y en `ON_STOP`:** toda tarea larga ofrece cancelación inmediata y `onAppBackgrounded()` libera micrófono, audio, escaneos, `WifiLock` y destellos.
5. **Caché responsable:** las cachés en memoria usan `TtlLruCache` con tamaño máximo fijo y se purgan en `NextToolsApplication.onTrimMemory()`.
6. **Hilo principal limpio:** `StrictMode` permanece habilitado en compilaciones `debug` para detectar cualquier lectura de disco o red en `MainThread`.

---

## 4. Seguridad, Privacidad e Idioma

- **100 % Español** en documentación, KDoc, comentarios de código, mensajes de interfaz y logs.
- **Privacidad por Diseño:** cero puertos a la escucha, cero tráfico automático, Modo 100 % Offline real y consulta externa opcional únicamente por hash SHA-256 sin subir archivos.
- **Escudo Anti-Bootloop obligatorio:** toda acción de detención, congelación, compilación AOT o comando ADB valida regex estricta de paquete Android y lista de paquetes críticos del sistema.

---

## 5. Regla Inmutable de Compilación, Manejo de Paquetes y Optimizaciones

Toda acción adicional necesaria para compilar, empaquetar, firmar o aplicar optimizaciones de rendimiento/tamaño (JDK 21, SDK 36, **NDK + CMake `>= 3.22.1`** para `libnexttools_swappy.so` vía Prefab, banderas de Gradle, reglas personalizadas de `proguard-rules.pro`, regeneración de `baseline-prof.txt` / `startup-prof.txt` o verificación criptográfica) **DEBE quedar documentada obligatoriamente en [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md)** dentro del mismo cambio.

- Queda prohibido introducir optimizaciones ocultas que dependan de paquetes del SDK, propiedades de Gradle o pasos manuales no registrados en [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md).
- Antes de subir cambios a GitHub o compilar un APK final en cualquier computador, debe ejecutarse `./gradlew verifyPerformanceAndQuality --no-daemon` y seguir la lista de verificación oficial de Release (`assembleRelease` + `:app:verifyBaselineProfilePackaging` + `apksigner`).

