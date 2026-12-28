plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.zirakusa.stone.nativeapp"
    compileSdk = 36
    defaultConfig {
        // Preview can coexist with Stone 1.3.2; never overwrite its user data.
        applicationId = "com.zirakusa.stone.kotlin.preview"
        minSdk = 26
        targetSdk = 35
        versionCode = 116
        versionName = "2.2.0"
        // Solo las arquitecturas para las que se compila el núcleo Rust (motor/).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    ndkVersion = "29.0.13113456"
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("motor/jniLibs"))
    buildFeatures {
        compose = true
        buildConfig = true
    }
    bundle {
        // Stone selects its locale at runtime in attachBaseContext. Keep all
        // translations in the APK instead of relying on a Play language split.
        language { enableSplit = false }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.systemProperty("roborazzi.test.record", "true")
            // El motor compilado para el PC: las pruebas de etiquetas escriben archivos de verdad.
            it.systemProperty("stone.motor.host", layout.buildDirectory.file("motor/host/libstone_motor.so").get().asFile.path)
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildTypes {
        debug {
            // Diagnostic-only A/B switch. Release and preview builds never expose it.
            buildConfigField("boolean", "AUDIO_DIAGNOSTICS_ENABLED", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "AUDIO_DIAGNOSTICS_ENABLED", "false")
        }
        create("preview") {
            initWith(getByName("release"))
            // Family key (privadeo/firma) in ~/.android/debug.keystore, like every app of the family.
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("boolean", "AUDIO_DIAGNOSTICS_ENABLED", "false")
        }
    }
}
dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.documentfile:documentfile:1.0.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // «Escuchar juntos»: conectar teléfonos cercanos sin internet. La pieza de Google pide además `fragment` al día.
    implementation("com.google.android.gms:play-services-nearby:19.5.1")
    implementation("androidx.fragment:fragment:1.8.9")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.79.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.79.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }

// Núcleo Rust (android-native/motor): `cargo ndk` deja libstone_motor.so en build/motor/jniLibs/<abi>/.
// Necesita `rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android` y `cargo install cargo-ndk`.
val motorDir = rootProject.file("motor")
val motorOut = layout.buildDirectory.dir("motor/jniLibs")
val buildMotor by tasks.registering(Exec::class) {
    description = "Compila el núcleo Rust para Android."
    workingDir = motorDir
    inputs.dir(motorDir.resolve("src")); inputs.files(motorDir.resolve("Cargo.toml"), motorDir.resolve("Cargo.lock"))
    outputs.dir(motorOut)
    doFirst { environment("ANDROID_NDK_HOME", android.ndkDirectory.absolutePath) }
    commandLine("cargo", "ndk", "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64", "-P", "26",
        "-o", motorOut.get().asFile.absolutePath, "build", "--release", "--locked")
    // cargo-ndk copia también la .so del crate del códec; Stone solo carga libstone_motor.so.
    doLast { motorOut.get().asFile.walk().filter { it.isFile && it.name != "libstone_motor.so" }.forEach { it.delete() } }
}
val testMotor by tasks.registering(Exec::class) {
    description = "Pruebas del núcleo Rust."
    workingDir = motorDir
    commandLine("cargo", "test", "--release", "--locked")
}
val hostMotor by tasks.registering(Exec::class) {
    description = "El mismo motor para el PC, que cargan las pruebas de etiquetas."
    workingDir = motorDir
    dependsOn(testMotor)
    val built = (System.getenv("CARGO_TARGET_DIR")?.let(::File) ?: motorDir.resolve("target")).resolve("release/libstone_motor.so")
    val copy = layout.buildDirectory.file("motor/host/libstone_motor.so").get().asFile
    commandLine("cargo", "build", "--release", "--locked")
    doLast { built.copyTo(copy, overwrite = true) }
}
tasks.named("preBuild") { dependsOn(buildMotor) }
tasks.matching { it.name == "testDebugUnitTest" }.configureEach { dependsOn(testMotor, hostMotor) }

