plugins {
    id("com.android.application") version "9.4.1"
}

android {
    namespace = "com.mms.capsime"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "com.mms.capsime"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("keystore/caps.keystore")
            storePassword = "android"
            keyAlias = "caps"
            keyPassword = "android"
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
