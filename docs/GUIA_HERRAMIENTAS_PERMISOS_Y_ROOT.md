# Guía Sencilla de Herramientas, Permisos y Acceso Root — NextTools v3.1.3

Esta guía resume en **español cotidiano y sin tecnicismos** todo lo que hace **NextTools (`v3.1.3`, compilación `43`)**, qué permisos utiliza realmente y cómo funciona el acceso Root activado por defecto sin poner en riesgo la estabilidad de tu teléfono.

---

## 1. Estado actual de todas las herramientas activas

Todas las herramientas funcionan **100 % dentro de tu teléfono**, sin cuentas, sin anuncios y sin enviar tus datos a servidores externos.

### Mi Equipo (salud, seguridad, limpieza y ficha)
- **Salud del equipo y perfiles rápidos:** Muestra batería, temperatura, memoria y consumo actual, ofrece un plan paso a paso para mejorar el rendimiento y permite alternar entre perfiles (*Ahorro*, *Equilibrado* y *Juego*).
- **Monitor de batería y procesador:** Registra tu historial de batería y temperatura de 7 y 30 días sin Internet, mide cuánto descansa el teléfono en reposo, muestra qué apps despiertan el equipo y cómo trabajan los núcleos del procesador.
- **Alerta inteligente de carga:** Te avisa cuando la batería llega al 80 %, 85 % o 90 % para ayudarte a cuidarla (funciona incluso sin Root).
- **Chequeo técnico (10 pruebas):** Permite probar pantalla (colores y zonas muertas táctiles), altavoces estéreo, auricular de llamadas, micrófono, vibración, flash, proximidad y botones físicos.
- **Escudo e instalador de apps (`.apk`, `.apks`, `.xapk`):** Revisa cualquier instalador antes de abrirlo (firma, permisos nuevos y rastreadores conocidos) y te permite instalar paquetes divididos de forma verificada.
- **Radar de apps en segundo plano:** Muestra qué apps arrancan solas al encender el teléfono o tienen permisos persistentes, con botón directo para limitarlas o revisar sus ajustes.
- **Modo Juegos:** Reduce distracciones con *No Molestar*, estabiliza el Wi-Fi y optimiza juegos cuando hay permisos avanzados.
- **Limpiador de carpetas y duplicados:** Busca archivos repetidos exactos, archivos pesados por categoría (videos, instaladores, documentos, audio) y carpetas vacías que elijas borrar, comprobando siempre que realmente se eliminaron.
- **Gestor de apps:** Muestra el espacio real y caché de cada app y permite pausar, limitar o desinstalar apps no esenciales con protección contra apps críticas del sistema.
- **Ficha del teléfono:** Resume pantalla, cámaras, procesador gráfico, velocidad de almacenamiento, audio, USB, Bluetooth, NFC y versión de Android.

### Herramientas (utilidades diarias, QR, sensores y GPS)
- **Linterna LED (Fija, SOS y Estrobo):** Enciende la luz trasera con protección por sobrecalentamiento y apagado automático al salir.
- **Limpiador acústico de altavoz:** Reproduce un sonido grave para ayudar a expulsar polvo o gotas de agua de la bocina.
- **Medidor de ruido ambiental:** Muestra el nivel de ruido en tiempo real sin grabar ni guardar ningún audio.
- **Privacidad y compresión de fotos:** Borra datos ocultos de tus fotos (ubicación GPS, cámara y fecha) y permite reducir su peso convirtiéndolas a WebP o JPEG sin tocar la foto original de tu galería.
- **Caja PDF local:** Visor nativo sin anuncios (con zoom suave, modos *Normal / Nocturno / Sepia* y salto directo a cualquier página), limpieza de datos ocultos del autor, creación de PDF a partir de hasta 12 fotos y unión de hasta 5 PDFs.
- **Claves y mensajes privados:** Crea contraseñas, frases o PINs seguros y protege textos con contraseña en tu teléfono. Oculta la pantalla ante capturas mientras ves un secreto y borra el portapapeles automáticamente a los 45 segundos.
- **Escáner y generador de códigos QR / barras:** Escanea códigos con la cámara o desde una foto, avisa de enlaces sospechosos, permite revisar enlaces bajo pedido y genera códigos QR nítidos (web, Wi-Fi, texto o contacto) con historial guardado localmente.
- **Laboratorio de sensores:** Brújula 3D, nivel de burbuja, detector de metales calibrable, medidor de luz y barómetro/altímetro, indicando claramente si tu teléfono no trae algún sensor de fábrica.
- **GPS y clima local:** Muestra coordenadas, satélites visibles, mapa (con respaldo incluso sin Google Maps), inventario de sensores del equipo y clima aproximado opcional.

### Internet (estado, pruebas, red local y bloqueo)
- **Estado de Wi-Fi, señal móvil y consumo:** Muestra la calidad real de tu Wi-Fi, sugiere el mejor canal, traduce la calidad de señal 4G/5G a lenguaje claro y muestra cuántos megas consume cada app.
- **Pruebas de conexión:** Mide estabilidad (8 mediciones seguidas), compara la rapidez de servidores DNS (tu red, Cloudflare, Google y Quad9), mide velocidad real de descarga y verifica si una web tiene certificado seguro.
- **Radar de Red Local y Bluetooth cercano:** Descubre qué equipos están conectados a tu mismo Wi-Fi y detecta dispositivos Bluetooth cercanos (audífonos, relojes o posibles rastreadores).
- **Cortafuegos local (bloquear Internet por app):** Corta el acceso a Internet de las apps que elijas sin necesidad de Root y sin enviar tráfico a ningún servidor externo.

### Historial y accesos rápidos
- **Historial privado:** Guarda tus diagnósticos agrupados por día, permite buscar, comparar un «Antes y Después» y exportar reportes ocultando por defecto datos sensibles (ubicación, nombre de Wi-Fi e IPs).
- **Accesos rápidos del teléfono:** Widget ligero para la pantalla de inicio y 4 botones rápidos para la barra de ajustes de Android (*Linterna SOS*, *Escáner QR*, *Bloqueo de Internet* y *Monitor de Batería*).

---

## 2. Permisos activos en NextTools (explicados sin rodeos)

NextTools **no pide permisos masivos a toda tu galería ni lee tus archivos personales sin tu elección** (para fotos usa el selector oficial de Android y para carpetas solo accede a la carpeta exacta que tú selecciones).

### Permisos que se piden solo cuando entras a la herramienta (tú decides si aceptarlos)
| Permiso | Para qué lo usa NextTools | ¿Qué pasa si dices que no? |
| :--- | :--- | :--- |
| **Cámara** | Escanear códigos QR/barras y probar la cámara en el chequeo técnico. | Puedes seguir leyendo códigos QR desde fotos o usando el resto de la app. |
| **Ubicación** | Ver coordenadas/satélites GPS, consultar el clima local y leer el nombre y canales del Wi-Fi (Android lo exige para Wi-Fi). | El GPS y el detalle de canales Wi-Fi quedan desactivados; todo lo demás funciona normal. |
| **Micrófono** | Medir el ruido ambiental en vivo y probar el micrófono en el chequeo técnico. **Nunca graba ni guarda audio.** | Solo quedan desactivados el medidor de ruido y esa prueba puntual. |
| **Bluetooth / Dispositivos cercanos** | Buscar dispositivos Bluetooth cercanos en el Radar cercano. **No se usa para rastrear tu ubicación.** | El radar Bluetooth no escanea; el resto de herramientas de red siguen activas. |
| **Red local (Android 17+)** | Detectar equipos conectados a tu Wi-Fi y medir la respuesta hacia tu router. | Solo se pausa el radar de red local; las pruebas externas funcionan igual. |
| **Notificaciones** | Mostrar avisos de batería/carga, progreso de escaneos y alertas que tú actives. | No verás avisos en la barra, pero las herramientas funcionan dentro de la app. |
| **Acceso de uso (Ajustes de Android)** | Medir el espacio real/caché por app y el consumo de Wi-Fi y datos de cada app. | Se oculta ese desglose por aplicación hasta que decidas concederlo. |
| **VPN local (solo si activas el Bloqueo de Internet)** | Crear un filtro dentro del propio teléfono para cortar el Internet de las apps elegidas. | Ninguna app se bloquea y no queda ningún servicio activo. |
| **Instalar apps desconocidas (edición completa)** | Permitir que el Escudo APK instale los archivos `.apk` / `.apks` / `.xapk` que tú revises y confirmes. | Puedes seguir analizando archivos APK sin instalarlos desde NextTools. |

### Permisos básicos automáticos de Android (no piden ventana emergente)
- **Internet y estado de red/Wi-Fi:** Para pruebas de velocidad, DNS, clima opcional y revisar enlaces solo cuando tú lo tocas (y todo se detiene si activas el *Modo 100 % Offline*).
- **Vibración y mantener pantalla/tarea activa:** Para respuestas táctiles, pruebas de vibración y evitar que un escaneo se corte a medias.
- **Desinstalar apps (con confirmación):** Abre siempre el diálogo oficial de Android para que tú confirmes antes de quitar una app.
- **Inicio tras reinicio / actualización:** Únicamente para volver a activar el *Bloqueo de Internet* si tú lo dejaste encendido antes de reiniciar.

---

## 3. Cómo funciona el acceso Root por defecto sin comprometer la estabilidad

En **`v3.1.3`**, la compilación normal de NextTools trae el **acceso Root directo activado por defecto** (pensado para uso directo y descargas desde GitHub), mientras que compilar con la opción estricta de tienda excluye por completo el módulo Root.

Para garantizar que tener Root disponible **jamás dañe tu teléfono ni cause reinicios en bucle**, se verificaron **7 barreras de seguridad activas** en el código:

1. **Detección silenciosa y sin ventanas sorpresa:** Al abrir la app o entrar al *Centro de permisos*, NextTools solo comprueba de forma pasiva si tienes **Magisk**, **KernelSU**, **KernelSU Next** o **APatch** instalados. **Nunca pide Root solo por abrir la app.** La ventana de superusuario aparece únicamente cuando tú tocas **«Probar y solicitar Root»**.
2. **Arranca siempre en «Modo seguro»:** Incluso después de conceder permiso en Magisk o KernelSU, NextTools entra en modo seguro:
   - **Permite:** leer sensores internos, desgaste de batería/almacenamiento, procesos reales de memoria/procesador y detener o limitar apps de usuario en segundo plano.
   - **Bloquea por defecto:** cualquier escritura o cambio directo sobre el sistema del teléfono.
3. **Candado manual obligatorio para ajustes profundos:** Cambiar el límite físico de carga de batería (solo entre `60 %` y `100 %`), ajustar el perfil del procesador o borrar archivos sobrantes del sistema **permanece bloqueado** hasta que tú actives manualmente el interruptor de desbloqueo en el *Centro de permisos*.
4. **Escudo anti-fallos del sistema (protección contra reinicios en bucle):** NextTools mantiene una lista cerrada de componentes vitales de Android y del fabricante (interfaz del sistema, llamadas, ajustes, teclado, lanzador, servicios de Google, instalador, Bluetooth, NFC, Shizuku y la propia NextTools). Aunque tengas Root activo, **la app rechaza detener, pausar o tocar cualquiera de esos componentes críticos**.
5. **Solo acciones preaprobadas (cero comandos libres):** NextTools no permite ejecutar órdenes arbitrarias con Root. Cada lectura o acción está limitada a una lista estricta de tareas conocidas (y solo perfiles de procesador seguros y rutas de carga verificadas). Si el fabricante no soporta una ruta o cambia permisos, la acción se detiene y te avisa sin forzar nada.
6. **Protección contra borrados equivocados y atajos falsos:** El limpiador de residuos Root solo revisa 3 zonas concretas (trazas de fallos, temporales ADB y carpetas huérfanas de apps ya desinstaladas). Antes de borrar una carpeta huérfana comprueba dos veces que la app realmente ya no está instalada en ningún usuario del teléfono, rechaza enlaces simbólicos (atajos que podrían apuntar a otra carpeta del sistema) y valida la ruta real antes de eliminar.
7. **Límite de tiempo automático contra bloqueos:** Todas las comprobaciones y comandos Root tienen un temporizador estricto (entre `2` y `10` segundos). Si tu gestor Root se queda esperando o el sistema no responde, la tarea se corta limpiamente para que tu teléfono nunca se quede colgado ni congelado.
