plugins {
  id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose")
}
android {
  namespace = "com.fatihdr.plus"; compileSdk = 35
  defaultConfig { applicationId = "com.fatihdr.plus"; minSdk = 26; targetSdk = 35; versionCode = 20; versionName = "0.20" }
  signingConfigs {
    create("release") {
      System.getenv("KEYSTORE_FILE")?.let {
        storeFile = file(it); storeType = "pkcs12"; keyAlias = "fatihdr"
        storePassword = System.getenv("KEYSTORE_PASSWORD"); keyPassword = System.getenv("KEYSTORE_PASSWORD")
      }
    }
  }
  buildTypes { release { signingConfig = signingConfigs.getByName("release") } }
  buildFeatures { compose = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
  lint { checkReleaseBuilds = false }
}
dependencies {
  implementation(platform("androidx.compose:compose-bom:2024.12.01"))
  implementation("androidx.compose.material3:material3")
  implementation("androidx.activity:activity-compose:1.9.3")
  implementation("org.tensorflow:tensorflow-lite:2.16.1")
  for (m in listOf("transformer","effect","common","exoplayer","ui")) implementation("androidx.media3:media3-$m:1.5.1")
}
