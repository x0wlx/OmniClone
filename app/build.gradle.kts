plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.x0wlx.omniclone"
    compileSdk = 34

    base {
        archivesName.set("OmniClone-v1.2.0")
    }

    defaultConfig {
        applicationId = "io.github.x0wlx.omniclone"
        minSdk = 30
        targetSdk = 34
        versionCode = 4
        versionName = "1.2.0"
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_PATH") ?: "omniclone.p12")
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "omniclone"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
            storeType = "PKCS12"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    buildFeatures {
        buildConfig = false
        resValues = false
        aidl = false
        renderScript = false
        shaders = false
        viewBinding = false
        compose = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/*.kotlin_module",
                "kotlin/**",
                "DebugProbesKt.bin"
            )
        }
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
}
