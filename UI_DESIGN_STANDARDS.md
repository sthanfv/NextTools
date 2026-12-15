# Estándar Oficial de Diseño Visual y Experiencia — NextTools Android

Este documento complementa [`CODING_STANDARDS.md`](CODING_STANDARDS.md) estableciendo las **reglas visuales, adaptativas, tipográficas y de movimiento obligatorias** de **NextTools**, basadas en **Google Material 3 Expressive**, **Android Adaptive Layouts (360 dp + Font Scaling hasta 2.0x + Edge-to-Edge)** y principios de escaneabilidad de **iOS (Apple HIG)**, **HyperOS** y suites técnicas de referencia (*Ubiquiti WiFiman*, *Castro*, *Fing*).

---

## 1. Compatibilidad Universal Multidispositivo (Pantallas Curvas, 360 dp, Fuente Grande y 3 Botones)

Toda vista de NextTools debe verse limpia e intacta en **cualquier teléfono Android** (pantallas curvas *waterfall* como Redmi Note 15 Pro, pantallas compactas de `360 dp`, fuentes escaladas `1.15x–2.0x` en HyperOS/MIUI/One UI y barra de navegación clásica de 3 botones o gestos):

- **Márgenes seguros y espacios en blanco anti-fatiga (`adaptiveListContentPadding()`):**
  - Padding horizontal de **`20 dp`** para proteger pantallas curvas (*waterfall*) y dar aire respiratorio a cada tarjeta.
  - Separación vertical uniforme de **`14 dp`** entre bloques en `LazyColumn`, **`12 dp`** entre mosaicos Bento y padding interno de **`18 dp × 16 dp`** en `GlassCard`.
  - Padding inferior dinámico con `WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 104.dp`, compatible con gestos y barra de 3 botones.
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

## 3. Superficies Limpias, Conmutador Dinámico de Tema Material 3 y Tokens *Liquid Glass*

- **Selector dinámico de tema Material Design 3 (`ThemePreference`: `Sistema` / `Claro` / `Oscuro`):**
  - Persistencia instantánea en `AlertPreferencesRepository` con acceso directo desde la barra superior (`NextToolsTopBar` mediante `IconButton` animado `BrightnessAuto / LightMode / DarkMode`) y control segmentado oficial Material 3 (`SingleChoiceSegmentedButtonRow` + `SegmentedButton`) en *Equipo → Salud → Apariencia y alertas*.
  - Propagación global mediante `CompositionLocalProvider(LocalNextToolsDarkTheme)` (`isNextToolsDarkTheme()`): ningún componente visual consulta directamente `isSystemInDarkTheme()`, garantizando coherencia absoluta con la preferencia elegida.
  - Transiciones suaves de color (`animateColorScheme`, `260 ms`) en toda la paleta `MaterialTheme.colorScheme`, superficies *Liquid Glass*, segmentadores y barra inferior, junto con sincronización dinámica de barras del sistema Edge-to-Edge (`enableEdgeToEdge` con `SystemBarStyle.dark / light`).
- **Superficies de alto contraste sin tintes invasivos:**
  - Fondo base neutro (`#F4F6FA` claro / `#080D16` oscuro) con orbes ambientales sutiles (`alpha 0.05f–0.06f` en claro, `0.12f–0.18f` en oscuro) para que Material You aporte acento sin teñir ni ensuciar las tarjetas.
  - Tarjetas nítidas (`#FFFFFF` con borde `#E4E9F2` en claro; `#111A2B` con borde especular `#26FFFFFF` en oscuro) y radios consistentes (`24 dp` tarjetas/acordeones/barra inferior, `18 dp` segmentador).
  - Consolas técnicas y bloques de registro JSON/log usan `MaterialTheme.colorScheme.surfaceContainerHighest` para contraste limpio tanto en modo claro como oscuro.
- **Paleta oficial de respaldo:** Primario `#22D3EE` / `#0284C7`, Secundario `#34D399` / `#059669`, Terciario `#818CF8` / `#4F46E5`, Atención `#F59E0B`, Alerta `#EF4444`.

---

## 4. Física de Movimiento y Transiciones (*Material Design 3 Expressive — `NextToolsMotion.kt`*)

- **Tarjetas y acordeones colapsables (`CollapsibleGlassCard` y `ExpandableTechnicalSection`):**
  - Expansión vertical con curva oficial **`EmphasizedDecelerate`** (`CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)`, `400 ms` en tarjetas y `350 ms` en acordeones internos), deslizamiento vertical sutil y fundido diferido (`delay 55 ms / 40 ms`) para evitar sensación de compresión del texto.
  - Contracción limpia con **`EmphasizedAccelerate`** (`CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)`, `250 ms / 200 ms`) cuyo fundido de salida concluye en `110 ms` antes del colapso final para eliminar recortes bruscos.
  - Coreografía coordinada vía `updateTransition`: rotación del chevron con física `spring(dampingRatio = 0.72f, stiffness = 420f)` dentro de insignia circular tonal, énfasis de borde en color primario, respiración de radio (`24 dp → 26 dp`), elevación suave (`1 dp → 4 dp` en modo claro) y fundido cruzado en la etiqueta de acordeones internos.
  - Cumplimiento de accesibilidad: `semantics { stateDescription }` (*Expandido / Contraído*) y degradación instantánea a `EnterTransition.None` / `ExitTransition.None` cuando el sistema tiene las animaciones desactivadas (`ValueAnimator.areAnimatorsEnabled()`).
- **Barras auto-ocultables al hacer scroll:** Desplazamiento orgánico (`420 ms`, `CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)`) con umbral anti-temblor (`28–32 px`).
- **Medidores en tiempo real:** Anillo de salud, brújula 3D y nivel de burbuja emplean interpolación `spring` continua a 60/120 Hz respetando `ValueAnimator.areAnimatorsEnabled()`.

---

## 5. Honestidad y Limpieza de Datos Técnicos

- Prohibido exponer cadenas crudas como `<unknown ssid>`, frases extensas dentro de valores técnicos, duplicados `Wakeup / Non-wakeup` de sensores o nombres de paquete sin traducir.
- Toda prueba física interactiva (Chequeo de Hardware) debe **auto-verificar y actualizar su estado** automáticamente cuando el sensor o actuador confirma la prueba.
