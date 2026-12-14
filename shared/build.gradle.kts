import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    android {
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
                compileOnly(libs.findLibrary("com-microsoft-onnxruntime-onnxruntime").get())
                // The network stack the lyrics providers and the YouTube Music
                // client run on, at the phone's versions — both applications
                // now call the same code, so they resolve the same libraries.
                api(libs.findLibrary("io-ktor-ktor-client-core").get())
                api(libs.findLibrary("io-ktor-ktor-client-okhttp").get())
                api(libs.findLibrary("io-ktor-ktor-client-websockets").get())
                api(libs.findLibrary("io-ktor-ktor-client-content-negotiation").get())
                api(libs.findLibrary("io-ktor-ktor-serialization-kotlinx-json").get())
                api(libs.findLibrary("org-jetbrains-kotlinx-kotlinx-serialization-json").get())
                api(libs.findLibrary("org-jetbrains-kotlinx-kotlinx-coroutines-core").get())
                api(libs.findLibrary("org-jsoup-jsoup").get())
                // YouTube stream resolution, as the phone does it: InnerTubeX's
                // client catalog and cipher tiers, NewPipe as the fallback. NewPipe
                // is compile-only because the phone ships a trimmed jar of it.
                api(libs.findLibrary("com-github-metrolistgroup-innertubex-innertubex").get())
                compileOnly(libs.findLibrary("com-github-teamnewpipe-newpipeextractor").get())
            }
        }
        androidMain.get().dependsOn(androidSharedMain)

        commonMain.dependencies {
            // Models in this module intentionally have no Android or Compose dependency.
            implementation(libs.findLibrary("org-jetbrains-kotlinx-kotlinx-serialization-json-v1-7-3").get())
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

