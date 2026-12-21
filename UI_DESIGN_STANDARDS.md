# Estándar Oficial de Diseño Visual y Experiencia — NextTools Android

Este documento complementa [`CODING_STANDARDS.md`](CODING_STANDARDS.md) estableciendo las **reglas visuales, adaptativas, tipográficas y de movimiento obligatorias** de **NextTools**, basadas en **Google Material 3 Expressive**, **Android Adaptive Layouts (360 dp + Font Scaling hasta 2.0x + Edge-to-Edge)** y principios de escaneabilidad de **iOS (Apple HIG)**, **HyperOS** y suites técnicas de referencia (*Ubiquiti WiFiman*, *Castro*, *Fing*).

---

## 1. Compatibilidad Universal Multidispositivo (Pantallas Curvas, 360 dp, Fuente Grande y 3 Botones)

Toda vista de NextTools debe verse limpia e intacta en **cualquier teléfono Android** (pantallas curvas *waterfall* como Redmi Note 15 Pro, pantallas compactas de `360 dp`, fuentes escaladas `1.15x–2.0x` en HyperOS/MIUI/One UI y barra de navegación clásica de 3 botones o gestos):

- **Márgenes seguros y registro único de espaciado (`NextToolsSpacing` + `adaptiveListContentPadding()`):**
  - Todos los márgenes y separaciones de pantalla se gobiernan mediante `ui/theme/NextToolsSpacing.kt`: padding horizontal de **`20 dp`** (`screenHorizontal`) para proteger pantallas curvas (*waterfall*), padding superior **`10 dp`** (`screenTop`), separación vertical de **`14 dp`** (`sectionGap`) en `LazyColumn` y escáner QR, **`12 dp`** (`bentoGap`) entre mosaicos Bento, padding interno de **`18 dp × 16 dp`** (`cardHorizontal × cardVertical`) en `GlassCard`, **`14 dp`** (`consolePadding`) en consolas técnicas, **`8 dp / 6 dp`** (`chipHorizontalGap / chipVerticalGap`) en `FlowRow` de chips y **`104 dp`** (`bottomDockClearance`) sumados a `WindowInsets.navigationBars` para compatibilidad total con gestos y barra de 3 botones.
- **Filas clave-valor inmunes a colapso vertical (`MetricKeyValueRow`):**
  - Prohibido usar `Row` donde un solo `Text` tiene `weight(1f)` y el otro no tiene cota (provoca texto apilado letra por letra).
  - Si `fontScale >= 1.18f`, `maxWidth < 280.dp`, `value.length > 22` o `label.length + value.length > 34`, la fila apila automáticamente en vertical estilo iOS/HyperOS; en horizontal reparte pesos explícitos (`0.44f / 0.56f`) con respiración de `6 dp` verticales.
- **Botones y chips adaptativos (`AdaptiveActionRow` y `FlowRow`):**
  - Prohibido colocar 3+ `FilterChip` o botones de ancho variable en un `Row` rígido sin envoltura; todo grupo de chips o acciones secundarias usa `FlowRow`.
  - Las parejas de botones principales usan `AdaptiveActionRow` (altura idéntica con `IntrinsicSize.Min` en horizontal, apilado limpio en `Column` si `fontScale >= 1.22f` o `maxWidth < 290.dp`) y etiquetas de 1–2 palabras en `labelLarge` (`maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis`).
- **Barra de navegación inferior limpia y opaca (`NextToolsBottomDock`):**
  - Superficie opaca integrada con `navigationBarsPadding()` (sin huecos ni texto fantasma traslúcido mezclándose con los 3 botones del sistema) y etiquetas ultra-cortas que jamás se truncan (`Equipo`, `Útiles`, `Red`, `Historial`).

---

## 2. Regla "Dato Primero", Acordeones Colapsables y Escala Tipográfica Material 3

Las pantallas técnicas no deben agotar visualmente con bloques densos abiertos por defecto:
- **Jerarquía tipográfica estándar Material 3 (`Type.kt` con cifras tabulares `tnum`):**
  - `headlineLarge / headlineMedium / headlineSmall` (`28 / 24 / 20 sp` con interlineado `36 / 32 / 28 sp`) para marca, cifras dominantes y encabezados principales.
  - `titleLarge / titleMedium / titleSmall` (`19 / 16 / 14 sp`) para valores destacados, títulos de tarjeta y nombres de aplicación.
  - `bodyLarge / bodyMedium / bodySmall` (`16 / 14 / 12 sp` con interlineado holgado `24 / 21 / 18 sp`) para lectura descansada sin fatiga visual.
  - `labelLarge / labelMedium / labelSmall` (`14 / 12 / 11 sp`) para botones, acordeones, badges y etiquetas Bento.
- **Revelación progresiva con acordeones Material 3 (`CollapsibleGlassCard` y `ExpandableTechnicalSection`):**
  - Toda lista técnica secundaria (especificaciones extensas en *Ficha*, gráficas en vivo, ajustes de alertas, detalles DNS/Gateway/IP, inventario crudo de chips de sensores, hallazgos por app en *Escudo*, archivos sugeridos/duplicados del limpiador, guías de referencia OMS/calidad/protocolos y acciones de exportación en *Historial*) se agrupa en tarjetas o secciones colapsables con resumen en badge y chevron vectorial animado (`NextToolsIcons.ExpandMore`, rotación `0° → 180°`).
- **Estructura en 3 bloques equilibrados:**
  1. **Tarjeta Primaria (Foco y Acción):** Métricas clave + 1–2 acciones inmediatas claras.
  2. **Mosaicos Bento 2×2 (4×1 en Tablet ≥ 600 dp):** Altura idéntica (`EqualHeightBentoRow`), cifra dominante (`headlineSmall`) y nota concisa de **1 sola línea**.
  3. **Acordeones Colapsables (`CollapsibleGlassCard`):** Detalle técnico ordenado disponible bajo un toque.

---

## 3. Superficies Limpias, Cambio Atómico de Tema en 1 Frame y Formas Uniformes Material 3

- **Selector dinámico de tema Material Design 3 gobernado por `ThemeStateHolder` centralizado (`ThemePreference`: `Sistema` / `Claro` / `Oscuro`):**
  - Controlador único `@Stable ThemeStateHolder` (`ui/theme/ThemeStateHolder.kt`) con instantánea inmutable `@Immutable ThemeUiState`, mutación síncrona en un solo Snapshot de Compose (`selectThemePreference`, `cycleThemePreference`, `setDynamicColorEnabled`) y persistencia asíncrona en `Dispatchers.IO` vía `AlertPreferencesRepository.updateInMemory()` + `persistToDisk()`.
  - **Cambio 100 % atómico, instantáneo y sin *jank* (1 solo fotograma):** Los esquemas dinámicos claro/oscuro se pre-calientan y cachean en O(1) (`prewarmColorSchemes()` / `resolveColorScheme()`), eliminando consultas repetidas a recursos Android al pulsar el conmutador. Todos los proveedores (`LocalThemeStateHolder`, `LocalNextToolsDarkTheme`, `LocalNextToolsSurfaces`) usan `compositionLocalOf` (nunca `staticCompositionLocalOf`), por lo que `MainNavigation` y los subárboles no visuales se omiten por completo mientras todos los composables lectores (`NextToolsTopBar`, `NextToolsBottomDock`, `LiquidGlassBackground`, tarjetas, acordeones, ajustes y barras Edge-to-Edge) se actualizan simultáneamente en el mismo fotograma exacto.
- **Lenguaje uniforme de esquinas redondeadas (`NextToolsShapes`, `NextToolsDockShape`, `NextToolsSheetShape` en `Theme.kt`):**
  - **Fuente única de verdad auditada automáticamente (`ArchitectureStandardsTest`):** Cero instancias locales de `RoundedCornerShape(...)` fuera de `Theme.kt`. Toda la aplicación comparte la escala global `NextToolsShapes` (`extraSmall = 14 dp`, `small = 14 dp`, `medium = 18 dp`, `large = 24 dp`, `extraLarge = 28 dp`), cubriendo tarjetas, acordeones, insignias de riesgo/resumen, visores CameraX, campos `OutlinedTextField`, `FilterChip`, `AlertDialog` (`extraLarge`), `ModalBottomSheet` (`NextToolsSheetShape`), consolas técnicas (`small` + `consolePadding = 14 dp`), filas clicables y barra inferior (`NextToolsDockShape`).
- **Superficies de alto contraste sin tintes invasivos:**
  - Fondo base neutro (`#F4F6FA` claro / `#080D16` oscuro) con orbes ambientales sutiles (`alpha 0.05f–0.06f` en claro, `0.12f–0.18f` en oscuro) para que Material You aporte acento sin teñir ni ensuciar las tarjetas.
  - Tarjetas nítidas (`#FFFFFF` con borde `#E4E9F2` en claro; `#111A2B` con borde especular `#26FFFFFF` en oscuro) con un único `BorderStroke` cacheado por estado y sin envolturas `Surface` redundantes que dupliquen *overdraw*.
  - Consolas técnicas y bloques de registro JSON/log/QR usan `MaterialTheme.shapes.small` con `NextToolsSpacing.consolePadding` (`14 dp`) sobre `surfaceContainerHighest` o `surfaceVariant` para contraste limpio tanto en modo claro como oscuro.
- **Paleta oficial de respaldo:** Primario `#22D3EE` / `#0284C7`, Secundario `#34D399` / `#059669`, Terciario `#818CF8` / `#4F46E5`, Atención `#F59E0B`, Alerta `#EF4444`.

---

## 4. Física de Movimiento y Rendimiento 120 FPS (*Estándares Oficiales de Android Compose*)

- **Tarjetas y acordeones colapsables (`CollapsibleGlassCard` y `ExpandableTechnicalSection` en `CollapsibleCards.kt`):**
  - Expansión vertical interrumpible con **resortes espaciales Material 3 Expressive** (`dampingRatio = 0.88f`, `stiffness = 420f / 480f`), deslizamiento sutil y fundido diferido (`delay 45 ms / 35 ms`) para invertir con velocidad física natural si el usuario toca a mitad de recorrido, más transiciones cromáticas sin rebote (`expressiveEffectsColorSpec`), onda táctil `ripple()` y háptica diferenciada (`TOGGLE_ON` / `TOGGLE_OFF`).
  - Contracción limpia con **`EmphasizedAccelerate`** (`CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)`, `250 ms / 200 ms`) cuyo fundido de salida concluye en `110 ms` antes del colapso final para eliminar recortes bruscos.
  - **Diferimiento a fase de Dibujo (`graphicsLayer` / `drawBehind`):** La rotación del chevron (`spring(dampingRatio = 0.72f, stiffness = 420f)`), la **píldora deslizante de `GlassSegmentedControl`** (`expressiveFastSpatialSpec` en `drawBehind` con soporte RTL), el **progreso suavizado de `LabeledProgressMeter`**, el desplazamiento del indicador de `BentoGlassTile` y el escalado/elevación de íconos en `NextToolsBottomDock` / `NextToolsNavigationRail` se aplican exclusivamente en fase Draw sin recomposición ni re-layout por fotograma. El radio de las tarjetas permanece constante en `MaterialTheme.shapes.large` (`24 dp`).
  - Cumplimiento de accesibilidad: `semantics { stateDescription }` (*Expandido / Contraído*) y degradación instantánea a `EnterTransition.None` / `ExitTransition.None` / `tween(0)` cuando el sistema tiene las animaciones desactivadas (`ValueAnimator.areAnimatorsEnabled()`).
- **Tarjetas de resultados e historial del Escáner QR (`NextToolsMotion` + `QrBarcodeScannerTab` + `QrScannerResultCards` + `QrHistorySectionCard`):**
  - Siguen el modelo de física **Material 3 Expressive** separando **resortes espaciales interrumpibles** (`qrResultCardTransitionSpec` con `AnimatedContent` + `SizeTransform(clip = false)` y `qrDetailRevealEnter/Exit` con `AnimatedVisibility` para miniatura, aviso preventivo y destino real de acortadores) de **resortes de efecto sin rebote** (`qrRiskColorSpec` con `animateColorAsState` para la insignia y veredicto de riesgo `SEGURO/REVISION/ALTO` y `qrInlineSwapTransitionSpec` para revelar contraseñas Wi-Fi, carga de miniaturas en IO y confirmación de vaciado).
  - El visor `CameraLivePreviewBox` (`SurfaceView` a 120 FPS) se mantiene fuera de capas de transparencia o escala para impedir artefactos de recorte de hardware, y todas las transiciones degradan a `0 ms` / `None` cuando `LocalSystemAnimatorsEnabled.current == false`.
- **Renderizado Canvas cero asignaciones y cero recomposiciones por fotograma (Zero-GC a 60/120 Hz):**
  - `HealthScoreRing`, `AudioSpectrumCanvas`, `AcousticWaveCanvas`, `CompassDialCanvas`, `BubbleLevelCanvas`, `LiveSparklineCanvas`, `WifiChannelSpectrumChart` y el visor `QrBarcodeScannerTab` usan `Modifier.drawWithCache` con `Brush`/`Stroke`/vectores cacheados, `Path` reutilizable (`reset()`) y lectura de `State<Float>.value` diferida estrictamente dentro de `onDrawBehind` (jamás `by animateFloatAsState` en Composición), respetando `LocalSystemAnimatorsEnabled.current`.
- **Virtualización de listas, reinicio de scroll y aislamiento de estado:**
  - `MainActivity` observa exclusivamente `(themePreference, dynamicColorEnabled, amoledBlackEnabled)` con `distinctUntilChanged()`; `HorizontalPager` usa `beyondViewportPageCount = 1` con coordinador único de saltos y activación diferida tras `!isScrollInProgress`; todas las listas extensas (`NetworkFirewallTab`, `NetworkLanTab`, `HardwareSecurityTab`, `HardwareMaintenanceTab`, `BatteryPowerMonitorDetailTabs`, `RecordsScreen`, `QuickToolSearchSheet`) virtualizan sus tarjetas con `LazyListScope.items` + `key` + `contentType`; y todas las pantallas con sub-pestañas (`HardwareScreen`, `SensorsScreen`, `NetworkScreen`, `BatteryPowerMonitorScreen`) reinician su `LazyListState` al cambiar de sub-sección.
  - En pantallas compactas (`< 420 dp` o fuente `≥ 1.12x`), `HardwareHealthTab` apila automáticamente la fila de acciones principales para impedir truncamiento y `BatteryPowerMonitorDetailTabs` envuelve los chips de filtro con `FlowRow`.
- **Barras auto-ocultables al hacer scroll:** Desplazamiento orgánico (`300/320 ms`, `CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)`, y `180 ms` con animaciones reducidas) en fase `graphicsLayer` con histéresis anti-temblor (`-56f / +40f`) y sin destruir ni reconstruir el árbol de navegación al ocultarse.
- **Hápticos nativos Android y micro-animaciones táctiles Material 3 Expressive al 100 % (`TactileInteractions.kt` + `NextToolsMotion.kt`):**
  - Todo botón (`TactileButton`, `TactileFilledTonalButton`, `TactileOutlinedButton`, `TactileTextButton`, `TactileIconButton`), chip (`TactileFilterChip`), interruptor (`TactileSwitch` con indicador expresivo `Check` en el tirador activo), segmento (`GlassSegmentedControl` con píldora deslizante, selector simétrico de 3 columnas en ajustes), mosaico `BentoGlassTile`, encabezado de acordeón, pestaña del dock/riel y conmutador de tema aplica **física táctil asimétrica `tactileScaleSpec`** (compresión firme sin rebote `dampingRatio = 0.92f, stiffness = 1400f` al presionar y rebote elástico `dampingRatio = 0.60f, stiffness = 620f` al soltar) en fase `graphicsLayer`, onda táctil nativa `ripple()` y respuesta háptica nativa calibrada por API 26–36 (`CONFIRM`, `TOGGLE_ON`, `TOGGLE_OFF`, `SEGMENT_TICK`, `CLOCK_TICK`, `REJECT` con degradación segura en Android 8–13).
  - El conmutador de tema en `NextToolsTopBar` gira en múltiplos exactos de **`360°`** (`NextToolsMotion.resolveThemeToggleTargetRotation`, siempre vertical en reposo) en `graphicsLayer`, y el selector de tema en *Apariencia y alertas* usa 3 columnas simétricas independientes (`weight(1f)`, bordes individuales sin deformación, `ripple()` y color expresivo). Todas las micro-animaciones degradan instantáneamente a `0 ms` si el usuario desactiva animaciones del sistema.
  - Auditoría estática automática en `ArchitectureStandardsTest`, `SwappyTactileAndBuildStandardsTest` y `UiFluidityAndThemeToggleAuditTest`: falla la compilación de pruebas si cualquier pantalla o componente reintroduce controles crudos sin envoltura táctil, `BoxWithConstraints` en listas, `by animateFloatAsState` en gráficos/medidores, listas largas sin virtualizar o chips en `Row` rígido.
- **Android Frame Pacing (Swappy `2.1.3`) a 120 FPS en visor de cámara y escáner QR (`SwappyFramePacingController.kt`):**
  - Activa ruta directa HWComposer (`PreviewView.ImplementationMode.PERFORMANCE` / `SurfaceView`), bloquea el modo de pantalla de mayor fluidez hasta `120 Hz` en la resolución activa (restaurando el modo previo al salir), aplica `Surface.setFrameRate` (API 30+/31+), selecciona el rango AE de FPS óptimo vía `Camera2Interop` (`60..60` o `30..60`), configura el puente Prefab/CMake hacia `androidx.games:games-frame-pacing:2.1.3` (`app/src/main/cpp/swappy_frame_pacer.cpp`), reutiliza un búfer YUV sin asignaciones (Zero-GC) y adapta dinámicamente la cadencia de decodificación ZXing (`110 / 175 / 240 ms`) mediante `Choreographer` según el presupuesto VSYNC real de `8.33 ms`.
- **Trazabilidad diagnóstica Perfetto a 120 FPS (`<= 8.33 ms/frame`):**
  - `ThemeStateHolder` y `NextToolsTheme` emiten `NextToolsThemeStateMutation`, `NextToolsThemeApply` y `NextToolsThemeTransitionFrame` (cerrada en `Choreographer.postFrameCallback`), y `SwappyFramePacingController` + `QrBarcodeScannerTab` emiten `NextToolsSwappyCameraPacing` y `NextToolsQrYuvDecode`, verificados mediante Macrobenchmark (`./gradlew runThemeTransitionBenchmark` / `./scripts/verify-baseline-and-startup.sh --theme-trace`).
- **Blindaje de contraste WCAG 2.1 en Negro Puro AMOLED (`Color.kt` + `ThemeStateHolder.kt`):**
  - `resolveDarkColorSchemeForAmoled` normaliza matemáticamente cada token del `ColorScheme` oscuro (cacheado en O(1) dentro de `ThemeStateHolder`) frente a `#000000` / `#0A0A0D`: `onBackground` y `onSurface ≥ 12:1`, `onSurfaceVariant ≥ 7:1`, acentos `primary/secondary/tertiary/error ≥ 5.5:1`, `on* ≥ 4.5:1`, bordes `outline ≥ 3.2:1`, y pares `*Container / on*Container` calibrados para OLED (`luminance ∈ [0.015, 0.16]` y `on*Container ≥ 7:1`) incluso ante paletas dinámicas OEM Material You hostiles.
  - **Regla anti-regresión:** Prohibido atenuar `*Container.copy(alpha = ...)` combinándolo con `on*Container` sobre superficies oscuras/AMOLED; las tarjetas tintadas (`QuickDeviceCheckCard`, `RestrictedPermissionGuideCard`, `QrScannerResultCards`, `ResilientStateCard`) deben derivar su fondo con `lerp(cardSurfaceExpanded, accent, 0.12f..0.13f)` y usar `accent` / `onSurface` / `onSurfaceVariant`, o bien emplear `*Container` 100 % opaco junto a `on*Container` (`WhatsNewTabsContent`). Auditado automáticamente por `BlockBAndroid16StandardsAuditTest`.

---

## 5. Honestidad y Limpieza de Datos Técnicos

- Prohibido exponer cadenas crudas como `<unknown ssid>`, frases extensas dentro de valores técnicos, duplicados `Wakeup / Non-wakeup` de sensores o nombres de paquete sin traducir.
- Toda prueba física interactiva (Chequeo de Hardware) debe **auto-verificar y actualizar su estado** automáticamente cuando el sensor o actuador confirma la prueba.
