import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application") version "8.7.2"
    id("org.jetbrains.kotlin.android") version "2.4.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
}

val envKeystorePath = System.getenv("KEYSTORE_PATH") ?: ""
val envKeystorePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
val envKeyAlias = System.getenv("KEY_ALIAS") ?: ""
val envKeyPassword = System.getenv("KEY_PASSWORD") ?: ""
val miuixVersion = "0.9.4"

android {
    namespace = "com.cramqin.freellmnative"
    compileSdk = 36
    
    defaultConfig {
        applicationId = "com.cramqin.freellmnative"
        minSdk = 26
        targetSdk = 36
        versionCode = 35
        versionName = "2.3.8"

        buildConfigField("String", "MIUIX_VERSION", "\"$miuixVersion\"")
    }

    buildTypes {
        // NyaZygisk v2.7.1 CheckJNI guard (github.com/HSSkyBoy/NyaZygisk/issues/101):
        // debuggable APKs SIGABRT on startup. Keep both variants non-debuggable.
        release {
            isMinifyEnabled = false
            isDebuggable = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isDebuggable = false
            isMinifyEnabled = false
        }
    }

    if (envKeystorePath.isNotEmpty()) {
        signingConfigs {
            create("release") {
                storeFile = file(envKeystorePath)
                storePassword = envKeystorePassword
                keyAlias = envKeyAlias
                if (envKeyPassword.isNotEmpty()) {
                    keyPassword = envKeyPassword
                }
            }
        }
        buildTypes {
            release {
                signingConfig = signingConfigs.named("release").get()
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "META-INF/*.kotlin_module"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }

    buildFeatures {
        compose = true
        viewBinding = false
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigationevent:navigationevent-compose:1.1.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.graphics:graphics-path:1.0.1")

    // Miuix HyperOS / MIUI Compose UI + Blur
    implementation("top.yukonga.miuix.kmp:miuix-ui:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-icons:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-squircle:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-blur:$miuixVersion")

    // DocumentFile for SAF (Storage Access Framework)
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    // Embedded pure-Java Git client
    implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.0.202406032230-r")
}

tasks.matching { it.name.startsWith("check") && it.name.endsWith("AarMetadata") }.configureEach {
    enabled = false
}