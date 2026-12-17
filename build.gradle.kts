// Archivo de construcción de nivel superior con configuración común, análisis estático Detekt
// y tareas agregadas de calidad y verificación de Baseline Profiles para todos los módulos.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.test) apply false
  alias(libs.plugins.androidx.baselineprofile) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.detekt) apply false
}

subprojects {
  apply(plugin = "dev.detekt")

  extensions.configure<dev.detekt.gradle.extensions.DetektExtension>("detekt") {
    buildUponDefaultConfig.set(true)
    allRules.set(false)
    parallel.set(true)
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    source.setFrom(
      files(
        "src/main/kotlin",
        "src/power/kotlin",
        "src/standard/kotlin",
        "src/test/kotlin",
        "src/androidTest/kotlin",
      ),
    )
  }

  tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
    jvmTarget.set("17")
    reports {
      html.required.set(true)
      sarif.required.set(true)
      markdown.required.set(true)
      checkstyle.required.set(false)
    }
  }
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
