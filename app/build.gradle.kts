plugins {
    id("com.android.application")
   
}

android {
    namespace = "com.roshd.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.roshd.app"

        minSdk = 23
        targetSdk = 36

        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        debug {
            isMinifyEnabled = false
        }
    }
}
