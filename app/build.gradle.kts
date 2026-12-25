import java.util.Locale
import java.util.Properties
import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.androidx.baselineprofile)
  alias(libs.plugins.detekt)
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
  compileSdk = 37

  val playStoreStrict =
    providers.gradleProperty("playStoreStrict").map { it.equals("true", ignoreCase = true) }.getOrElse(false)
  val explicitPowerRoot = providers.gradleProperty("enablePowerRoot").orNull
  val enablePowerRoot =
    when {
      playStoreStrict -> false
      explicitPowerRoot != null -> explicitPowerRoot.equals("true", ignoreCase = true)
      else -> true
    }
  val enableDirectInstaller = !playStoreStrict
  val explicitSelfUpdater = providers.gradleProperty("enableSelfUpdater").orNull
  val enableSelfUpdater =
    when {
      playStoreStrict -> false
      explicitSelfUpdater != null -> explicitSelfUpdater.equals("true", ignoreCase = true)
      else -> true
    }

  defaultConfig {
    applicationId = "com.nexttools.app"
    minSdk = 26
    targetSdk = 37
    versionCode = 50
    versionName = "3.1.10"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField("boolean", "POWER_ROOT_ENABLED", enablePowerRoot.toString())
    buildConfigField("boolean", "DIRECT_INSTALLER_ENABLED", enableDirectInstaller.toString())
    buildConfigField("boolean", "SELF_UPDATER_ENABLED", enableSelfUpdater.toString())
    buildConfigField(
      "String",
      "EDITION_LABEL",
      if (enablePowerRoot) "\"Completa (con Root opcional)\"" else "\"Estándar (Google Play / F-Droid)\"",
    )
  }

  sourceSets {
    getByName("main") {
      // Aislamiento estricto en tiempo de compilación: el APK estándar de Google Play jamás compila invocaciones 'su' ni escrituras sysfs
      kotlin.directories.add(if (enablePowerRoot) "src/power/kotlin" else "src/standard/kotlin")
      // Aislamiento estricto del actualizador desde GitHub: excluido por completo en Google Play (-PplayStoreStrict=true) y F-Droid (-PenableSelfUpdater=false)
      kotlin.directories.add(if (enableSelfUpdater) "src/updater/kotlin" else "src/noupdater/kotlin")
    }
    if (enablePowerRoot) {
      getByName("debug").manifest.srcFile("src/power/AndroidManifest.xml")
      getByName("release").manifest.srcFile("src/power/AndroidManifest.xml")
    } else if (enableDirectInstaller) {
      getByName("debug").manifest.srcFile("src/installer/AndroidManifest.xml")
      getByName("release").manifest.srcFile("src/installer/AndroidManifest.xml")
    }
  }

  androidResources {
    // Reduce recursos innecesarios de otros idiomas de librerías AndroidX/Material 3 (app 100 % en español)
    localeFilters += listOf("es")
  }

  val customDebugKeystore = file("${rootDir}/debug.keystore")
  val envReleaseStorePath =
    releaseKeystoreProps.getProperty("storeFile")
      ?: providers.environmentVariable("NEXTTOOLS_KEYSTORE_PATH").orNull
  val hasReleaseKeystore = !envReleaseStorePath.isNullOrBlank() && file(envReleaseStorePath).exists()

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
          releaseKeystoreProps.getProperty("storePassword")
            ?: providers.environmentVariable("NEXTTOOLS_KEYSTORE_PASSWORD").orNull
        keyAlias =
          releaseKeystoreProps.getProperty("keyAlias")
            ?: providers.environmentVariable("NEXTTOOLS_KEY_ALIAS").orNull
        keyPassword =
          releaseKeystoreProps.getProperty("keyPassword")
            ?: providers.environmentVariable("NEXTTOOLS_KEY_PASSWORD").orNull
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
    aidl = true
    buildConfig = true
    prefab = true
    resValues = false
    viewBinding = false
    shaders = false
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.maxHeapSize = "1536m"
      }
    }
  }

  val localPropertiesFile = rootProject.file("local.properties")
  val localSdkDir =
    if (localPropertiesFile.exists()) {
      Properties()
        .apply { localPropertiesFile.inputStream().use { load(it) } }
        .getProperty("sdk.dir")
    } else {
      null
    }
  val sdkDirCandidates =
    listOfNotNull(
      localSdkDir,
      providers.environmentVariable("ANDROID_SDK_ROOT").orNull,
      providers.environmentVariable("ANDROID_HOME").orNull,
    ).distinct().map { file(it) }
  val hasNativeToolchain =
    sdkDirCandidates.any { sdk ->
      val ndkDir = File(sdk, "ndk")
      val cmakeDir = File(sdk, "cmake")
      ndkDir.isDirectory && !ndkDir.listFiles().isNullOrEmpty() &&
        cmakeDir.isDirectory && !cmakeDir.listFiles().isNullOrEmpty()
    }
  val requireSwappyNative =
    providers.gradleProperty("requireSwappyNative").map { it.equals("true", ignoreCase = true) }.getOrElse(false)
  if (requireSwappyNative && !hasNativeToolchain) {
    throw GradleException(
      "Se solicitó -PrequireSwappyNative=true pero faltan Android NDK y/o CMake >= 3.22.1 en el SDK. Consulta BUILD_AND_OPTIMIZATION_STANDARDS.md para instalarlos con sdkmanager o Android Studio."
    )
  }
  if (hasNativeToolchain) {
    logger.lifecycle("NextTools Swappy JNI: NDK y CMake detectados; se compilará libnexttools_swappy.so vía Prefab.")
    externalNativeBuild {
      cmake {
        path = file("src/main/cpp/CMakeLists.txt")
      }
    }
  } else {
    logger.lifecycle(
      "NextTools Swappy JNI: NDK/CMake no detectados en el SDK; usando motor Android Frame Pacing nativo (instala NDK + CMake >= 3.22.1 según BUILD_AND_OPTIMIZATION_STANDARDS.md para incluir libnexttools_swappy.so)."
    )
  }

  dependenciesInfo {
    // Requerido por F-Droid / IzzyOnDroid para evitar el bloque binario cifrado de Google en el APK/AAB
    includeInApk = false
    includeInBundle = false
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
  testImplementation(composeBom)
  androidTestImplementation(composeBom)

  // Dependencias principales del sistema Android y Splash Screen oficial (Android 8–17)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Componentes de arquitectura reactiva y ciclo de vida
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Interfaz gráfica nativa con Jetpack Compose y Material 3 (vectores redondeados embebidos en NextToolsIcons.kt)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)

  // Escáner nativo de códigos QR y códigos de barras (CameraX + ZXing + Android Frame Pacing / Swappy 120 FPS)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.games.frame.pacing)
  implementation(libs.zxing.core)

  // Nivel 2 (Shizuku uid 2000 opcional compatible con Google Play, GitHub y F-Droid)
  implementation(libs.shizuku.api)
  implementation(libs.shizuku.provider)

  // Baseline Profiles: instalador AOT en tiempo de instalación y módulo generador de perfiles
  implementation(libs.androidx.profileinstaller)
  baselineProfile(project(":baselineprofile"))

  // Herramientas de inspección y vista previa en depuración
  debugImplementation(libs.androidx.compose.ui.tooling)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Pruebas unitarias locales + Robolectric + Compose UI Test + Coroutines Test
  testImplementation(libs.junit)
  testImplementation(libs.org.json)
  testImplementation(libs.robolectric)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.test.ext.junit)

  // Pruebas instrumentadas en Android (JUnit4 + Compose Test Rule)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}

// Validación de firma Release en fase de ejecución (sin inspección ansiosa de tareas para mantener caliente la Configuration Cache)
val releaseStorePathForCheck =
  releaseKeystoreProps.getProperty("storeFile")
    ?: providers.environmentVariable("NEXTTOOLS_KEYSTORE_PATH").orNull
val releaseKeystoreConfigured =
  !releaseStorePathForCheck.isNullOrBlank() && file(releaseStorePathForCheck).exists()
val allowUnsignedReleaseProvider =
  providers.gradleProperty("allowUnsignedReleaseCheck").map { it.equals("true", ignoreCase = true) }.orElse(false)

tasks.matching { it.name == "bundleRelease" || it.name == "assembleRelease" }.configureEach {
  val requestedTask = name
  val hasKeystore = releaseKeystoreConfigured
  val allowUnsigned = allowUnsignedReleaseProvider
  doFirst {
    if (requestedTask == "bundleRelease" && !hasKeystore) {
      throw GradleException(
        "Para generar el paquete AAB de Google Play Store (bundleRelease) debes configurar un keystore real en keystore.properties o NEXTTOOLS_KEYSTORE_PATH."
      )
    }
    if (requestedTask == "assembleRelease" && !hasKeystore && !allowUnsigned.get()) {
      throw GradleException(
        "Bloqueado por seguridad: assembleRelease requiere keystore real en keystore.properties o NEXTTOOLS_KEYSTORE_PATH (usa -PallowUnsignedReleaseCheck=true solo para validar R8 sin firma en CI)."
      )
    }
  }
}

detekt {
  buildUponDefaultConfig.set(true)
  allRules.set(false)
  parallel.set(true)
  config.setFrom(rootProject.file("config/detekt/detekt.yml"))
  source.setFrom(
    files(
      "src/main/kotlin",
      "src/power/kotlin",
      "src/standard/kotlin",
      "src/updater/kotlin",
      "src/noupdater/kotlin",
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

// Tarea Gradle de auditoría automática del Baseline Profile, Startup Profile y empaquetado R8 (compatible con Configuration Cache)
tasks.register("verifyBaselineProfilePackaging") {
  group = "verification"
  description =
    "Valida las reglas críticas en baseline-prof.txt / startup-prof.txt y, si existe el APK Release, verifica assets/dexopt/baseline.prof, librerías .so y límite de tamaño."

  val baselineFile = layout.projectDirectory.file("src/main/baseline-prof.txt")
  val startupFile = layout.projectDirectory.file("src/main/startup-prof.txt")
  val releaseApkDir = layout.buildDirectory.dir("outputs/apk/release")
  val enforceSwappySo =
    providers.gradleProperty("requireSwappyNative").map { it.equals("true", ignoreCase = true) }.orElse(false)

  doLast {
    val baseline = baselineFile.asFile
    val startup = startupFile.asFile
    if (!baseline.exists() || baseline.length() == 0L) {
      throw GradleException("Falta app/src/main/baseline-prof.txt o está vacío.")
    }
    if (!startup.exists() || startup.length() == 0L) {
      throw GradleException("Falta app/src/main/startup-prof.txt o está vacío.")
    }

    val requiredRules =
      listOf(
        "NextToolsApplication",
        "MainActivity",
        "androidx/core/splashscreen",
        "NavigationKt",
      )
    val baselineText = baseline.readText()
    val startupText = startup.readText()
    requiredRules.forEach { token ->
      if (!baselineText.contains(token)) {
        throw GradleException("baseline-prof.txt no contiene la ruta crítica de arranque: $token")
      }
      if (!startupText.contains(token)) {
        throw GradleException("startup-prof.txt no contiene la ruta crítica de arranque: $token")
      }
    }

    val apkDir = releaseApkDir.get().asFile
    val releaseApk =
      apkDir.listFiles()?.firstOrNull { it.isFile && it.extension == "apk" }
    if (releaseApk != null) {
      val maxBytes = 3_500_000L
      if (releaseApk.length() > maxBytes) {
        throw GradleException(
          "El APK Release (${releaseApk.length()} bytes) excede el presupuesto máximo de 3.5 MB."
        )
      }
      var hasSwappySo = false
      ZipFile(releaseApk).use { zip ->
        val entries = zip.entries().asSequence().map { it.name }.toSet()
        if (!entries.contains("assets/dexopt/baseline.prof")) {
          throw GradleException("El APK Release no empaquetó assets/dexopt/baseline.prof.")
        }
        if (!entries.contains("assets/dexopt/baseline.profm")) {
          throw GradleException("El APK Release no empaquetó assets/dexopt/baseline.profm.")
        }
        if (entries.contains("DebugProbesKt.bin")) {
          throw GradleException("DebugProbesKt.bin no debe incluirse en el APK Release.")
        }
        val requiredSo =
          listOf(
            "libandroidx.graphics.path.so",
            "libimage_processing_util_jni.so",
            "libsurface_util_jni.so",
          )
        requiredSo.forEach { libName ->
          if (entries.none { it.endsWith("/$libName") }) {
            throw GradleException("Falta librería nativa esencial en el APK Release: $libName")
          }
        }
        hasSwappySo = entries.any { it.endsWith("/libnexttools_swappy.so") }
        if (enforceSwappySo.get() && !hasSwappySo) {
          throw GradleException(
            "Se exigió -PrequireSwappyNative=true pero el APK Release no contiene libnexttools_swappy.so. Revisa NDK/CMake según BUILD_AND_OPTIMIZATION_STANDARDS.md."
          )
        }
      }
      val swappyStatus =
        if (hasSwappySo) "libnexttools_swappy.so incluido"
        else "motor nativo Android (sin NDK/CMake local)"
      logger.lifecycle(
        "Verificación Baseline Profile + R8 superada: ${releaseApk.name} (${String.format(Locale.US, "%.2f", releaseApk.length() / (1024.0 * 1024.0))} MB, Swappy: $swappyStatus)."
      )
    } else {
      logger.lifecycle("Reglas baseline-prof.txt y startup-prof.txt verificadas correctamente.")
    }
  }
}
