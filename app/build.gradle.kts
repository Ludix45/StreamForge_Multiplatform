import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
}

fun readEnvValue(project: org.gradle.api.Project, key: String): String {
  val envFile = project.rootProject.file(".env")
  if (envFile.exists()) {
    val properties = Properties()
    envFile.inputStream().use { properties.load(it) }
    val value = properties.getProperty(key)
    if (!value.isNullOrBlank()) return value
  }
  val prop = project.findProperty(key)?.toString()
  if (!prop.isNullOrBlank()) return prop
  val env = System.getenv(key)
  if (!env.isNullOrBlank()) return env
  return ""
}

fun javaStringLiteral(value: String): String {
  val escaped = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\n", "\\n")
    .replace("\r", "\\r")
  return "\"$escaped\""
}

android {
  namespace = "com.example"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.streamforge"
    minSdk = 24
    targetSdk = 36
    versionCode = 7
    versionName = "1.4.1"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField(
      "String",
      "UPDATE_CHANNEL",
      javaStringLiteral(readEnvValue(project, "UPDATE_CHANNEL").ifBlank { "stable" })
    )
  }

  flavorDimensions += "device"
  productFlavors {
    create("mobile") {
      dimension = "device"
      versionCode = 10
      versionName = "1.4.4"
      buildConfigField("String", "UPDATE_TAG_PREFIX", "\"android-v\"")
      buildConfigField("String", "UPDATE_ASSET_KIND", "\"mobile\"")
    }
    create("tv") {
      dimension = "device"
      applicationIdSuffix = ".tv"
      versionCode = 4
      versionName = "1.0.3"
      resValue("string", "app_name", "StreamForge TV")
      buildConfigField("String", "UPDATE_TAG_PREFIX", "\"tv-v\"")
      buildConfigField("String", "UPDATE_ASSET_KIND", "\"tv\"")
    }
  }

  signingConfigs {
    val keystorePropertiesFile = rootProject.file("keystore.properties")
    if (keystorePropertiesFile.exists()) {
      val properties = Properties()
      properties.load(keystorePropertiesFile.inputStream())

      create("release") {
        storeFile = rootProject.file(properties.getProperty("storeFile"))
        storePassword = properties.getProperty("storePassword")
        keyAlias = properties.getProperty("keyAlias")
        keyPassword = properties.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    }
    debug {
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }
  buildFeatures {
    compose = true
    buildConfig = true
    resValues = true
  }
  
  // Expose TMDB_API_KEY and SENTRY_DSN to Scraper and MainActivity
  buildTypes {
    getByName("debug") {
      buildConfigField("String", "TMDB_API_KEY", javaStringLiteral(readEnvValue(project, "TMDB_API_KEY")))
      buildConfigField("String", "SENTRY_DSN", javaStringLiteral(readEnvValue(project, "SENTRY_DSN")))
    }
    getByName("release") {
      buildConfigField("String", "TMDB_API_KEY", javaStringLiteral(readEnvValue(project, "TMDB_API_KEY")))
      buildConfigField("String", "SENTRY_DSN", javaStringLiteral(readEnvValue(project, "SENTRY_DSN")))

      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    }
  }
  
  testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.appcompat)
  implementation(libs.play.services.cast.framework)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.jsoup)
  implementation(libs.media3.exoplayer)
  implementation(libs.media3.exoplayer.hls)
  implementation(libs.media3.ui)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.okhttp.dnsoverhttps)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation(project(":shared"))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
