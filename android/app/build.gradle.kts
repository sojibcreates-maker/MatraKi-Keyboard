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
        versionCode = 34
        versionName = "3.21"
    }
    // Release signing: values come from a gitignored keystore.properties file
    // (storeFile, storePassword, keyAlias, keyPassword) or environment variables
    // MATRAKI_STORE_FILE, MATRAKI_STORE_PASSWORD, MATRAKI_KEY_ALIAS, MATRAKI_KEY_PASSWORD.
    // Without them, the release build is left unsigned.
    val keyProps = java.util.Properties().apply {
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
    testOptions { unitTests.isReturnDefaultValues = true }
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
dependencies {
    testImplementation("junit:junit:4.13.2")
}
