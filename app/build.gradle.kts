import org.gradle.api.file.DuplicatesStrategy

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.plentychess.android"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.plentychess.android"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            // Only the ABI the upstream PlentyChess "arch=android" target builds for.
            abiFilters += listOf("arm64-v8a")
        }
    }

    // The native UCI binary is a *runtime-executed* helper (not a JNI .so),
    // but naming it lib*.so lets AGP package it uncompressed into the APK's
    // native library directory and keeps it executable after install.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isDebuggable = true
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
    sourceSets {
        getByName("main") {
            // Pulls in app/src/main/jniLibs/<abi>/libplentychess.so if present,
            // which is where scripts/build_engine.sh / CI copies the compiled engine.
            jniLibs.srcDirs("src/main/jniLibs")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

/**
 * Copies the native PlentyChess binaries produced by scripts/build_engine.sh
 * (or by the CI "Build engine" step) from the directory pointed at by the
 * `plentychess.engineDir` Gradle property into app/src/main/jniLibs/<abi>/
 * as libplentychess.so, so AGP packages them into the APK.
 *
 * If nothing has been built yet, this task is a (loud) no-op: the app will
 * still compile, but will fail at runtime with a clear "engine not found"
 * message instead of a silent crash.
 */
tasks.register("copyEngineBinaries") {
    val engineDir = project.findProperty("plentychess.engineDir") as String? ?: "../engine-build"
    val engineDirFile = rootProject.file(engineDir)
    val targetBase = file("src/main/jniLibs")

    doLast {
        val abis = listOf("arm64-v8a")
        var copied = 0
        abis.forEach { abi ->
            val src = engineDirFile.resolve(abi).resolve("libplentychess.so")
            if (src.exists()) {
                val destDir = targetBase.resolve(abi)
                destDir.mkdirs()
                src.copyTo(destDir.resolve("libplentychess.so"), overwrite = true)
                copied++
                logger.lifecycle("PlentyChess: copied engine binary for $abi")
            }
        }
        if (copied == 0) {
            logger.warn(
                "PlentyChess: no compiled engine binary found under '$engineDirFile'. " +
                    "Run scripts/build_engine.sh first (see README.md) or let CI do it. " +
                    "The app will build but the engine will not start at runtime."
            )
        }
    }
}

tasks.matching { it.name.startsWith("merge") && it.name.contains("JniLibFolders") }
    .configureEach { dependsOn("copyEngineBinaries") }

tasks.matching { it.name.startsWith("pre") && it.name.endsWith("Build") }
    .configureEach { dependsOn("copyEngineBinaries") }
