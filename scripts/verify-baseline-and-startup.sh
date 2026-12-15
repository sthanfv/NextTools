#!/usr/bin/env bash
# ==============================================================================
# Script automatizado de verificación de Baseline Profile, Detekt, R8 y Startup
# Uso:
#   ./scripts/verify-baseline-and-startup.sh --ci      # Auditoría completa sin emulador (CI / local)
#   ./scripts/verify-baseline-and-startup.sh --device  # Ejecuta Macrobenchmark real vía ADB y resume métricas
# ==============================================================================
set -euo pipefail

MODO="${1:---ci}"
RAIZ_PROYECTO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$RAIZ_PROYECTO"

chmod +x ./gradlew

if [ "$MODO" = "--ci" ]; then
  echo ">>> [1/2] Ejecutando Detekt, pruebas unitarias (<= 450 líneas), Lint y compilación Release R8..."
  ./gradlew verifyPerformanceAndQuality :app:assembleRelease -PallowUnsignedReleaseCheck=true --no-daemon

  echo ">>> [2/2] Auditando empaquetado binario de assets/dexopt/baseline.prof, librerías .so y peso R8..."
  ./gradlew :app:verifyBaselineProfilePackaging --no-daemon
  echo ">>> Auditoría CI de Baseline Profile, Detekt y R8 finalizada con éxito."
  exit 0
fi

if [ "$MODO" = "--device" ]; then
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
  echo ">>> Ejecutando Macrobenchmark de Startup (TTID/TTFD) y Frame Timing (120 FPS)..."
  ./gradlew runPeriodicStartupBenchmark --no-daemon

  echo ">>> Resumen de métricas JSON generadas por Macrobenchmark:"
  python3 - <<'PYEOF'
import json, pathlib

archivos = sorted(pathlib.Path("baselineprofile/build/outputs/connected_android_test_additional_output").rglob("*benchmarkData.json"))
if not archivos:
    print("No se encontraron archivos benchmarkData.json en connected_android_test_additional_output.")
else:
    for ruta in archivos:
        datos = json.loads(ruta.read_text(encoding="utf-8"))
        for prueba in datos.get("benchmarks", []):
            nombre = prueba.get("name", "sin_nombre")
            metricas = prueba.get("metrics", {})
            resumen = []
            for clave in ("timeToInitialDisplayMs", "timeToFullDisplayMs", "frameDurationCpuMs", "frameOverrunMs"):
                if clave in metricas:
                    med = metricas[clave].get("median")
                    resumen.append(f"{clave}={med:.2f}ms" if isinstance(med, (int, float)) else f"{clave}={med}")
            print(f" - {nombre}: " + (", ".join(resumen) if resumen else "sin métricas"))
PYEOF
  exit 0
fi

echo "Uso inválido: '$MODO'. Opciones admitidas: --ci | --device" >&2
exit 2
