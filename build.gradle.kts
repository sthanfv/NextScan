plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.detekt) apply false
}

tasks.register("verifyAll") {
  group = "verification"
  description = "Ejecuta Detekt, pruebas unitarias/UI locales y Android Lint de NextScan."
  dependsOn(":app:detekt", ":app:testDebugUnitTest", ":app:lintDebug")
}
