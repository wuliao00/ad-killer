plugins { id("com.android.application") }

android {
    namespace = "io.github.adkiller"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.adkiller"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "io.github.adkiller.UiSmokeInstrumentation"
        versionCode = 7
        versionName = "0.6.0-beta.1"
    }
    buildFeatures { aidl = true; buildConfig = true }
    sourceSets.getByName("main").assets.srcDir(rootProject.file("licenses"))
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/ocrAssets"))
    signingConfigs {
        create("formal") {
            val path = System.getenv("ANDROID_KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            if (!System.getenv("ANDROID_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("formal")
            }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true }
}

dependencies {
    implementation(project(":selector"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("com.google.re2j:re2j:1.8") // Same bounded regex engine/license already shipped by :selector.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// A release task must never silently produce an unsigned or Debug-signed artifact.
gradle.taskGraph.whenReady {
    // Pinned AGP 8.7.3, one release variant, no product flavors. Match actual distributable
    // artifact tasks, not packageReleaseResources or bundleReleaseLocalLintAar (lint input).
    val formalArtifactTasks = allTasks.filter { it.project == project && it.name in setOf(
        "assembleRelease", "bundleRelease", "packageRelease", "packageReleaseBundle",
        "packageReleaseUniversalApk", "signRelease", "signReleaseBundle"
    ) }
    if (formalArtifactTasks.isNotEmpty()) {
        listOf("ANDROID_KEYSTORE_PATH", "ANDROID_KEYSTORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD").forEach {
            check(!System.getenv(it).isNullOrBlank()) {
                "Formal release signing input missing: $it; artifact tasks: ${formalArtifactTasks.joinToString { task -> task.path }}"
            }
        }
        check(file(System.getenv("ANDROID_KEYSTORE_PATH")).isFile) { "Formal release keystore is not a file" }
    }
}

// Fixed reviewed artifact downloaded by the build host, NEVER by the Android app.
val prepareOcrAssets by tasks.registering(Exec::class) {
    inputs.files(rootProject.file("scripts/prepare_ocr_assets.py"), rootProject.file("scripts/verify_recognition_model.py"),
        rootProject.file("models/recognition-candidate.json"))
    outputs.dir(layout.buildDirectory.dir("generated/ocrAssets"))
    commandLine("python3", rootProject.file("scripts/prepare_ocr_assets.py").absolutePath,
        "--output", layout.buildDirectory.dir("generated/ocrAssets").get().asFile.absolutePath)
}
tasks.named("preBuild").configure { dependsOn(prepareOcrAssets) }
