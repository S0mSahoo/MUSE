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
            api(libs.findLibrary("org-jetbrains-compose-runtime-runtime").get())
            api(libs.findLibrary("org-jetbrains-compose-foundation-foundation").get())
            api(libs.findLibrary("org-jetbrains-compose-animation-animation").get())
            api(libs.findLibrary("org-jetbrains-compose-ui-ui").get())
            api(libs.findLibrary("org-jetbrains-compose-material3-material3").get())
            api(libs.findLibrary("org-jetbrains-compose-material-material-icons-extended").get())
            api(libs.findLibrary("org-jetbrains-compose-components-components-resources").get())
            api(libs.findLibrary("org-jetbrains-androidx-lifecycle-lifecycle-runtime-compose").get())
            api(libs.findLibrary("io-coil-kt-coil3-coil-compose").get())
            api(libs.findLibrary("dev-chrisbanes-haze-haze").get())
            api(libs.findLibrary("dev-chrisbanes-haze-haze-materials").get())
            implementation(libs.findLibrary("org-jetbrains-kotlinx-kotlinx-coroutines-core-v1-9-0").get())
            implementation(libs.findLibrary("org-jetbrains-kotlinx-kotlinx-serialization-json-v1-7-3").get())
        }
        androidMain.dependencies {
            // The phone's own versions, so nothing here moves them.
            implementation(libs.findLibrary("androidx-activity-activity-compose").get())
            implementation(libs.findLibrary("androidx-core-core-ktx").get())
            implementation(libs.findLibrary("androidx-appcompat-appcompat").get())
            implementation(libs.findLibrary("androidx-palette-palette-ktx").get())
        }
    }
}


compose.resources {
    publicResClass = true
    packageOfResClass = "com.music.muse.sharedui.resources"
    generateResClass = always
}
