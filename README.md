# NextTools — Suite de Salud, Herramientas, Internet e Historial (Liquid Glass)

Aplicación nativa Android de alto rendimiento desarrollada en **Kotlin + Jetpack Compose + Material 3 + Estética *Liquid Glass* (estilo HyperOS 4 / iOS moderno)**, compatible desde **Android 8.0 (API 26)** hasta **Android 17 (API 37)**.

## Filosofía de Experiencia de Usuario y Gobernanza (v1.3.0)

**NextTools** combina **mínimo texto, lectura visual inmediata y acciones verificadas en hardware real**:
- **Gestor Directo de Aplicaciones (`Detener` / `Borrar`):** Detecta aplicaciones instaladas ordenadas por tamaño en MB para desinstalarlas directamente o forzar su detención / limpiar su caché.
- **Motor Adaptativo de Gobernanza en 3 Niveles (`SystemGovernanceRepository`):**
  - *Nivel 1 (Universal sin Root):* Limpieza de temporales, gestión de apps instaladas, **Linterna Física LED** y **Expulsor Acústico de Agua/Polvo del Altavoz** sobre canal Multimedia (`STREAM_MUSIC`, onda compuesta audible `165 Hz + 330 Hz + 495 Hz` funcional incluso con timbre en vibración).
  - *Nivel 2 (Shizuku):* Detección automática del puente ADB local sin Root.
  - *Nivel 3 (Root / KernelSU):* Desbloqueo automático de `am force-stop` directo, `am kill-all`, `drop_caches` + `sm fstrim` UFS y selector validado de perfil del procesador (`Ahorro`, `Normal`, `Turbo`).
- **Identidad Visual y Adaptabilidad Tablet + Celular:** Ligadura oficial bicolor **`NT` Liquid Glass**, tipografía Sans-Serif tabular (`tnum`), mosaicos *Bento* de altura idéntica con **Acelerómetro** y **Sensor de Luz** visibles en portada, diseño de 4 columnas en Tablets (`>= 600dp`) y transiciones deslizables `HorizontalPager` a 120 Hz.

## Módulos Principales

1. **Mi Equipo (Salud y Rendimiento)**
   - Puntaje dinámico de bienestar (`0–100`), temperatura, estado humano de batería, memoria ágil y espacio libre real.
   - Sección técnica desplegable con los núcleos de CPU en tiempo real, SoC, ABI, Swap/ZRAM y telemetría eléctrica.

2. **Herramientas (Bolsillo y Exterior)**
   - **Brújula de orientación 3D** compensada por inclinación.
   - **Nivelar Mesa o Cuadro** (nivel de burbuja interactivo de doble eje).
   - **Detector de Metales / Imanes y Luz Ambiental** traducido a lenguaje cotidiano.
   - **Mi Ubicación GPS y Clima Actual** vía HTTPS (**Open-Meteo**, sin rastreo ni claves API), con apagado automático de sensores al cambiar de pestaña.

3. **Internet (Calidad de Conexión y Privacidad)**
   - Prueba inteligente de un solo toque (**"Probar Calidad de mi Internet"**) que evalúa si la red sirve para juegos online, videollamadas y video 4K.
   - Mosaicos Wi-Fi (velocidad `Mbps` y banda `2.4 / 5 GHz`), consulta de IP pública bajo demanda y laboratorio desplegable (Ping TCP, DNS y Seguridad HTTPS).

4. **Historial (Privado y Exportable)**
   - Guardado local en base de datos `SQLite` sin jerga técnica (*"Guardar Estado de mi Teléfono Ahora"*).
   - Descarga directa a las carpetas del celular para **Excel (`.csv`)** o **Respaldo Completo (`.json`)**.

## Compilación

```powershell
.\gradlew.bat compileDebugKotlin testDebugUnitTest lintDebug assembleDebug
```

El instalador `.apk` se genera en: `app/build/outputs/apk/debug/app-debug.apk`.
