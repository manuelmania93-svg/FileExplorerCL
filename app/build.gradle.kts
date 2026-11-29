plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.stockfileexplorer.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.stockfileexplorer.app"
        minSdk = 30
        targetSdk = 35
        // CI stamps versionCode from the Actions run number (-PsfeVersionCode=N) so every
        // published build is strictly newer. max() with the source floor matters: if CI
        // run numbering ever resets (workflow recreated, repo forked), raising this floor
        // above the last published versionCode keeps updates flowing instead of stalling
        // below the installed base.
        val stampedVersionCode = providers.gradleProperty("sfeVersionCode").orNull?.toIntOrNull() ?: 0
        versionCode = maxOf(stampedVersionCode, 253)
        // Semantic version. Every PR intended to produce a release bumps this (minor for
        // features, patch for fixes); the publish job skips cleanly when the tag exists,
        // so merges without a bump intentionally publish nothing.
        versionName = "0.9.10"
        testInstrumentationRunner = providers.gradleProperty("sfeTestRunner").orNull ?: "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        if (!System.getenv("SFE_KEYSTORE_PATH").isNullOrBlank()) {
            create("stable") {
                storeFile = file(System.getenv("SFE_KEYSTORE_PATH"))
                storePassword = System.getenv("SFE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SFE_KEY_ALIAS")
                keyPassword = System.getenv("SFE_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            if (!System.getenv("SFE_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation("com.github.junrar:junrar:8.0.0")
    implementation("org.slf4j:slf4j-nop:2.0.17")
    implementation("androidx.media3:media3-exoplayer:1.9.4")
    implementation("androidx.media3:media3-ui:1.9.4")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    // Real org.json on the JVM so the update-manifest parser is unit-testable.
    testImplementation("org.json:json:20240303")

    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
