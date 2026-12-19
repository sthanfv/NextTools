# Aviso de Licencia, Marca y Librerías de Código Abierto — NextTools

## 1. Licencia del Proyecto Propio

**NextTools** (`com.nexttools.app`) es software libre original desarrollado en Kotlin + Jetpack Compose Material 3 y distribuido bajo la **GNU General Public License v3.0 (`GPL-3.0`)**.

El texto legal oficial completo se encuentra en [`LICENSE`](LICENSE) en la raíz del repositorio (en su redacción oficial de la Free Software Foundation para plena validez jurídica y reconocimiento automático en plataformas como GitHub y F-Droid).

En resumen práctico:
- Puedes **ver, auditar, estudiar, usar y modificar** el código libremente.
- Si distribuyes una versión modificada, debes **publicar también tu código fuente bajo GNU GPL v3.0** y conservar este archivo `NOTICE.md`.
- La compatibilidad con las librerías Apache 2.0 y MIT detalladas abajo está garantizada expresamente bajo **GPL-3.0**.

## 2. Protección del Nombre y Logotipo Oficial (Marca)

La licencia GPL-3.0 cubre el **código fuente**, pero **no otorga derechos de uso comercial ni de suplantación sobre la identidad oficial**:
- El nombre **«NextTools»** y su **logotipo/ícono oficial** identifican únicamente a las compilaciones oficiales del proyecto.
- Cualquier *fork* o versión derivada redistribuida públicamente debe utilizar un **nombre, identificador de paquete (`applicationId`) e ícono distintos** para evitar confundir a los usuarios.

## 3. Librerías de Código Abierto Integradas

NextTools incluye y agradece el trabajo de los siguientes proyectos de código abierto bajo sus respectivas licencias:

| Componente / Librería | Licencia | Uso en NextTools |
| :--- | :--- | :--- |
| **Kotlin & Kotlinx Coroutines** (JetBrains) | Apache License 2.0 | Lenguaje base y concurrencia estructurada |
| **AndroidX Core, Lifecycle, Activity, Core SplashScreen & ProfileInstaller** (Google) | Apache License 2.0 | Ciclo de vida, arranque instantáneo y perfiles AOT |
| **Jetpack Compose & Material Design 3** (Google) | Apache License 2.0 | Interfaz declarativa, animaciones y Adaptive Layouts |
| **AndroidX CameraX** (Google) | Apache License 2.0 | Visor y análisis de cámara para el escáner QR/barras |
| **Android Games Frame Pacing (Swappy)** (Google) | Apache License 2.0 | Sincronización fluida de fotogramas a 120 FPS |
| **ZXing Core** (ZXing Authors) | Apache License 2.0 | Lectura y generación 100 % offline de códigos QR y de barras |
| **Shizuku API** (RikkaApps) | Apache License 2.0 / MIT | Puente IPC opcional Nivel 2 (sin Root) bajo permiso explícito del usuario |

## 4. Referencias Arquitectónicas Iniciales

Durante la fase inicial de reconocimiento arquitectónico se estudiaron conceptos públicos de referencia de proyectos de código abierto (`ZeroDroid` bajo licencia MIT y `CoreV SysInfo & Benchmark` bajo licencia Apache 2.0), rediseñando completamente todos los repositorios para corregir limitaciones de SELinux, normalización eléctrica, matrices 3D, pruebas de red TCP/TLS reales y endurecimiento OWASP Mobile.
