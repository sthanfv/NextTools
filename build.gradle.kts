// Archivo de construcción de nivel superior con configuración común para todos los módulos.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.test) apply false
  alias(libs.plugins.androidx.baselineprofile) apply false
  alias(libs.plugins.compose.compiler) apply false
}
