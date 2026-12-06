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
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("keystore/caps.keystore")
            storePassword = "android"
            keyAlias = "caps"
            keyPassword = "android"
        }
        // Ключ загрузки для Google Play: свойства лежат в ~/.gradle/gradle.properties, в репозитории их нет.
        // Без свойств релизная сборка остаётся неподписанной (так её собирает F-Droid).
        val uploadFile = providers.gradleProperty("capsUploadStoreFile").orNull
        if (uploadFile != null) {
            create("upload") {
                storeFile = file(uploadFile)
                storePassword = providers.gradleProperty("capsUploadStorePassword").get()
                keyAlias = providers.gradleProperty("capsUploadKeyAlias").get()
                keyPassword = providers.gradleProperty("capsUploadKeyPassword").get()
            }
        }
    }
    buildTypes {
        release {
            signingConfigs.findByName("upload")?.let { signingConfig = it }
        }
    }
}

// CatalogTest читает ресурсы как файлы: без этого Gradle не перезапустит тесты после правки method.xml.
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/res")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
