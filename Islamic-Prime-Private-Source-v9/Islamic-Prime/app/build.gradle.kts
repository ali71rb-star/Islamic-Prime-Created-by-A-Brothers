import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val vaultDir = layout.buildDirectory.dir("generated/vault-assets").get().asFile
val packAudio by tasks.registering {
    val source = file("src/main/assets")
    inputs.dir(source)
    outputs.dir(vaultDir)
    doLast {
        vaultDir.deleteRecursively()
        val sha = { b: ByteArray -> MessageDigest.getInstance("SHA-256").digest(b) }
        val key = SecretKeySpec(sha("Islamic Prime: A Brothers: audio vault v1".toByteArray()), "AES")
        val random = SecureRandom()
        source.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(source).invariantSeparatorsPath
            if (f.extension.lowercase() in setOf("mp3", "m4a", "ogg", "wav")) {
                val out = File(vaultDir, "vault/" + sha(rel.toByteArray()).joinToString("") { "%02x".format(it) })
                out.parentFile.mkdirs()
                val nonce = ByteArray(12).also { random.nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
                cipher.updateAAD(rel.toByteArray())
                out.writeBytes(nonce + cipher.doFinal(f.readBytes()))
            } else {
                val out = File(vaultDir, rel)
                out.parentFile.mkdirs()
                f.copyTo(out, overwrite = true)
            }
        }
    }
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(packAudio)
}
val keyFile: File = System.getenv("CLOCK_KEYSTORE")?.let { File(it) } ?: rootProject.file("signing/talking-clock-signing.p12")
val keyPass: String? = System.getenv("CLOCK_STORE_PASS") ?: rootProject.file("signing/keystore-password.txt").takeIf { it.isFile }?.readText()?.trim()
android {
    namespace = "com.abrothers.islamicprime"
    compileSdk = 34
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
            if (keyFile.isFile && keyPass != null) {
                storeFile = keyFile
                storePassword = keyPass
                keyAlias = "talkingclock"
                keyPassword = keyPass
                storeType = "pkcs12"
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles("proguard-rules.pro")
            if (keyFile.isFile && keyPass != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false }
    applicationVariants.all {
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName = "Islamic-Prime.apk"
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
