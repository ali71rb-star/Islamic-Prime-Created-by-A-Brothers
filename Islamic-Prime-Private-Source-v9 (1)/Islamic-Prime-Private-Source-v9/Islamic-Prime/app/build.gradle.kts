import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val vaultDir = layout.buildDirectory.dir("generated/vault-assets").get().asFile
val packAudio by tasks.registering(Exec::class) {
    val source = file("src/main/assets")
    val script = rootProject.file("pack-audio.py")
    inputs.dir(source)
    inputs.file(script)
    outputs.dir(vaultDir)
    doFirst { vaultDir.deleteRecursively() }
    commandLine("python3", script.absolutePath, source.absolutePath, vaultDir.absolutePath)
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(packAudio)
}
val clockKey: String? = System.getenv("CLOCK_KEYSTORE")
val clockPass: String? = System.getenv("CLOCK_STORE_PASS")
android {
    namespace = "com.abrothers.islamicprime"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.abrothers.islamicprime"
        minSdk = 29
        targetSdk = 37
        versionCode = 7
        versionName = "1.0"
    }
    sourceSets.getByName("main").assets.setSrcDirs(listOf(vaultDir))
    signingConfigs {
        create("release") {
            if (clockKey != null) {
                storeFile = file(clockKey)
                storePassword = clockPass
                keyAlias = "talkingclock"
                keyPassword = clockPass
                storeType = "pkcs12"
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles("proguard-rules.pro")
            if (clockKey != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
