plugins {
    id("com.android.application")
}

val roshdApiBaseUrl =
    providers.gradleProperty("ROSHD_API_BASE_URL").orElse("").get()

val escapedApiBaseUrl = roshdApiBaseUrl
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.roshd.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.roshd.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 3
        versionName = "3.0"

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
}
