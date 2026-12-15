import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.androidx.baselineprofile)
}

val releaseKeystorePropsFile = rootProject.file("keystore.properties")
val releaseKeystoreProps =
  Properties().apply {
    if (releaseKeystorePropsFile.exists()) {
      releaseKeystorePropsFile.inputStream().use { load(it) }
    }
  }

android {
  namespace = "com.nexttools.app"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.nexttools.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 13
    versionName = "2.3.2"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  androidResources {
    // Reduce recursos innecesarios de decenas de idiomas de librerías AndroidX/Material 3
    localeFilters += listOf("es", "en")
  }

  val customDebugKeystore = file("${rootDir}/debug.keystore")
  val envReleaseStorePath =
    releaseKeystoreProps.getProperty("storeFile") ?: System.getenv("NEXTTOOLS_KEYSTORE_PATH")
  val hasReleaseKeystore = !envReleaseStorePath.isNullOrBlank() && file(envReleaseStorePath).exists()
  val isPlayStoreBundleRequested =
    gradle.startParameter.taskNames.any { it.contains("bundleRelease", ignoreCase = true) }
  val isAssembleReleaseRequested =
    gradle.startParameter.taskNames.any { it.contains("assembleRelease", ignoreCase = true) }
  val allowUnsignedReleaseCheck =
    (findProperty("allowUnsignedReleaseCheck")?.toString()?.toBooleanStrictOrNull() == true)

  if (isPlayStoreBundleRequested && !hasReleaseKeystore) {
    throw GradleException(
      "Para generar el paquete AAB de Google Play Store (bundleRelease) debes configurar un keystore real en keystore.properties o NEXTTOOLS_KEYSTORE_PATH."
    )
  }
  if (isAssembleReleaseRequested && !hasReleaseKeystore && !allowUnsignedReleaseCheck) {
    throw GradleException(
      "Bloqueado por seguridad: assembleRelease requiere keystore real en keystore.properties o NEXTTOOLS_KEYSTORE_PATH (usa -PallowUnsignedReleaseCheck=true solo para validar R8 sin firma en CI)."
    )
  }

  signingConfigs {
    // Usa debug.keystore local de la raíz solo si existe; de lo contrario, usa la firma debug estándar del Android SDK
    if (customDebugKeystore.exists()) {
      create("debugConfig") {
        storeFile = customDebugKeystore
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
    if (hasReleaseKeystore) {
      create("releaseConfig") {
        storeFile = file(envReleaseStorePath!!)
        storePassword =
          releaseKeystoreProps.getProperty("storePassword") ?: System.getenv("NEXTTOOLS_KEYSTORE_PASSWORD")
        keyAlias =
          releaseKeystoreProps.getProperty("keyAlias") ?: System.getenv("NEXTTOOLS_KEY_ALIAS")
        keyPassword =
          releaseKeystoreProps.getProperty("keyPassword") ?: System.getenv("NEXTTOOLS_KEY_PASSWORD")
      }
    }
  }

  val fallbackSigning =
    if (customDebugKeystore.exists()) signingConfigs.getByName("debugConfig")
    else signingConfigs.getByName("debug")

  buildTypes {
    debug {
      signingConfig = fallbackSigning
    }
    release {
      // Optimización R8 y reducción estricta de recursos para un binario ultraligero y fluido a 120 FPS
      isMinifyEnabled = true
      isShrinkResources = true
      signingConfig =
        if (hasReleaseKeystore) signingConfigs.getByName("releaseConfig") else null
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      // Elimina sondas de depuración de corrutinas y metadatos de versión redundantes sin tocar META-INF/services/
      excludes += "/DebugProbesKt.bin"
      excludes += "/META-INF/*.version"
    }
  }
}

baselineProfile {
  // Fusiona los perfiles en el conjunto principal para acelerar arranque y animaciones a 120 FPS
  mergeIntoMain = true
  // Reordena clases de arranque en classes.dex junto a R8 (Startup Profile + DEX Layout Optimization)
  dexLayoutOptimization = true
  // Guarda los perfiles generados dentro de src/ para versionarlos en Git
  saveInSrc = true
  // Se regenera bajo demanda (:app:generateReleaseBaselineProfile) sin bloquear CI sin emulador
  automaticGenerationDuringBuild = false
}

kotlin {
  // Usa el JDK 21 preinstalado manteniendo compatibilidad de bytecode JVM 17
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Dependencias principales del sistema Android
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Componentes de arquitectura reactiva y ciclo de vida
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Interfaz gráfica nativa con Jetpack Compose y Material 3 (vectores redondeados embebidos en NextToolsIcons.kt)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)

  // Escáner nativo de códigos QR y códigos de barras (CameraX + ZXing 100 % offline)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.zxing.core)

  // Baseline Profiles: instalador AOT en tiempo de instalación y módulo generador de perfiles
  implementation(libs.androidx.profileinstaller)
  baselineProfile(project(":baselineprofile"))

  // Herramientas de inspección y vista previa en depuración
  debugImplementation(libs.androidx.compose.ui.tooling)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Pruebas unitarias locales
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Pruebas instrumentadas en Android (JUnit4 + Compose Test Rule)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
