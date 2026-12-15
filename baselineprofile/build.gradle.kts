// Módulo generador de Baseline Profiles y Macrobenchmarks para arranque rápido y fluidez a 120 FPS.
plugins {
  alias(libs.plugins.android.test)
  alias(libs.plugins.androidx.baselineprofile)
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
  implementation(libs.androidx.test.espresso.core)
  implementation(libs.androidx.test.uiautomator)
  implementation(libs.androidx.benchmark.macro.junit4)
}
