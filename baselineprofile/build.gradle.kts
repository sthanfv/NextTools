// Módulo generador de Baseline Profiles y Macrobenchmarks para arranque rápido y fluidez a 120 FPS.
plugins {
  alias(libs.plugins.android.test)
  alias(libs.plugins.androidx.baselineprofile)
  alias(libs.plugins.detekt)
}

android {
  namespace = "com.nexttools.app.baselineprofile"
  compileSdk = 36

  defaultConfig {
    minSdk = 28
    targetSdk = 36
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    if (gradle.startParameter.taskNames.any { it.endsWith("runThemeTransitionBenchmark") }) {
      testInstrumentationRunnerArguments["class"] =
        "com.nexttools.app.baselineprofile.NextToolsMacrobenchmarkTest#frameTimingYTrazaDiagnosticaCambioTema120Fps"
    }
  }

  targetProjectPath = ":app"

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

baselineProfile {
  // Permite generar perfiles en un dispositivo conectado (físico o emulador) sin exigir descarga GMD obligatoria
  useConnectedDevices = true
}

dependencies {
  implementation(libs.androidx.test.ext.junit)
  implementation(libs.androidx.test.runner)
  implementation(libs.androidx.test.uiautomator)
  implementation(libs.androidx.benchmark.macro.junit4)
}

detekt {
  buildUponDefaultConfig.set(true)
  allRules.set(false)
  parallel.set(true)
  config.setFrom(rootProject.file("config/detekt/detekt.yml"))
  source.setFrom(files("src/main/kotlin"))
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
