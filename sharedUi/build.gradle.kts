import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/* The Compose UI shared by the Android application. */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        // Keep the KMP commonTest source set attached to a host compilation.
        withHostTest {}
        namespace = "com.music.muse.sharedui"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        val androidSharedMain by creating {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(androidSharedMain)

        commonMain.dependencies {
            api(project(":shared"))
            api(libs.org.jetbrains.compose.runtime.runtime)
            api(libs.org.jetbrains.compose.foundation.foundation)
            api(libs.org.jetbrains.compose.animation.animation)
            api(libs.org.jetbrains.compose.ui.ui)
            api(libs.org.jetbrains.compose.material3.material3)
            api(libs.org.jetbrains.compose.material.material.icons.extended)
            api(libs.org.jetbrains.compose.components.components.resources)
            api(libs.org.jetbrains.androidx.lifecycle.lifecycle.runtime.compose)
            api(libs.io.coil.kt.coil3.coil.compose)
            api(libs.dev.chrisbanes.haze.haze)
            api(libs.dev.chrisbanes.haze.haze.materials)
            implementation(libs.kotlinx.coroutines.core.legacy)
            implementation(libs.kotlinx.serialization.json.legacy)
        }
        androidMain.dependencies {
            // The phone's own versions, so nothing here moves them.
            implementation(libs.androidx.activity.activity.compose)
            implementation(libs.androidx.core.core.ktx)
            implementation(libs.androidx.appcompat.appcompat)
            implementation(libs.androidx.palette.palette.ktx)
        }
    }
}


compose.resources {
    publicResClass = true
    packageOfResClass = "com.music.muse.sharedui.resources"
    generateResClass = always
}
