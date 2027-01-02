plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val signingStore = System.getenv("KMUSIC_KEYSTORE")

android {
    namespace = "com.kmusic.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.kmusic.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "1.4.1"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // The owner's keys, from CI secrets. The YouTube key must be locked in Google Cloud to this app and its signature,
        // because anyone can read it out of the APK.
        buildConfigField("String", "YOUTUBE_KEY", "\"${System.getenv("KMUSIC_YOUTUBE_KEY").orEmpty()}\"")
        buildConfigField("String", "JAMENDO_ID", "\"${System.getenv("KMUSIC_JAMENDO_ID").orEmpty()}\"")
    }

    signingConfigs {
        // The key only exists in CI secrets. Without it the release APK is built unsigned.
        if (signingStore != null) create("release") {
            storeFile = file(signingStore)
            storeType = "pkcs12"
            storePassword = System.getenv("KMUSIC_KEYSTORE_PASSWORD")
            keyAlias = "kmusic"
            keyPassword = System.getenv("KMUSIC_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets["main"].kotlin.directories.add("src/main/kotlin")
    sourceSets["test"].kotlin.directories.add("src/test/kotlin")
    // Packed libraries make a download several megabytes smaller.
    packaging { jniLibs.useLegacyPackaging = true }
    lint { abortOnError = true }
}

dependencies {
    val media3 = "1.11.2"
    val room = "2.8.5"
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.google.ai.edge.litert:litert:1.4.1") // finds the people in a photo, on the phone

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
