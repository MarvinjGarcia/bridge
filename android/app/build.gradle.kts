import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    // Internal. It stays the same when the visible name changes. See docs/decisions.md.
    namespace = "com.marvinjgarcia.bridge"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.marvinjgarcia.bridge"
        minSdk = 31
        // With 37, Android silences a service started at boot and asks for one more permission.
        // See docs/decisions.md.
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Without this, apps that do not declare which others they look for, such as Google Keep, leave
    // Bridge out of the menu of a selected text. See docs/decisions.md.
    installation {
        installOptions += "--force-queryable"
    }

    buildFeatures { compose = true }

    lint { disable += "OldTargetApi" }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.coroutines.android)
    implementation(libs.zxing.embedded)

    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.junit)
}
