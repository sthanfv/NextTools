package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.RecordsHistoryFilter
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.theme.NextToolsSheetShape
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Entrada indexada de una utilidad o herramienta de NextTools para el buscador rápido superior.
 */
@Immutable
data class QuickToolCatalogItem(
  val id: String,
  val title: String,
  val subtitle: String,
  val keywords: String,
  val targetTab: NextToolsTab,
  val targetSubTab: Int = 0,
  val opensHardwareCheck: Boolean = false,
  val opensPowerMonitor: Boolean = false,
)

/**
 * Índice maestro de todas las utilidades y herramientas de NextTools
 * para navegación instantánea desde la barra superior y el catálogo «Funciones».
 */
object QuickToolSearchCatalog {
  val items: List<QuickToolCatalogItem> =
    listOf(
      QuickToolCatalogItem(
        id = "health",
        title = "Salud de Equipo, Batería y Asistente Proactivo",
        subtitle = "Mi Equipo → Salud • Watts, °C, Plan de Cura, AMOLED Negro Puro y avisos automáticos",
        keywords = "salud bateria temperatura ram watts amoled negro puro plan cura material you dinamico alertas proactivo asistente wifi nueva avisos",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "power_monitor",
        title = "Monitor de Batería, Historial 7/30 d y Procesador",
        subtitle = "Utilidad dedicada • Reposo profundo, tendencia 7/30 días, apps y núcleos",
        keywords = "bateria consumo energia historial 7 dias 30 dias tendencia wakelock cpu nucleos reposo ahorro",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 0, opensPowerMonitor = true,
      ),
      QuickToolCatalogItem(
        id = "hw_check",
        title = "Chequeo Técnico (10 pruebas)",
        subtitle = "Mi Equipo → Salud • Píxeles, rejilla táctil, flash, sensores, audio y botones",
        keywords = "chequeo hardware rejilla tactil zonas muertas flash vibracion pantalla altavoces microfono proximidad botones",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 0, opensHardwareCheck = true,
      ),
      QuickToolCatalogItem(
        id = "apk_auditor",
        title = "Escudo e Instalador Verificado (.apk / .apks / .xapk)",
        subtitle = "Mi Equipo → Escudo • Verifica firma X.509, ABI, permisos nuevos e instala paquetes Split",
        keywords = "escudo auditor instalador instalar privacidad apk apks apkm xapk split firma x509 abrir archivo permisos sha256 rastreadores sideload",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 1,
      ),
      QuickToolCatalogItem(
        id = "game_mode",
        title = "Modo Juegos (Wi-Fi Rápido y Fluidez)",
        subtitle = "Mi Equipo → Limpieza • Menos retraso en partidas y No Molestar",
        keywords = "juegos gamer wifi gaming baja latencia no molestar aot adb",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 2,
      ),
      QuickToolCatalogItem(
        id = "saf_cleaner",
        title = "Limpiador de Carpetas y Archivos Duplicados",
        subtitle = "Mi Equipo → Limpieza • Instaladores sobrantes, temporales y copias repetidas",
        keywords = "limpiador limpieza duplicados saf carpetas espacio basura",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 2,
      ),
      QuickToolCatalogItem(
        id = "app_manager",
        title = "Gestor de Apps y Limpieza Segura",
        subtitle = "Mi Equipo → Limpieza • Espacio real, apps que no usas y pausa reversible",
        keywords = "apps aplicaciones desinstalar bloatware uad adb",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 2,
      ),
      QuickToolCatalogItem(
        id = "specs_drm",
        title = "Ficha del Teléfono, GPU, Almacenamiento y Cámaras",
        subtitle = "Mi Equipo → Ficha • GPU/Vulkan, velocidad de disco, audio/USB, NFC y cámaras",
        keywords = "ficha pantalla hz hdr codecs widevine drm camaras gpu vulkan almacenamiento velocidad usb audio bluetooth nfc esim strongbox",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 3,
      ),
      QuickToolCatalogItem(
        id = "deep_processes_root",
        title = "Procesos Reales (RAM/CPU) y Sensores Internos",
        subtitle = "Mi Equipo → Salud • Auditoría Shizuku y desgaste UFS/BMS/GPU con Root",
        keywords = "procesos ram pss cpu pantalla sot shizuku root ufs desgaste flash bms termico selinux",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "flashlight",
        title = "Linterna LED (Fija, SOS y Estrobo)",
        subtitle = "Herramientas → Utilidades • Señal luminosa trasera",
        keywords = "linterna flash sos estrobo luz",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "speaker_eject",
        title = "Limpiador Acústico de Altavoz (165 Hz)",
        subtitle = "Herramientas → Utilidades • Expulsión de polvo y humedad por onda",
        keywords = "altavoz bocina agua polvo limpiar 165 hz sonido",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "sound_meter",
        title = "Medidor de Ruido Ambiental (dB)",
        subtitle = "Herramientas → Utilidades • Nivel de sonido en vivo sin grabar audio",
        keywords = "sonometro decibelios microfono ruido db audio",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "photo_exif",
        title = "Privacidad de Fotos (Borrar GPS y EXIF)",
        subtitle = "Herramientas → Utilidades • Abre o comparte imágenes y limpia ubicación sin perder calidad",
        keywords = "exif fotos imagen jpg png abrir archivo gps privacidad metadatos camara limpiar borrar compartir",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "pdf_toolbox",
        title = "Caja PDF Local (Visor y Limpiar Metadatos)",
        subtitle = "Herramientas → Utilidades • Abre PDFs sin publicidad y borra autor y fechas ocultas",
        keywords = "pdf visor lector abrir archivo metadatos limpiar borrar autor privacidad documento compartir",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "password_vault",
        title = "Claves y Mensajes Privados (Sin Internet)",
        subtitle = "Herramientas → Utilidades • Crea contraseñas y abre textos cifrados NX2/NT1 o archivos .txt",
        keywords = "contrasena password clave frase pin mensaje privado nx2 nt1 txt abrir archivo secreto proteger candado",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "qr_scanner",
        title = "Escáner y Generador QR / Barras (Offline)",
        subtitle = "Herramientas → QR/Barras • Escanea, revisa enlaces compartidos y crea códigos QR HD",
        keywords = "qr codigo barras camara escaner crear generar generador phishing virustotal wifi url enlace texto txt",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 1,
      ),
      QuickToolCatalogItem(
        id = "sensors_lab",
        title = "Brújula 3D, Nivel y Detector de Metales",
        subtitle = "Herramientas → Sensores • Imán calibrable, medidor de luz y presión",
        keywords = "sensores brujula nivel burbuja metales iman luxometro luz barometro altitud",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 2,
      ),
      QuickToolCatalogItem(
        id = "gps_weather",
        title = "GPS Satelital y Clima Local",
        subtitle = "Herramientas → GPS • Ubicación exacta, satélites y clima cercano",
        keywords = "gps gnss satelites mapa coordenadas clima altitud",
        targetTab = NextToolsTab.SENSORES, targetSubTab = 3,
      ),
      QuickToolCatalogItem(
        id = "wifi_state",
        title = "Estado de Wi-Fi, Señal Móvil y Consumo de Datos",
        subtitle = "Internet → Estado • Mejor canal Wi-Fi, 4G/5G y gasto de megas por app",
        keywords = "wifi bssid ssid rssi ip publica dns router consumo datos megas gb apps",
        targetTab = NextToolsTab.RED, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "net_probes",
        title = "Pruebas de Velocidad, Estabilidad y Sitio Seguro",
        subtitle = "Internet → Pruebas • Descarga real en MB/s, ping, DNS y guía local Android 17",
        keywords = "velocidad mbps mb/s ping latencia jitter dns https tls certificado red local android 17 ip privada",
        targetTab = NextToolsTab.RED, targetSubTab = 1,
      ),
      QuickToolCatalogItem(
        id = "lan_scanner",
        title = "Radar de Red Local (LAN)",
        subtitle = "Internet → Red Local • Equipos en tu Wi-Fi y permiso de Red local (Android 17)",
        keywords = "lan red local dispositivos cercanos android 17 mac oui router puertos netbios upnp mdns",
        targetTab = NextToolsTab.RED, targetSubTab = 2,
      ),
      QuickToolCatalogItem(
        id = "ble_radar",
        title = "Radar Bluetooth Cercano (BLE)",
        subtitle = "Internet → Red Local • Accesorios, relojes y posibles rastreadores cerca",
        keywords = "bluetooth ble radar cercano airtag smarttag tile rastreador baliza audifonos reloj",
        targetTab = NextToolsTab.RED, targetSubTab = 2,
      ),
      QuickToolCatalogItem(
        id = "local_firewall",
        title = "Cortafuegos Local (Bloquear Internet por App)",
        subtitle = "Internet → Bloqueo • Bloquea salida a red por app con VPN local sin Root",
        keywords = "cortafuegos firewall bloqueo bloquear apps internet vpn local privacidad datos",
        targetTab = NextToolsTab.RED, targetSubTab = 3,
      ),
      QuickToolCatalogItem(
        id = "history_export",
        title = "Historial SQLite, Comparador y Exportar PDF/CSV",
        subtitle = "Historial • Guardados, Antes vs. Después y reporte técnico A4",
        keywords = "historial sqlite pdf csv json exportar reporte comparar",
        targetTab = NextToolsTab.ARCHIVOS, targetSubTab = 0,
      ),
      QuickToolCatalogItem(
        id = "about_legal",
        title = "Acerca de, Versión y Legal",
        subtitle = "Mi Equipo → Ficha • Android 8–17, permisos transparentes, novedades y licencias",
        keywords = "version compilacion acerca legal privacidad permisos novedades android 17 terminos condiciones licencias soporte",
        targetTab = NextToolsTab.HARDWARE, targetSubTab = 3,
      ),
    )

  private val WHITESPACE_REGEX = Regex("\\s+")
  private class IndexedTool(val item: QuickToolCatalogItem, val title: String, val sub: String, val all: String)
  private val indexedItems: List<IndexedTool> by lazy {
    items.map { item ->
      val t = RecordsHistoryFilter.normalizeSearchText(item.title)
      val s = RecordsHistoryFilter.normalizeSearchText(item.subtitle)
      val k = RecordsHistoryFilter.normalizeSearchText(item.keywords)
      IndexedTool(item, t, s, "$t $s $k")
    }
  }

  /** Filtra sin tildes usando índice precalculado y ordena por relevancia (título > subtítulo > clave). */
  fun filter(query: String): List<QuickToolCatalogItem> {
    val clean = RecordsHistoryFilter.normalizeSearchText(query.trim())
    if (clean.isEmpty()) return items
    val tokens = clean.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    return indexedItems
      .mapNotNull { entry ->
        if (!tokens.all { entry.all.contains(it) }) return@mapNotNull null
        var score = if (entry.title.startsWith(clean)) 100 else 0
        tokens.forEach { t ->
          score += if (entry.title.startsWith(t)) 45 else if (entry.title.contains(t)) 30 else if (entry.sub.contains(t)) 15 else 5
        }
        entry.item to score
      }
      .sortedByDescending { it.second }
      .map { it.first }
  }

  fun iconFor(item: QuickToolCatalogItem): ImageVector =
    when (item.id) {
      "health", "hw_check", "power_monitor" -> NextToolsIcons.Battery
      "apk_auditor", "about_legal", "password_vault", "local_firewall" -> NextToolsIcons.Shield
      "game_mode" -> NextToolsIcons.GameMode
      "saf_cleaner", "app_manager" -> NextToolsIcons.Cleaner
      "specs_drm", "deep_processes_root" -> NextToolsIcons.HardwareChip
      "flashlight" -> NextToolsIcons.FlashlightOn
      "speaker_eject", "sound_meter" -> NextToolsIcons.SoundWave
      "photo_exif" -> NextToolsIcons.PhotoGallery
      "qr_scanner" -> NextToolsIcons.QrScanner
      "sensors_lab" -> NextToolsIcons.CompassSensors
      "gps_weather" -> NextToolsIcons.GpsSatellite
      "wifi_state" -> NextToolsIcons.NetworkRadar
      "net_probes" -> NextToolsIcons.SpeedTest
      "lan_scanner", "ble_radar" -> NextToolsIcons.RouterDevice
      else -> NextToolsIcons.PdfExport
    }
}

/**
 * Paleta modal Liquid Glass para buscar cualquier utilidad de NextTools desde la barra superior.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickToolSearchSheet(
  onDismiss: () -> Unit,
  onSelectTool: (QuickToolCatalogItem) -> Unit,
) {
  val context = LocalContext.current
  val catalogById = remember { QuickToolSearchCatalog.items.associateBy { it.id } }
  var query by rememberSaveable { mutableStateOf("") }
  var favoriteIds by remember { mutableStateOf<List<String>>(emptyList()) }
  var recentIds by remember { mutableStateOf<List<String>>(emptyList()) }
  LaunchedEffect(Unit) {
    val (loadedFavorites, loadedRecents) =
      withContext(Dispatchers.IO) { QuickToolUsageStore.load(context, catalogById.keys) }
    favoriteIds = loadedFavorites
    recentIds = loadedRecents
  }

  val filtered = remember(query) { QuickToolSearchCatalog.filter(query) }
  val favoriteSet = remember(favoriteIds) { favoriteIds.toSet() }
  val favoriteTools = remember(favoriteIds, catalogById) { QuickToolUsagePolicy.resolveItemsByIds(favoriteIds, catalogById) }
  val recentTools = remember(recentIds, catalogById) { QuickToolUsagePolicy.resolveItemsByIds(recentIds, catalogById) }
  val sheetState =
    rememberBottomSheetState(
      initialValue = SheetValue.Hidden,
      confirmValueChange = { it != SheetValue.PartiallyExpanded },
    )

  val openAndRememberTool: (QuickToolCatalogItem) -> Unit = { tool ->
    val nextRecents = QuickToolUsagePolicy.recordRecent(recentIds, tool.id)
    recentIds = nextRecents
    QuickToolUsageStore.saveRecents(context, nextRecents)
    onSelectTool(tool)
    onDismiss()
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = NextToolsSheetShape,
  ) {
    val itemShape = MaterialTheme.shapes.small
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = NextToolsSpacing.screenHorizontal).padding(bottom = 24.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Buscar herramienta o utilidad",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "${filtered.size}/${QuickToolSearchCatalog.items.size}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Ej: QR, batería, Wi-Fi, duplicados, LAN, PDF...") },
        leadingIcon = { Icon(NextToolsIcons.Search, contentDescription = null) },
        trailingIcon = {
          if (query.isNotEmpty()) {
            TactileIconButton(onClick = { query = "" }) { Icon(NextToolsIcons.Close, contentDescription = "Limpiar búsqueda") }
          }
        },
        singleLine = true,
        shape = itemShape,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(10.dp))
      if (query.isBlank()) {
        QuickToolShortcutsSection(
          favoriteTools = favoriteTools,
          recentTools = recentTools,
          onOpenTool = openAndRememberTool,
        )
      }
      if (filtered.isEmpty()) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Sin coincidencias para «${query.trim()}»",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Prueba con: batería, QR, Wi-Fi, PDF, fotos o limpieza.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TactileTextButton(onClick = { query = "" }) { Text("Ver todas") }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp),
          contentPadding = PaddingValues(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          items(items = filtered, key = { it.id }, contentType = { "search_tool_row" }) { tool ->
            QuickToolSearchRow(
              tool = tool,
              isFavorite = tool.id in favoriteSet,
              itemShape = itemShape,
              onOpenTool = { openAndRememberTool(tool) },
              onToggleFavorite = {
                val updated = QuickToolUsagePolicy.toggleFavorite(favoriteIds, tool.id)
                favoriteIds = updated
                QuickToolUsageStore.saveFavorites(context, updated)
              },
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
      val version = remember { resolveRuntimeAppVersion() }
      Text(
        text = "${version.appName} ${version.formatCompact()} • ${version.editionLabel}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.CenterHorizontally),
      )
    }
  }
}
