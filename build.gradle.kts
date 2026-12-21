// Archivo de construcción raíz desacoplado (sin bloque subprojects para máxima velocidad
// de Configuration Cache y compatibilidad con Project Isolation en Gradle 9).
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.test) apply false
  alias(libs.plugins.androidx.baselineprofile) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.detekt) apply false
}

// Tarea rápida para iteración diaria en PC (sin Lint completo ni doble compilación Debug/Release)
tasks.register("verifyQuickLocal") {
  group = "verification"
  description =
    "Ejecuta Detekt y pruebas unitarias JVM (incluyendo guardia <= 450 líneas) en ~2 minutos para desarrollo local."
  dependsOn(
    ":app:detekt",
    ":baselineprofile:detekt",
    ":app:testDebugUnitTest",
  )
}

// Tarea agregada de verificación integral ejecutable sin emulador (local y CI)
tasks.register("verifyPerformanceAndQuality") {
  group = "verification"
  description =
    "Ejecuta Detekt, pruebas unitarias (<= 450 líneas), compilación de androidTest y :baselineprofile, Lint y validación del Baseline Profile."
  dependsOn(
    ":app:detekt",
    ":baselineprofile:detekt",
    ":app:testDebugUnitTest",
    ":app:compileDebugAndroidTestKotlin",
    ":baselineprofile:compileBenchmarkReleaseKotlin",
    ":app:lintDebug",
    ":app:lintVitalRelease",
    ":app:verifyBaselineProfilePackaging",
  )
}

// Tarea agregada para ejecución periódica de Macrobenchmark (Startup + Frame Timing) con dispositivo/emulador ADB
tasks.register("runPeriodicStartupBenchmark") {
  group = "benchmark"
  description =
    "Ejecuta la suite Macrobenchmark (StartupTimingMetric TTID/TTFD y FrameTimingMetric 120 FPS) en un dispositivo o emulador conectado."
  dependsOn(":baselineprofile:connectedBenchmarkReleaseAndroidTest")
}

// Tarea diagnóstica dedicada para auditar fotogramas a 120 FPS y trazas Perfetto en cambios de tema
tasks.register("runThemeTransitionBenchmark") {
  group = "benchmark"
  description =
    "Ejecuta exclusivamente el objetivo Macrobenchmark diagnóstico de transición de tema a 120 FPS (FrameTimingMetric + TraceSectionMetric Perfetto)."
  dependsOn(":baselineprofile:connectedBenchmarkReleaseAndroidTest")
}
