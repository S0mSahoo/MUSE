// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    repositories {
        google()
    }
    dependencies {
        /*
         * Keep the D8/R8 toolchain compatible with Kotlin 2.4 metadata. AGP
         * 8.13.2 bundles R8 8.13.19 (Kotlin 2.3 support); Kotlin 2.4 requires
         * R8 9.1.29 or newer. The override also retains the fix for the older
         * debug-dex register-allocation failure documented below.
         *
         * Android's compatibility table:
         * https://developer.android.com/build/kotlin-support
         */
        classpath("com.android.tools:r8:9.1.31")
    }
}
/*
 * The Android app version, kept in one place. No "v" in the name — the in-app
 * updater reads it as a number; the "v" is the release tag's alone.
 */
extra["museVersionCode"] = 45
extra["museVersionName"] = "1.11.0"

/*
 * Bump this by hand before cutting each sideloaded test build ("beta2",
 * "beta3", ...) and blank it out before cutting the real release. Marks the
 * versionName above as a pre-release: AppUpdateChecker.isNewer() treats any
 * "-suffix" as older than a clean release of the same number, so testers
 * still get the update prompt once the matching tag is actually published.
 *
 * Applied to release builds as well as debug ones, and that is the whole
 * point of it. A sideloaded beta is a *release* build — signed with the real
 * key, installed over the real package — so leaving the marker off it is
 * exactly the case that strands a tester: their build calls itself 1.6.1,
 * the published 1.6.1 then matches it, isNewer() says no, and no prompt ever
 * comes. Blanking this line is the one step that turns a beta into a release,
 * so it is the one place to get right.
 */
extra["museBetaSuffix"] = ""

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("com.android.library") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.20" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20" apply false
    id("org.jetbrains.compose") version "1.10.3" apply false
}
