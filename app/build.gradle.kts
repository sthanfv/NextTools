plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.nexttools.app"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.nexttools.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 8
    versionName = "2.0.0"
  }

  val customDebugKeystore = file("${rootDir}/debug.keystore")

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
  }

  buildTypes {
    debug {
      signingConfig =
        if (customDebugKeystore.exists()) {
          signingConfigs.getByName("debugConfig")
        } else {
          signingConfigs.getByName("debug")
        }
    }
    release {
      // Optimización y ofuscación R8 habilitada para entregas de producción ligeras
      isMinifyEnabled = true
      isShrinkResources = true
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
    }
  }
}

kotlin {
  // Usa el JDK 21 preinstalado sin descargar JDK 17, manteniendo compatibilidad de bytecode JVM 17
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

  // Interfaz gráfica nativa con Jetpack Compose y Material 3
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)

  // Herramientas de inspección y vista previa en depuración
  debugImplementation(libs.androidx.compose.ui.tooling)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Pruebas unitarias locales
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Pruebas instrumentadas en Android
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
