import java.io.File
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.detekt)
  alias(libs.plugins.androidx.baselineprofile)
}

val versionPropsFile = rootProject.file("version.properties")
val versionProps =
  Properties().apply {
    require(versionPropsFile.exists()) { "Falta version.properties en la raíz del proyecto." }
    versionPropsFile.inputStream().use { load(it) }
  }
val appVersionMajor = versionProps.getProperty("VERSION_MAJOR").toInt()
val appVersionMinor = versionProps.getProperty("VERSION_MINOR").toInt()
val appVersionPatch = versionProps.getProperty("VERSION_PATCH").toInt()
val appVersionCode = versionProps.getProperty("VERSION_CODE").toInt()
val appVersionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch"

val releaseKeystorePropsFile = rootProject.file("keystore.properties")
val releaseKeystoreProps =
  Properties().apply {
    if (releaseKeystorePropsFile.exists()) {
      releaseKeystorePropsFile.inputStream().use { load(it) }
    }
  }

android {
  namespace = "com.nextscan.app"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.nextscan.app"
    minSdk = 26
    targetSdk = 37
    versionCode = appVersionCode
    versionName = appVersionName
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }
    vectorDrawables {
      useSupportLibrary = true
    }
    // Constantes de soporte nativo multi-densidad y límites de escala tipográfica extrema
    buildConfigField("boolean", "ADAPTIVE_MULTI_DENSITY_ENABLED", "true")
    buildConfigField("float", "MIN_ADAPTIVE_FONT_SCALE", "0.85f")
    buildConfigField("float", "MAX_ADAPTIVE_FONT_SCALE", "2.0f")
  }

  androidResources {
    localeFilters += listOf("es", "en")
  }

  // Distribución óptima multi-densidad y multi-ABI en AAB preservando ES/EN dinámicos en vivo
  bundle {
    density {
      enableSplit = true
    }
    abi {
      enableSplit = true
    }
    language {
      enableSplit = false
    }
  }

  // Reproducibilidad F-Droid / IzzyOnDroid (sin bloque de dependencias cifrado de Play)
  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }

  val envReleaseStorePath =
    releaseKeystoreProps.getProperty("storeFile")
      ?: providers.environmentVariable("NEXTSCAN_KEYSTORE_PATH").orNull
  val hasReleaseKeystore = !envReleaseStorePath.isNullOrBlank() && file(envReleaseStorePath).exists()

  signingConfigs {
    if (hasReleaseKeystore) {
      val storePath = requireNotNull(envReleaseStorePath)
      create("release") {
        storeFile = file(storePath)
        storePassword =
          releaseKeystoreProps.getProperty("storePassword")
            ?: providers.environmentVariable("NEXTSCAN_KEYSTORE_PASSWORD").orNull
        keyAlias =
          releaseKeystoreProps.getProperty("keyAlias")
            ?: providers.environmentVariable("NEXTSCAN_KEY_ALIAS").orNull
        keyPassword =
          releaseKeystoreProps.getProperty("keyPassword")
            ?: providers.environmentVariable("NEXTSCAN_KEY_PASSWORD").orNull
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseKeystore) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
    debug {
      isMinifyEnabled = false
    }
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  testOptions {
    unitTests.isIncludeAndroidResources = true
  }

  lint {
    abortOnError = true
    warningsAsErrors = false
    checkReleaseBuilds = true
  }
}

detekt {
  source.setFrom("src/main/kotlin", "src/test/kotlin")
  config.setFrom(rootProject.file("config/detekt/detekt.yml"))
  buildUponDefaultConfig = true
  parallel = true
}

baselineProfile {
  filter {
    include("com.nextscan.app.**")
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.foundation)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)

  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.tesseract4android)
  implementation(libs.haze)

  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.androidx.profileinstaller)
  baselineProfile(project(":baselineprofile"))

  detektPlugins(project(":detekt-rules"))

  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.ext.junit)
}

// Verificación de empaquetado nativo Rust para pipelines de publicación (evita distribuir release sin libnextscan_core.so)
tasks.register("verifyNativeLibsPresentForRelease") {
  group = "verification"
  description = "Verifica que libnextscan_core.so exista para arm64-v8a y armeabi-v7a antes de publicar."
  val jniLibsDir = layout.projectDirectory.dir("src/main/jniLibs").asFile
  val requiredAbis = listOf("arm64-v8a", "armeabi-v7a")
  doLast {
    val missing =
      requiredAbis.filter { abi ->
        val soFile = File(jniLibsDir, "$abi/libnextscan_core.so")
        !soFile.isFile || soFile.length() == 0L
      }
    if (missing.isNotEmpty()) {
      throw GradleException(
        "Falta libnextscan_core.so para ABIs $missing. Compila con: ./scripts/build_rust_android.sh",
      )
    }
  }
}

tasks.matching { it.name in setOf("assembleRelease", "bundleRelease") }.configureEach {
  dependsOn("verifyNativeLibsPresentForRelease")
}
