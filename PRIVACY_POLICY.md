# Política de Privacidad — NextTools

**Última actualización:** Diciembre de 2026  
**Versión legal:** `2026.2`  
**Aplicación:** NextTools (`com.nexttools.app`)

---

## 1. Principio Fundamental: Privacidad 100 % Local

**NextTools** está diseñada bajo el principio de **Privacidad por Diseño**. La aplicación:

- **NO recopila, NO vende y NO transmite** datos personales, identificadores de publicidad ni telemetría a servidores propios o de terceros.
- **NO integra SDKs de anuncios ni rastreadores de analítica.**
- **NO requiere crear cuenta ni iniciar sesión.**
- Almacena tu historial de diagnósticos (cargado bajo demanda de 25 en 25), registros de batería y preferencias **exclusivamente en almacenamiento privado local** dentro de tu dispositivo (`MODE_PRIVATE` / SQLite local).
- Las herramientas **Privacidad de Fotos (EXIF)**, **Caja PDF Local** y **Claves y Mensajes Privados** procesan tus archivos, contraseñas y mensajes **100 % en el teléfono** sin subir copias ni guardar claves en disco; los campos de la bóveda se limpian al pasar la app a segundo plano (`ON_STOP`) y el portapapeles sensible se borra automáticamente a los 45 segundos.

---

## 2. Permisos Opcionales y Uso Exacto en el Dispositivo

Todos los permisos son **opcionales** y solo se solicitan cuando decides usar la herramienta específica que los necesita:

| Permiso / API | Uso exclusivamente local | ¿Sale de tu dispositivo? |
| :--- | :--- | :--- |
| **Cámara (`CAMERA`)** | Escanear códigos QR y de barras en vivo sin conexión (ZXing local). | **No.** Las imágenes nunca se suben. |
| **Selector de Fotos nativo (`PickVisualMedia`, sin permiso de galería)** | Elegir una foto puntual para decodificar QR o limpiar metadatos EXIF sin solicitar permiso de galería ni almacenamiento masivo. | **No.** Solo accede a la foto elegida y se procesa 100 % en el equipo. |
| **Micrófono (`RECORD_AUDIO`)** | Medir ruido ambiental en decibelios (dB) en memoria RAM en tiempo real. | **No.** Nunca se graba ni guarda audio. |
| **Ubicación (`ACCESS_FINE_LOCATION` / `COARSE`)** | Mostrar coordenadas GPS/GNSS, calidad de señal celular y canales Wi-Fi saturados. | **No por defecto.** Solo si pulsas manualmente *Consultar clima* (con Modo Offline apagado) se envían coordenadas redondeadas (~1.1 km) a Open-Meteo. |
| **Bluetooth Cercano (`BLUETOOTH_SCAN` `neverForLocation`)** | Detectar dispositivos BLE cercanos y estimar proximidad sin usar tu ubicación. | **No.** Análisis 100 % local. |
| **Red Local (`ACCESS_LOCAL_NETWORK`, Android 17+)** | Autorizar el escáner de subred LAN, el ping al router y pruebas manuales a IPs locales (`192.168.x.x` / `.local`) dentro del grupo *Dispositivos cercanos* (compartido con BLE). | **No.** El tráfico permanece 100 % dentro de tu Wi-Fi. |
| **Acceso de Uso (`PACKAGE_USAGE_STATS`)** | Calcular espacio/caché por aplicación (`StorageStatsManager`), consumo de datos (`NetworkStatsManager`) y actividad reciente de batería. | **No.** Solo lectura local. |
| **Consultas acotadas de aplicaciones (`<queries>`, sin `QUERY_ALL_PACKAGES`)** | Auditar permisos/firmas APK sin conexión, gestionar almacenamiento y elegir qué apps bloquear en el cortafuegos local respetando la visibilidad acotada de Android. | **No.** Todo el análisis APK corre 100 % offline. |
| **Instalador directo opcional (`REQUEST_INSTALL_PACKAGES`)** | Iniciar la instalación guiada de un APK/APKS/XAPK inspeccionado por ti (excluido automáticamente en compilaciones estrictas de Play Store `-PplayStoreStrict=true`). | **No.** Requiere tu confirmación en el diálogo del sistema. |
| **Servicio VPN Local (`BIND_VPN_SERVICE`)** | Crear un túnel sumidero **100 % local** en tu teléfono para impedir que las apps que elijas usen Internet. | **No.** No usa servidores externos ni registra tu tráfico. |
| **Carpetas elegidas (SAF)** | Buscar instaladores sobrantes o archivos duplicados solo dentro de las carpetas que selecciones manualmente. | **No.** Tú autorizas cada carpeta y cada borrado. |
| **Notificaciones (`POST_NOTIFICATIONS`)** | Mostrar alertas preventivas de batería/temperatura y progreso en vivo (Live Updates en Android 16–17) de tareas activas. | **No.** Generadas localmente. |

---

## 3. Consultas Externas Opcionales (Solo Bajo Clic Explícito)

Si el **Modo 100 % Offline** está desactivado y tú presionas manualmente un botón de consulta externa:

1. **Clima hiperlocal (Open-Meteo):** Envía únicamente coordenadas redondeadas a 2 decimales (~1.1 km de margen de privacidad) para obtener temperatura y viento.
2. **Reputación de enlaces o APKs (VirusTotal):** Envía únicamente la huella digital criptográfica (**SHA-256**) al navegador o consulta pública, **jamás** sube el archivo APK ni tus fotos.
3. **Destapador de enlaces acortados ("Ver destino real"):** Realiza una petición `HEAD` sin descargar páginas HTML para mostrarte la dirección final antes de abrirla.
4. **Pruebas de Internet (Ping / DNS / Velocidad / IP Pública):** Solo se ejecutan cuando las inicias manualmente desde la pestaña *Internet*.

Si activas el chip **Offline** en la barra superior, NextTools bloquea **toda** salida a Internet.

---

## 4. Protección al Exportar y Borrado Total de Datos

- Al exportar reportes (PDF, JSON, CSV) o compartirlos, NextTools activa por defecto la **redacción de datos sensibles**, ocultando coordenadas GPS, nombres Wi-Fi (SSID), direcciones IP, puerta de enlace, DNS y direcciones MAC/BSSID.
- El portapapeles de contraseñas Wi-Fi escaneadas se marca como sensible (`EXTRA_IS_SENSITIVE`) y se limpia automáticamente tras 45 segundos.
- **Cómo borrar todos tus datos:** Puedes vaciar el historial desde la pestaña *Historial → Vaciar*, eliminar el historial QR desde la pestaña *QR*, o desinstalar/borrar los datos de la aplicación desde los Ajustes de Android. No queda ninguna copia fuera de tu equipo.

---

## 5. Contacto y Cambios en esta Política

Cualquier cambio futuro en esta Política de Privacidad se reflejará actualizando la fecha y el número de versión legal tanto en este documento como dentro de **NextTools → Mi Equipo → Ficha → Acerca de NextTools y Legal**.
