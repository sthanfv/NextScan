import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlin.jvm)
}

java {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_17)
    freeCompilerArgs.add("-Xskip-metadata-version-check")
  }
}

dependencies {
  compileOnly(libs.detekt.api)

  testImplementation(libs.detekt.test)
  testImplementation(libs.junit)
}
