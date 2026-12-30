import java.io.File
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val signingProps = Properties().apply {
  val propsFile = File(System.getProperty("user.home"), ".android/personal-copy-assistant-signing.properties")
  if (propsFile.isFile) {
    propsFile.inputStream().use { load(it) }
  }
}

fun signingProp(name: String): String? =
  System.getenv(name)?.takeIf { it.isNotBlank() } ?: signingProps.getProperty(name)?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = signingProp("RELEASE_STORE_FILE")
val hasReleaseSigning = releaseStoreFilePath != null &&
  File(releaseStoreFilePath).isFile &&
  signingProp("RELEASE_STORE_PASSWORD") != null &&
  signingProp("RELEASE_KEY_ALIAS") != null &&
  signingProp("RELEASE_KEY_PASSWORD") != null

android {
  namespace = "com.hemanthyadaav.personalcopyassistant"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.hemanthyadaav.personalcopyassistant"
    minSdk = 28
    targetSdk = 35
    versionCode = 2
    versionName = "1.0.1"
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = File(releaseStoreFilePath!!)
        storePassword = signingProp("RELEASE_STORE_PASSWORD")
        keyAlias = signingProp("RELEASE_KEY_ALIAS")
        keyPassword = signingProp("RELEASE_KEY_PASSWORD")
      }
    }
  }

  flavorDimensions += "edition"
  productFlavors {
    create("standard") {
      dimension = "edition"
      buildConfigField("Boolean", "AUTO_SYNC_SUPPORTED", "false")
    }
    create("autosync") {
      dimension = "edition"
      buildConfigField("Boolean", "AUTO_SYNC_SUPPORTED", "true")
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      signingConfig = if (hasReleaseSigning) {
        signingConfigs.getByName("release")
      } else {
        signingConfigs.getByName("debug")
      }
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
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)

  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)

  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
