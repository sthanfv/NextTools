# NextTools — Suite de Salud, Herramientas, Internet e Historial (Liquid Glass)

Aplicación nativa Android de alto rendimiento desarrollada en **Kotlin + Jetpack Compose + Material 3 + Estética *Liquid Glass* (estilo HyperOS 4 / iOS moderno)**, compatible desde **Android 8.0 (API 26)** hasta **Android 17 (API 37)**.

## Filosofía de Experiencia de Usuario (v1.1.0)

**NextTools** combina **claridad humana en 2 segundos** con **revelación progresiva para expertos**:
- **Vista principal amigable:** Anillo de Salud General (`0–100`), mosaicos translúcidos *Bento Grid* y traducciones cotidianas (`HumanInsightsEngine`) para batería, temperatura, calidad de Internet (juegos/4K/llamadas) y herramientas del hogar.
- **Modo Experto desplegable:** Un toque en *"Ver detalles técnicos"* despliega frecuencias MHz por núcleo de CPU, gobernador del kernel, voltajes `mV`, corriente `mA`, coordenadas GPS, RSSI `dBm` y laboratorio activo Ping/DNS/HTTPS.
- **Icono Oficial Adaptativo Liquid Glass:** Icono vectorial multicapa con prisma esmerilado, brillo especular y versión monocromática compatible con iconos temáticos del sistema.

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
