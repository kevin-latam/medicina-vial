import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
}


val googleWebClientId = providers.gradleProperty("GOOGLE_ID").orElse(providers.environmentVariable("GOOGLE_ID")).orElse(providers.fileContents(rootProject.layout.projectDirectory.file(".env")).asText.map { text ->
    text.lineSequence().map { it.trim().removePrefix("export ") }.firstOrNull { it.substringBefore('=').trim() == "GOOGLE_ID" }?.substringAfter('=')?.trim()?.trim('"', '\'').orEmpty()
}).orElse("").get().takeIf { it.matches(Regex("[0-9]+-[A-Za-z0-9_-]+[.]apps[.]googleusercontent[.]com")) }.orEmpty()

android {
    compileSdk = 36
    namespace = "lat.medicina.androidApp"

    defaultConfig {
        applicationId = "lat.medicina.androidApp"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.0-alpha.3"
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = true
    }

    packaging {
        jniLibs {
            keepDebugSymbols.add("**/libandroidx.graphics.path.so")
            keepDebugSymbols.add("**/libdatastore_shared_counter.so")
        }
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    // Shared KMP Module
    implementation(projects.shared)

    // Android Host & Compose Entry Point
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // Compose UI/Foundation used by MainActivity to draw the system-bar strips
    // (versions managed by the compose BOM declared below).
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)

    // Dependency Injection (Koin Android)
    implementation(libs.koin.android)

    // Native Google sign-in (Credential Manager + Google ID token)
    implementation(libs.androidx.credentials.core)
    implementation(libs.androidx.credentials.play)
    implementation(libs.google.identity)

    // Logging
    implementation(libs.napier)

    // Compose Tooling (Debug only)
    implementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)


    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // Static Analysis
    detektPlugins(libs.compose.rules.detekt)
}

detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(rootProject.files("config/detekt/detekt.yml"))
    baseline = rootProject.file("config/detekt/detekt-baseline.xml")
    source.setFrom(files("src/main/java"))
}