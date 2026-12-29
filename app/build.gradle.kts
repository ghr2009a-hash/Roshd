plugins {
    id("com.android.application")
}

val roshdApiBaseUrl =
    providers.gradleProperty("ROSHD_API_BASE_URL").orElse("").get().trim().trimEnd('/')

val escapedApiBaseUrl = roshdApiBaseUrl
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

val googleClientId =
    providers.gradleProperty("ROSHD_GOOGLE_CLIENT_ID").orElse("").get().trim()

android {
    namespace = "com.roshd.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.roshd.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 5
        versionName = "5.0"

        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"$googleClientId\"")

        buildConfigField(
            "String",
            "ROSHD_API_BASE_URL",
            "\"$escapedApiBaseUrl\""
        )
    }

    buildFeatures {
        buildConfig = true
    }

    // A fixed key lets each new APK install over the old one without losing data.
    signingConfigs {
        getByName("debug") {
            storeFile = file("roshd-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }

        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}

dependencies {
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}name: Build ROSHD APK

on:
  push:
    branches: [ "main", "master" ]
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout
        uses: actions/checkout@v4

      - name: Set up JDK 21
        uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: '21'

      - name: Setup Gradle 9.6.0
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '9.6.0'

      - name: Build Debug APK
        env:
          ROSHD_API_BASE_URL: ${{ secrets.ROSHD_API_BASE_URL }}
          ROSHD_GOOGLE_CLIENT_ID: ${{ secrets.ROSHD_GOOGLE_CLIENT_ID }}
        run: gradle assembleDebug -PROSHD_API_BASE_URL="$ROSHD_API_BASE_URL" -PROSHD_GOOGLE_CLIENT_ID="$ROSHD_GOOGLE_CLIENT_ID"

      - name: Upload APK
        uses: actions/upload-artifact@v4
        with:
          name: ROSHD-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
