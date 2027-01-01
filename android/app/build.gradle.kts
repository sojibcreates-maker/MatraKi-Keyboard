import java.util.Properties
import java.security.SecureRandom
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    sourceSets.getByName("main").java.srcDir("build/generated/source/builtinkey/main") // v3.9 BuiltInKey.kt
    namespace = "com.sojib.matraki"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "com.sojib.matraki"
        minSdk = 24
        targetSdk = 34
        versionCode = 48
        versionName = "4.6"
        // v4.0: SHA-256 of the release signing certificate (CN=Md Sojib Hossain, O=MatraKi, C=BD). The built-in
        // updater installs only APKs signed with this certificate.
        buildConfigField("String", "UPDATE_CERT_SHA256", "\"d76a7101c3fbe0dad741c4b43ae2064d605eff5f0ae2afedd32057edbdd12e00\"")
    }
    buildFeatures { buildConfig = true }
    // v4.1.1: the voice-guide clips are opened with AssetManager.openFd, which needs them stored uncompressed
    androidResources { noCompress += listOf("ogg") }
    // v4.6 offline voice: libmatraki_asr.so (android/asr, Rust + tinyasr) for arm64-v8a, armeabi-v7a and x86_64
    // (emulators, Chromebooks), built by the buildAsr task below. Kept compressed in the APK (extracted on install)
    // so the download grows as little as possible.
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("asr-jni"))
    packaging { jniLibs { useLegacyPackaging = true } }
    // v4.0: «github» = the APK from GitHub releases with the built-in updater; «store» = app stores (no updater,
    // no REQUEST_INSTALL_PACKAGES; the store updates the app).
    flavorDimensions += "dist"
    productFlavors {
        create("github") { dimension = "dist"; buildConfigField("boolean", "UPDATER_ENABLED", "true") }
        create("store") { dimension = "dist"; buildConfigField("boolean", "UPDATER_ENABLED", "false") }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
        htmlReport = true
        xmlReport = false
    }
    // Release signing: values come from a gitignored keystore.properties file
    // (storeFile, storePassword, keyAlias, keyPassword) or environment variables
    // MATRAKI_STORE_FILE, MATRAKI_STORE_PASSWORD, MATRAKI_KEY_ALIAS, MATRAKI_KEY_PASSWORD.
    // Without them, the release build is left unsigned. v4.0: CI (.github/workflows/android-release.yml) decodes the
    // PKCS12 keystore from the repo secret MATRAKI_KEYSTORE_B64; the key itself is never committed.
    val keyProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun sig(prop: String, env: String): String? = keyProps.getProperty(prop) ?: System.getenv(env)
    val storePath = sig("storeFile", "MATRAKI_STORE_FILE")
    signingConfigs {
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = sig("storePassword", "MATRAKI_STORE_PASSWORD")
                keyAlias = sig("keyAlias", "MATRAKI_KEY_ALIAS")
                keyPassword = sig("keyPassword", "MATRAKI_KEY_PASSWORD")
                if (storePath.endsWith(".p12") || storePath.endsWith(".pfx")) storeType = "pkcs12"
                enableV1Signing = true; enableV2Signing = true; enableV3Signing = true
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true }
}
// v3.9 built-in Groq key (Whisper voice for everyone, no setup). Read from the gitignored secrets/groq.key in the
// project root; without that file the key is empty and the keyboard uses the phone's voice. The key is XOR-masked
// with a fresh random mask on every build into a generated Kotlin source (byte arrays only, never a string
// constant) and decoded only in memory at runtime.
val builtInKeyDir = layout.buildDirectory.dir("generated/source/builtinkey/main")
val genBuiltInKey = tasks.register("genBuiltInKey") {
    val keyFile = rootProject.file("secrets/groq.key")
    if (keyFile.exists()) inputs.file(keyFile)
    outputs.dir(builtInKeyDir)
    outputs.upToDateWhen { false }
    doLast {
        val raw = if (keyFile.exists()) keyFile.readText().trim().toByteArray(Charsets.UTF_8) else ByteArray(0)
        val mask = ByteArray(raw.size).also { SecureRandom().nextBytes(it) }
        val enc = ByteArray(raw.size) { (raw[it].toInt() xor mask[it].toInt()).toByte() }
        fun lit(b: ByteArray) = b.joinToString(",")
        val out = builtInKeyDir.get().file("com/sojib/matraki/BuiltInKey.kt").asFile
        out.parentFile.mkdirs()
        out.writeText("""
            |package com.sojib.matraki
            |// generated at build time; do not edit or commit
            |internal object BuiltInKey {
            |    private val a = byteArrayOf(${lit(enc)})
            |    private val b = byteArrayOf(${lit(mask)})
            |    val value: String by lazy { if (a.isEmpty()) "" else String(ByteArray(a.size) { (a[it].toInt() xor b[it].toInt()).toByte() }, Charsets.UTF_8) }
            |}
            |""".trimMargin())
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(genBuiltInKey) }
// v4.6: the offline-voice JNI library, cross-compiled with cargo-ndk (CI installs Rust, the Android targets and
// cargo-ndk; see .github/workflows/android-release.yml). MATRAKI_SKIP_ASR=1 builds without it (the app then falls
// back to the phone's recognizer).
val asrOut = layout.buildDirectory.dir("asr-jni")
val buildAsr = tasks.register<Exec>("buildAsr") {
    val asr = rootProject.file("asr")
    val skip = System.getenv("MATRAKI_SKIP_ASR") == "1"
    onlyIf { !skip }
    inputs.dir(asr.resolve("src")); inputs.file(asr.resolve("Cargo.toml")); inputs.file(asr.resolve("Cargo.lock"))
    inputs.dir(rootProject.file("third_party/tinyasr/src"))
    outputs.dir(asrOut)
    workingDir = asr
    commandLine("cargo", "ndk", "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64", "--platform", "24",
        "-o", asrOut.get().asFile.path, "build", "--release", "--lib", "--locked")
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(buildAsr) }
dependencies {
    // v4.1 «QR কোড»: QR codes of the typed text are generated on the phone (encoder only; no camera)
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    // v4.0: screenshots of the real views (ScreenshotTest, only with MATRAKI_SHOTS=1)
    testImplementation("org.robolectric:robolectric:4.11.1")
}
// v4.0: ScreenshotTest (Robolectric) only runs in CI's screenshot step (MATRAKI_SHOTS=1)
tasks.withType<Test>().configureEach {
    if (System.getenv("MATRAKI_SHOTS") != "1") exclude("**/ScreenshotTest*")
    else environment("MATRAKI_SHOTS", "1")
    maxHeapSize = "3g"
}
