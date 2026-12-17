#!/usr/bin/env bash
# ==============================================================================
# Script automatizado de verificación de Baseline Profile, Detekt, R8 y Startup
# Uso:
#   ./scripts/verify-baseline-and-startup.sh --ci           # Auditoría completa sin emulador (CI / local)
#   ./scripts/verify-baseline-and-startup.sh --device       # Ejecuta toda la suite Macrobenchmark vía ADB
#   ./scripts/verify-baseline-and-startup.sh --theme-trace  # Ejecuta solo la traza diagnóstica de cambio de tema 120 FPS
# ==============================================================================
set -euo pipefail

MODO="${1:---ci}"
RAIZ_PROYECTO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$RAIZ_PROYECTO"

chmod +x ./gradlew

resumir_metricas_benchmark() {
  echo ">>> Resumen de métricas JSON generadas por Macrobenchmark (presupuesto 120 FPS <= 8.33 ms):"
  python3 - <<'PYEOF'
import json, pathlib

archivos = sorted(pathlib.Path("baselineprofile/build/outputs/connected_android_test_additional_output").rglob("*benchmarkData.json"))
if not archivos:
    print("No se encontraron archivos benchmarkData.json en connected_android_test_additional_output.")
else:
    claves_principales = (
        "timeToInitialDisplayMs",
        "timeToFullDisplayMs",
        "frameDurationCpuMs",
        "frameOverrunMs",
        "NextToolsThemeStateMutationMs",
        "NextToolsThemeApplyMs",
        "NextToolsThemeTransitionFrameMs",
    )
    for ruta in archivos:
        datos = json.loads(ruta.read_text(encoding="utf-8"))
        for prueba in datos.get("benchmarks", []):
            nombre = prueba.get("name", "sin_nombre")
            metricas = prueba.get("metrics", {})
            sampled = prueba.get("sampledMetrics", {})
            resumen = []
            for clave in claves_principales:
                if clave in metricas:
                    med = metricas[clave].get("median")
                    resumen.append(f"{clave}={med:.2f}ms" if isinstance(med, (int, float)) else f"{clave}={med}")
                elif clave in sampled:
                    p50 = sampled[clave].get("P50")
                    p95 = sampled[clave].get("P95")
                    if isinstance(p50, (int, float)) and isinstance(p95, (int, float)):
                        estado = "OK<=8.33ms" if clave == "frameDurationCpuMs" and p95 <= 8.33 else ""
                        sufijo = f" [{estado}]" if estado else ""
                        resumen.append(f"{clave}(P50={p50:.2f}ms, P95={p95:.2f}ms){sufijo}")
            print(f" - {nombre}: " + (", ".join(resumen) if resumen else "sin métricas"))
PYEOF
}

verificar_dispositivo_adb() {
  if ! command -v adb >/dev/null 2>&1; then
    echo "Error: no se encontró 'adb' en el PATH. Conecta un dispositivo Android o emulador." >&2
    exit 1
  fi

  DISPOSITIVOS="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
  if [ -z "$DISPOSITIVOS" ]; then
    echo "Error: no hay ningún dispositivo o emulador Android conectado en estado 'device'." >&2
    exit 1
  fi
  echo ">>> Dispositivo detectado: $(echo "$DISPOSITIVOS" | tr '\n' ' ')"
}

if [ "$MODO" = "--ci" ]; then
  echo ">>> [1/3] Ejecutando Detekt, pruebas unitarias (<= 450 líneas), Lint y compilación Release R8..."
  ./gradlew verifyPerformanceAndQuality :app:assembleRelease -PallowUnsignedReleaseCheck=true --no-daemon

  echo ">>> [2/3] Validando compilación, pruebas unitarias y Detekt del sabor Power (-PenablePowerRoot=true)..."
  ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:detekt -PenablePowerRoot=true --no-daemon

  echo ">>> [3/3] Auditando empaquetado binario de assets/dexopt/baseline.prof, librerías .so y peso R8..."
  ./gradlew :app:verifyBaselineProfilePackaging --no-daemon
  echo ">>> Auditoría CI de Baseline Profile, Detekt, sabor Power y R8 finalizada con éxito."
  exit 0
fi

if [ "$MODO" = "--device" ]; then
  verificar_dispositivo_adb
  echo ">>> Ejecutando suite completa Macrobenchmark (Startup TTID/TTFD, Frame Timing 120 FPS y Traza de Tema)..."
  ./gradlew runPeriodicStartupBenchmark --no-daemon
  resumir_metricas_benchmark
  exit 0
fi

if [ "$MODO" = "--theme-trace" ]; then
  verificar_dispositivo_adb
  echo ">>> Ejecutando objetivo diagnóstico Macrobenchmark de cambio de tema a 120 FPS (Perfetto + FrameTiming)..."
  ./gradlew runThemeTransitionBenchmark --no-daemon
  resumir_metricas_benchmark
  exit 0
fi

echo "Uso inválido: '$MODO'. Opciones admitidas: --ci | --device | --theme-trace" >&2
exit 2
