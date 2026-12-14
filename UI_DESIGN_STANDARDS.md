# Estándar Oficial de Diseño Visual y Experiencia — NextTools Android

Este documento complementa [`CODING_STANDARDS.md`](CODING_STANDARDS.md) estableciendo las **reglas visuales, espaciales y de movimiento obligatorias** de **NextTools**, basadas en **Google Material 3 Expressive**, **Android Adaptive Layouts** y patrones probados de herramientas técnicas de referencia (*Ubiquiti WiFiman*, *Castro* y *Fing*).

---

## 1. Regla de Densidad Equilibrada y Cero Zonas Muertas (*Zero Dead-Zone Rule*)

En una suite técnica sin publicidad, ninguna vista puede mostrar una sola tarjeta pequeña arriba dejando más del 35 % inferior de la pantalla vacío:
- **Estructura obligatoria en 3 bloques por sub-pestaña:**
  1. **Tarjeta Primaria (Foco y Acción):** Estado ejecutivo claro + acción principal inmediata.
  2. **Mosaicos Bento 2×2 (4×1 en Tablet ≥ 600 dp):** Indicadores cuantitativos de altura idéntica (`EqualHeightBentoRow`) con cifras tabulares (`tnum`).
  3. **Panel Contextual o Estado Guiado:** Resultados detallados, tarjetas enriquecidas por dispositivo/prueba o guía previa al escaneo para que el viewport luzca completo, intencional y equilibrado.
- **Cero relleno inútil:** Quedan prohibidas herramientas de relleno sin utilidad práctica (ej. reglas en pantalla) o frases repetidas en listas.

---

## 2. Sistema Espacial y Objetivos Táctiles (Escala Material 3 de `8 dp`)

- **Márgenes y ritmo vertical:** Padding horizontal de pantalla `16 dp`, separación uniforme entre bloques `12 dp`, margen inferior `104 dp` para convivir limpiamente con el dock flotante.
- **Jerarquía de radios (*Liquid Glass*):**
  - Dock flotante inferior: `28 dp`
  - Tarjetas principales (`GlassCard` / `BentoGlassTile`): `24 dp`
  - Selector segmentado (`GlassSegmentedControl`): `18 dp` (`14 dp` en píldora activa)
  - Píldoras de estado y filas interactivas internas: `10–14 dp`
- **Accesibilidad táctil:** Controles principales con área mínima interactiva cómoda y máximo 3 botones por fila horizontal.

---

## 3. Identidad Cromática Material You y Tokens *Liquid Glass*

Desde **v2.3.0**, **NextTools** habilita **Material 3 Dynamic Color** (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) en **Android 12+** cuando el interruptor local `Colores dinámicos` está activo, adaptando acentos y superficies al fondo de pantalla del usuario. Como respaldo en Android < 12 o al desactivar el modo dinámico, preserva la paleta oficial **Liquid Glass**:
- **Primario (Cian Eléctrico):** `#22D3EE` (Modo Oscuro) / `#0284C7` (Modo Claro)
- **Secundario (Menta Esmeralda — Éxito/Seguro):** `#34D399` / `#059669`
- **Terciario (Índigo Técnico — SDKs/Diagnóstico):** `#818CF8` / `#4F46E5`
- **Semánticos:** Atención `#F59E0B` · Riesgo/Alerta `#EF4444`
- **Superficies Oscuras:** Fondo base `#080D16` · Cristal `#0F1726` con borde especular translúcido `1 dp`.

---

## 4. Física de Movimiento y Transiciones (*M3 Emphasized Decelerate*)

- **Barras auto-ocultables al hacer scroll:** El menú flotante inferior debe desplazarse con suavidad orgánica (`460 ms`, curva cúbica desacelerada `CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)`) y umbral anti-temblor (`28 px`) para evitar rebotes bruscos.
- **Medidores en tiempo real:** Anillo de salud, brújula 3D y nivel de burbuja emplean interpolación `spring` continua a 60/120 Hz respetando `ValueAnimator.areAnimatorsEnabled()`.

---

## 5. Honestidad y Limpieza de Datos Técnicos

- Prohibido exponer cadenas crudas del framework como `<unknown ssid>`, duplicados internos `Wakeup / Non-wakeup` de un mismo chip sensor o nombres de paquete instalador sin traducir.
- Toda prueba física interactiva (Chequeo de Hardware) debe **auto-verificar y actualizar su estado** en la lista de resultados cuando el sensor o actuador confirma la prueba.
