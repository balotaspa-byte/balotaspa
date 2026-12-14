import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

val localEnvironment = Properties().apply {
    val file = rootProject.file("../.env.local")
    if (file.exists()) file.inputStream().use { load(it) }
}
val adminLoginEmail = localEnvironment.getProperty("VITE_ADMIN_LOGIN_EMAIL", "")
    .trim().trim('"', '\'')
    .replace("\\", "\\\\").replace("\"", "\\\"")

// Firma de release (fuera del repo). Sin este archivo el release no se firma y no sirve para actualizar.
val releaseSigning = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.byrios.balotaspa"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.byrios.balotaspa"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.4.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "ADMIN_LOGIN_EMAIL", "\"$adminLoginEmail\"")
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"https://balotaspa-5061a.web.app/android/version.json\"")
    }

    signingConfigs {
        if (releaseSigning.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".nativepreview"
            buildConfigField("boolean", "UPDATES_ENABLED", "false")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("boolean", "UPDATES_ENABLED", "true")
        }
    }

    lint {
        checkReleaseBuilds = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.08.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("com.composables:icons-lucide-android:2.2.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-firestore")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
