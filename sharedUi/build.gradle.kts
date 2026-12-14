import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/* The Compose UI shared by the Android application. */
val cmp = libs.versions.compose.multiplatform.get()

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    android {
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
            api("org.jetbrains.compose.runtime:runtime:$cmp")
            api("org.jetbrains.compose.foundation:foundation:$cmp")
            api("org.jetbrains.compose.animation:animation:$cmp")
            api("org.jetbrains.compose.ui:ui:$cmp")
            api(libs.org-jetbrains-compose-material3-material3)
            api(libs.org-jetbrains-compose-material-material-icons-extended)
            api("org.jetbrains.compose.components:components-resources:$cmp")
            api(libs.org-jetbrains-androidx-lifecycle-lifecycle-runtime-compose)
            api(libs.io-coil-kt-coil3-coil-compose)
            api(libs.dev-chrisbanes-haze-haze)
            api(libs.dev-chrisbanes-haze-haze-materials)
            implementation(libs.org-jetbrains-kotlinx-kotlinx-coroutines-core-v1-9-0)
            implementation(libs.org-jetbrains-kotlinx-kotlinx-serialization-json-v1-7-3)
        }
        androidMain.dependencies {
            // The phone's own versions, so nothing here moves them.
            implementation(libs.androidx-activity-activity-compose)
            implementation(libs.androidx-core-core-ktx)
            implementation(libs.androidx-appcompat-appcompat)
            implementation(libs.androidx-palette-palette-ktx)
        }
    }
}


compose.resources {
    publicResClass = true
    packageOfResClass = "com.music.muse.sharedui.resources"
    generateResClass = always
}
