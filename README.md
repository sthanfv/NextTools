# NextTools — Suite Nativa de Telemetría, Sensores, Red y Almacenamiento

Aplicación nativa Android de alto rendimiento desarrollada en **Kotlin + Jetpack Compose + Material 3 (*Material You*)**, compatible desde **Android 8.0 (API 26)** hasta **Android 16 (API 36)** (+97% del parque mundial de teléfonos Android).

## Características Principales (Versión 1.0.0)

1. **Hardware y Energía en Tiempo Real**
   - Identificación completa de fabricante, modelo, SoC, arquitecturas ABI y parche de seguridad.
   - Monitor de frecuencias reales por núcleo de CPU (`MHz`), gobernador del kernel y carga por escalado compatible con políticas SELinux modernas.
   - Estado en vivo de memoria RAM, Swap/ZRAM y particiones reales de almacenamiento interno (`StatFs`).
   - Telemetría eléctrica directa de batería: porcentaje, fuente de energía, temperatura (`°C`), voltaje (`mV`), corriente normalizada (`mA`) y salud química.

2. **Sensores Físicos, Brújula 3D, GPS GNSS y Clima Hiperlocal**
   - **Brújula magnética 3D compensada por inclinación** mediante fusión vectorial (`SensorManager.getRotationMatrix` + filtro circular de paso bajo).
   - **Nivel de burbuja / inclinómetro** de doble eje (*Pitch* y *Roll*), medidor de campo magnético (`µT`) y detector de vibraciones (`m/s²`).
   - Barómetro con cálculo de altitud barométrica internacional, sensor de luz (`lux`), proximidad (`cm`) e inventario de chips físicos en placa.
   - **Radar GPS GNSS** (coordenadas, altitud, velocidad `km/h`, satélites usados/visibles) + consulta meteorológica hiperlocal cifrada por HTTPS (**Open-Meteo**, sin rastreo ni claves API).
   - **Ahorro energético estricto:** los sensores y el receptor GPS se desconectan automáticamente al cambiar de pestaña o apagar la pantalla.

3. **Red, Conectividad y Diagnóstico Activo**
   - Detección de transporte activo (`Wi-Fi`, `Datos Móviles`, `Ethernet`), direcciones locales IPv4/IPv6, puerta de enlace y servidores DNS.
   - Métricas de radio Wi-Fi (estándar Wi-Fi 4/5/6, RSSI `dBm`, velocidad `Mbps`, frecuencia `MHz` y canal).
   - Consulta bajo demanda de **IP pública real** por HTTPS.
   - Herramientas activas endurecidas bajo estándares **OWASP**: **Ping TCP real** (sockets en puerto 443 + respaldo ICMP), **Resolución DNS** y **Auditoría TLS/HTTPS**.

4. **Persistencia SQLite y Exportación Real de Archivos**
   - Base de datos transaccional nativa **`SQLite`** (`nexttools_diagnostics.db`) para guardar auditorías integrales y puntos de campo (*waypoints*).
   - Exportación directa al almacenamiento del teléfono en formatos **`.json`** y **`.csv`** (con protección contra inyección de fórmulas CSV) mediante *Storage Access Framework (SAF)*.

## Requisitos y Compilación

- **JDK:** Java 17 o superior (probado con OpenJDK 21).
- **Android SDK:** Plataforma `android-36` y Build-Tools `36.0.0`.

### Comandos Principales

```powershell
# Compilar APK de depuración instalable
.\gradlew.bat assembleDebug

# Ejecutar pruebas unitarias y análisis estático Lint
.\gradlew.bat testDebugUnitTest lintDebug
```

El archivo `.apk` generado se ubica en:
`app/build/outputs/apk/debug/app-debug.apk`
