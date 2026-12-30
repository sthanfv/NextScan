plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.test) apply false
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.detekt) apply false
  alias(libs.plugins.androidx.baselineprofile) apply false
}

tasks.register("verifyAll") {
  group = "verification"
  description =
    "Ejecuta pruebas de reglas Detekt, análisis Detekt, pruebas unitarias/UI, compilación de :baselineprofile y Android Lint."
  dependsOn(
    ":detekt-rules:test",
    ":app:detekt",
    ":app:testDebugUnitTest",
    ":baselineprofile:compileBenchmarkReleaseKotlin",
    ":baselineprofile:compileNonMinifiedReleaseKotlin",
    ":app:lintDebug",
  )
}
