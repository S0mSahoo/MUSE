import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    android {
        // The shared module has commonTest model, playlist, server-clock and
        // playback-policy tests. Attach them to a JVM host-test compilation.
        withHostTest {}
        namespace = "com.music.muse.shared"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val androidSharedMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                // Compile-only: the two applications supply the runtime artifact themselves.
                compileOnly(libs.com.microsoft.onnxruntime.onnxruntime)
                // The network stack the lyrics providers and the YouTube Music
                // client run on, at the phone's versions — both applications
                // now call the same code, so they resolve the same libraries.
                api(libs.io.ktor.ktor.client.core)
                api(libs.io.ktor.ktor.client.okhttp)
                api(libs.io.ktor.ktor.client.websockets)
                api(libs.io.ktor.ktor.client.content.negotiation)
                api(libs.io.ktor.ktor.serialization.kotlinx.json)
                api(libs.org.jetbrains.kotlinx.kotlinx.serialization.json)
                api(libs.org.jetbrains.kotlinx.kotlinx.coroutines.core)
                api(libs.org.jsoup.jsoup)
                // YouTube stream resolution, as the phone does it: InnerTubeX's
                // client catalog and cipher tiers, NewPipe as the fallback. NewPipe
                // is compile-only because the phone ships a trimmed jar of it.
                api(libs.com.github.metrolistgroup.innertubex.innertubex)
                compileOnly(libs.com.github.teamnewpipe.newpipeextractor)
            }
        }
        androidMain.get().dependsOn(androidSharedMain)

        commonMain.dependencies {
            // Models in this module intentionally have no Android or Compose dependency.
            implementation(libs.kotlinx.serialization.json.legacy)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

