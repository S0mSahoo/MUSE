import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Signing details, kept out of the repository in `keystore.properties`
 * (see keystore.properties.example). Absent on a fresh checkout, in which case
 * the release build still runs and simply comes out unsigned rather than
 * failing — only whoever holds the key can produce a shippable APK.
 */
val signing = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
/*
 * Where Listen Together's party server lives. Not a credential — it is a public
 * URL, and every device in a party has to be pointed at the same one — but it is
 * deployment-specific rather than a property of the source, which is what puts
 * it here beside the others instead of in a constant.
 *
 * Empty is a supported state, not a broken build: the field below is only the
 * *default* the address box on the Listen Together screen starts with, and
 * anything typed there wins and persists. So a fresh checkout without this line
 * builds and runs, and simply asks for an address the first time somebody opens
 * the screen. See ListenTogether.DEFAULT_SERVER.
 */
val listenTogetherServer: String = (
    localProps.getProperty("LISTEN_TOGETHER_SERVER")
        ?: System.getenv("LISTEN_TOGETHER_SERVER")
        ?: ""
    ).trim().trimEnd('/')

// See the root build.gradle.kts for the shared version configuration.
val betaSuffix = rootProject.extra["museBetaSuffix"] as String

android {
    namespace = "com.music.muse"

    lint {
        baseline = file("lint-baseline.xml")
    }

    // AGP 9 disables these features by default; this app uses all three.
    buildFeatures {
        buildConfig = true
        resValues = true
        compose = true
    }
    // InnerTubeX's AAR requires compiling against 37; targetSdk (runtime behaviour) stays 36.
    compileSdk = 37

    // Automix's models stay in src/main/assets but are not packaged: the
    // app downloads them on first use, see AutomixModels. The rest is AGP's
    // default pattern, which setting this replaces.
    androidResources {
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!*.onnx"
    }

    defaultConfig {
        applicationId = "com.music.muse"
        // 26 keeps reach wide; real-time blur (RenderEffect) kicks in on API 31+,
        // Haze falls back to a translucent scrim below that.
        minSdk = 26
        targetSdk = 36
        versionCode = rootProject.extra["museVersionCode"] as Int
        versionName = rootProject.extra["museVersionName"] as String

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "LISTEN_TOGETHER_SERVER",
            "\"${listenTogetherServer.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        // Which release assets are this app's: the phone and TV APKs ship in
        // the same GitHub release, told apart by file name. See
        // AppUpdateChecker.apkAssetUrl.
        buildConfigField("String", "UPDATE_APK_PREFIX", "\"Muse-\"")
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // applicationId can only be overridden per flavor, not per build type, so a
    // dev/prod dimension exists purely to let both sit installed side by side
    // on the same device instead of the dev build overwriting the prod one.
    flavorDimensions += "env"
    productFlavors {
        create("dev") {
            dimension = "env"
            applicationId = "com.dev.muse"
            resValue("string", "app_name", "Muse Dev")
        }
        create("prod") {
            dimension = "env"
            // Matches defaultConfig — this is the package already shipped/installed.
        }
    }

    signingConfigs {
        // Both halves have to be there, not just the properties file: it *names*
        // the keystore rather than containing it, and both are gitignored
        // separately, so a checkout can easily end up with the one and not the
        // other. A signing config pointing at a keystore that is not on disk
        // fails the release build outright at validateSigningRelease — which is
        // exactly the failure the unsigned fallback above exists to avoid, so
        // the keystore has to be looked for rather than assumed.
        val store = signing.getProperty("storeFile")?.let { rootProject.file(it) }
        if (store != null && store.exists()) {
            create("release") {
                storeFile = store
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
        }
        release {
            // Carried here too — see [betaSuffix]. A sideloaded beta is a
            // release build, and it is the one that most needs the marker.
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
            /*
             * On for what it does to speed, not size. Compose is written to be
             * run through R8 — without it every composable keeps the debug-era
             * shape the compiler emits, and the whole UI runs measurably slower.
             *
             * Nothing is renamed (-dontobfuscate), and every library that reaches
             * for classes by name — Rhino running YouTube's player JavaScript,
             * NewPipe, InnerTubeX, QuickJS, SMBJ and BouncyCastle, ONNX's JNI,
             * protobuf-lite, Ktor — is kept whole: see proguard-rules.pro. What R8
             * is left to optimise is Compose, Media3, coroutines and our own
             * code, which is where the time goes. Checked on a device through the
             * `benchmark` build type below before it ships.
             */
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Null without a keystore to sign with: the build then produces
            // app-release-unsigned.apk instead of failing outright.
            signingConfig = signingConfigs.findByName("release")
        }
        /*
         * The release build, installable next to the dev and prod apps: same R8,
         * same non-debuggable runtime, signed with the debug key under its own
         * package so it never replaces either. For measuring startup the way
         * users get it and for checking that shrinking broke nothing — a debug
         * build is interpreted and verified at runtime and says little about
         * either. `./gradlew installDevBenchmark`.
         */
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            // SMBJ's BouncyCastle and jspecify both ship this descriptor.
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            // The three BouncyCastle jars (bcprov, bcutil, bcpkix) ship one licence between them.
            pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/LICENSE.txt", "META-INF/NOTICE.md")
            // BouncyCastle data nothing here reads (~1.2 MB): the Picnic
            // post-quantum signature tables and the certificate-path
            // reviewer's message bundles. SMBJ, libadb and the watch
            // installer only use digests, AES/GCM, HKDF and the X.509 builder.
            excludes += setOf(
                "org/bouncycastle/pqc/**",
                "org/bouncycastle/x509/CertPathReviewerMessages*.properties",
                "org/bouncycastle/pkix/CertPathReviewerMessages*.properties",
            )
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            // Unit tests run against a stub android.jar whose methods throw
            // rather than return. That is the right default for anything whose
            // behaviour depends on the framework, and wrong for android.util.Log
            // — which [TrackLog] calls on every decision the source layer makes,
            // so a test of that layer fails on the logging rather than on the
            // logic it was written to check.
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/*
 * NewPipeExtractor ships its own org.schabi.newpipe.extractor.utils.Utils, and
 * app/src/main/java carries a patched copy at the same package path (see that
 * file for why it exists). A debug build keeps project and library dex separate,
 * so the project copy simply wins at class-load time and the two coexist; a
 * release build merges every input into one dex set, where D8 rejects the
 * duplicate type outright ("Utils is defined multiple times"). So the library's
 * copy is stripped from its jar before it reaches dexing, leaving exactly one
 * definition of the class in the build.
 *
 * The artifact is resolved on its own and non-transitive purely to re-jar it;
 * the transitive dependencies it would otherwise have carried are declared by
 * hand in the dependencies block below, since dropping the module drops them too.
 */
val newPipeExtractorRaw: Configuration by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}
dependencies {
    newPipeExtractorRaw(libs.com.github.teamnewpipe.newpipeextractor)
}
val newPipeExtractorStripped = tasks.register<org.gradle.api.tasks.bundling.Jar>(
    "stripNewPipeExtractorUtils"
) {
    archiveFileName.set("NewPipeExtractor-v0.26.3-noutils.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stripped-libs"))
    from(provider { newPipeExtractorRaw.map { zipTree(it) } }) {
        // The class itself, plus any nested or synthetic siblings the upstream
        // compiler emitted alongside it, so nothing from the jar's Utils survives.
        exclude("org/schabi/newpipe/extractor/utils/Utils.class")
        exclude("org/schabi/newpipe/extractor/utils/Utils\$*.class")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":sharedUi"))

    // ---- Compose (Material 3) ----
    val composeBom = platform(libs.androidx.compose.compose.bom)
    implementation(composeBom)
    // Pinned above the BOM's 1.7.6: [IosOverscroll] uses OverscrollFactory,
    // which that version doesn't have. Newer foundation alongside the BOM's
    // older ui/material3 is a combination Compose supports deliberately —
    // foundation depends on ui, not the reverse — and this exact pairing was
    // already in effect (foundation was reaching 1.10.0 transitively through
    // the liquid-glass library before that dependency was removed).
    implementation(libs.androidx.compose.foundation.foundation)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.androidx.activity.activity.compose)
    implementation(libs.androidx.navigation.navigation.compose)
    implementation(libs.androidx.lifecycle.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.lifecycle.viewmodel.compose)
    // ProcessLifecycleOwner: whether the app is on screen, for the open-app count.
    implementation(libs.androidx.lifecycle.lifecycle.process)
    // The scheduled check behind "Keep playlists updated"; see PlaylistSync.
    implementation(libs.androidx.work.work.runtime.ktx)
    implementation(libs.androidx.core.core.ktx)
    implementation(libs.androidx.appcompat.appcompat)
    debugImplementation("androidx.compose.ui:ui-tooling")

    // ---- Media playback: Media3 / ExoPlayer ----
    implementation(libs.androidx.media3.media3.exoplayer)
    implementation(libs.androidx.media3.media3.session)
    implementation(libs.androidx.media3.media3.common)
    implementation(libs.androidx.media3.media3.datasource.okhttp)
    // The lyrics share's video: a canvas clip, blurred, with the card laid over it.
    implementation(libs.androidx.media3.media3.transformer)
    implementation(libs.androidx.media3.media3.effect)
    // Audio is progressive, but Apple serves its motion artwork as HLS — this
    // is what lets the animated sleeve play it. See CanvasArtworkPlayer.
    implementation(libs.androidx.media3.media3.exoplayer.hls)
    // Source modules hand back manifests rather than files, and which kind is
    // the backend's choice, not ours: the Tidal one served `.m3u8` until
    // September 2026 and `.mpd` after it, for the same track and the same
    // request. Without this artifact a DASH manifest is not merely unplayed —
    // DefaultMediaSourceFactory cannot build a source for it, falls back to
    // progressive, and the extractors try to sniff XML as audio
    // (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED). See withResolvedStreamType.
    implementation(libs.androidx.media3.media3.exoplayer.dash)
    // FFmpeg audio decoding for what the phone has no decoder of its own for:
    // ALAC on every phone, and AC-4, E-AC-3 / AC-3 (Dolby Atmos music),
    // TrueHD and DTS on phones without Dolby or DTS licensed in. Added as the
    // *last* audio renderer in silenceSkippingRenderers, so a platform decoder
    // still wins wherever one exists. No artifact: the extension's Java half is
    // vendored under app/src/main/java/androidx/media3/decoder/ffmpeg, and
    // libffmpegJNI.so under src/main/jniLibs is built from librempeg (the only
    // FFmpeg line with an AC-4 decoder) by native/ffmpeg/build.sh. It needs
    // media3-decoder, which media3-exoplayer already brings.
    implementation(libs.org.jetbrains.kotlinx.kotlinx.coroutines.guava)

    // ---- Images: Coil 3 + Palette (dominant colors for the mesh gradient) ----
    implementation(libs.io.coil.kt.coil3.coil.compose)
    implementation(libs.io.coil.kt.coil3.coil.network.okhttp)
    // Title logos are PNG, but artist signatures are usually SVG — without
    // this Coil can't decode them (see ArtistSignatureRepository).
    implementation(libs.io.coil.kt.coil3.coil.svg)
    // SF Symbols as Compose vectors, for the iOS-style settings and menus (as Convx uses).
    // Without its own dependencies: it asks for Compose 1.12, which needs a newer Android
    // Gradle plugin than this build, and the plain ImageVectors used here need nothing
    // the app's own Compose doesn't already have.
    implementation(libs.com.github.cosmictaserdev.creator.jetpack.sf.symbols.sfsymbols.android) {
        isTransitive = false
    }
    implementation(libs.androidx.palette.palette.ktx)

    // ---- Frosted glass / progressive blur (Telegram-style bars) ----
    implementation(libs.dev.chrisbanes.haze.haze)
    implementation(libs.dev.chrisbanes.haze.haze.materials)

    // ---- QR encoding, for the party invite ----
    // `core` only: the `android-core`/`zxing-android-embedded` artifacts bring
    // a camera scanner and an Activity with it, and nothing here reads a code —
    // a party is joined by tapping somebody else's link or typing six
    // characters. This produces the bit matrix; the drawing is ours, in
    // [com.music.muse.ui.components.QrCode], so the result is styled like
    // the rest of the app rather than a stock black-and-white bitmap.
    implementation(libs.com.google.zxing.core)

    // ---- Markdown rendering (release notes in the update dialog) ----
    // Pure Compose, not an AndroidView wrapper — needed so the text composes
    // correctly under the dialog's Haze blur.
    implementation(libs.com.halilibo.compose.richtext.richtext.ui.material3)
    implementation(libs.com.halilibo.compose.richtext.richtext.commonmark)

    // ---- Innertube (YouTube Music) client: Ktor + kotlinx.serialization ----
    // Ktor and serialization are held at InnerTubeX's versions (below) so the
    // upgrade it forces is explicit rather than resolved behind our backs.
    implementation(libs.io.ktor.ktor.client.core)
    implementation(libs.io.ktor.ktor.client.okhttp)
    implementation(libs.io.ktor.ktor.client.content.negotiation)
    implementation(libs.io.ktor.ktor.serialization.kotlinx.json)
    implementation(libs.org.jetbrains.kotlinx.kotlinx.serialization.json)

    // ---- Discord Rich Presence: the gateway is a WebSocket, so Ktor needs the plugin ----
    implementation(libs.io.ktor.ktor.client.websockets)

    // ---- YouTube stream extraction: live-benchmarked client catalog + cipher tiers ----
    implementation(libs.com.github.metrolistgroup.innertubex.innertubex.android)

    // ---- Stream resolution: NewPipe solves YouTube's signature + `n` throttling ----
    // Pinned to v0.26.3, not the newer v0.26.4: v0.26.4's player-JS parser fails with
    // "Could not parse deobfuscation function" on the current player build, which blocks
    // WEB_REMIX's ciphered formats entirely. v0.26.3 solves the same signatures cleanly
    // against the same player JS — confirmed side by side against PixelMusic-ref, which
    // pins v0.26.3 and doesn't hit the parse failure.
    //
    // Consumed as a stripped jar rather than as the module, so its own
    // Utils.class does not reach dexing. See newPipeExtractorStripped above; the
    // transitive dependencies the module would have brought are listed here
    // because dropping its artifact drops them too. If the version changes,
    // re-derive this list with
    //   ./gradlew :app:dependencies --configuration prodReleaseRuntimeClasspath
    implementation(files(newPipeExtractorStripped))
    implementation(libs.com.github.teamnewpipe.nanojson)
    implementation(libs.org.jsoup.jsoup)
    implementation(libs.com.google.code.findbugs.jsr305)
    implementation(libs.com.google.protobuf.protobuf.javalite)
    implementation(libs.org.mozilla.rhino)
    implementation(libs.org.mozilla.rhino.engine)

    // ---- Auth/session storage ----
    implementation(libs.androidx.security.security.crypto)

    // ---- JS module execution: QuickJS VM for style source plugins ----
    // Held at InnerTubeX's version; the same VM runs QuickJsExecutor's module sources.
    implementation(libs.io.github.dokar3.quickjs.kt.android)

    // ---- SMB file shares: pure-Java SMB2/3 client (listing + streaming) ----
    implementation(libs.com.hierynomus.smbj)

    // ---- Automix: on-device beat/downbeat model (Beat This!, MIT-licensed) ----
    // onnxruntime-android 1.28.0 with libonnxruntime.so rebuilt from the same
    // tag holding only the operators Automix's two models use: ~25 MB less per
    // ABI than the published AAR, which carries every operator plus the WebGPU,
    // NNAPI and XNNPACK providers. Its Java API and JNI library are the official
    // ones. Rebuilt by native/onnxruntime/build.sh; rerun it when a model changes.
    implementation(files("libs/onnxruntime-android-1.28.0-automix.aar"))

    // ---- Casting: Google Cast sender + the route discovery it sits on ----
    // The framework and the router only. media3-cast is left out on purpose:
    // its CastPlayer hands the receiver whatever URI a MediaItem carries, and
    // ours are `muse://` addresses that only the service's resolver can
    // turn into a real stream — see [com.music.muse.playback.cast.CastPlayback].
    implementation(libs.com.google.android.gms.play.services.cast.framework)
    implementation(libs.androidx.mediarouter.mediarouter)

    // ---- Google Drive backup: the device's own Google sign-in ----
    // See com.music.muse.data.backup.DriveAuth. Only the authorization
    // client: Drive itself is three REST calls over OkHttp, which is far
    // lighter than the google-api-services-drive client and its HTTP stack.
    implementation(libs.com.google.android.gms.play.services.auth)
    testImplementation(libs.junit.junit)
    // A real HTTP server for the addon tests. The addon protocol is entirely
    // "what does this app send, and what does it do with what comes back", and
    // a hand-rolled fake of the client would be a test of the fake. Pinned to
    // the OkHttp version already on the runtime classpath.
    testImplementation(libs.com.squareup.okhttp3.mockwebserver)
    testImplementation(libs.org.jetbrains.kotlinx.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.espresso.core)
}

/*
 * A debug APK lands on the device uncompiled — `dumpsys package dexopt` reports
 * it as run-from-apk — so every launch verifies the whole app's classes at
 * runtime before a line of our code runs. Measured on the BlueStacks box, that
 * was about two seconds of every cold start and most of why the dev build felt
 * so much slower than a release one. `verify` is the cheapest filter that
 * removes it (~15s once per install), and unlike `speed` it leaves the debug
 * build debuggable exactly as before.
 *
 * Runs after `installDevDebug` from the command line. Android Studio's Run
 * button deploys on its own and never reaches this task, so from there run
 * `./gradlew verifyDevInstall` after installing.
 */
val verifyDevInstall = tasks.register("verifyDevInstall") {
    group = "install"
    description = "Pre-verifies the installed dev build on every connected device."
    val adb = androidComponents.sdkComponents.adb
    doLast {
        val adbPath = adb.get().asFile.absolutePath
        val serials = ProcessBuilder(adbPath, "devices").start()
            .inputStream.bufferedReader().readLines()
            .drop(1)
            .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[1] == "device" }?.get(0) }
        serials.forEach { serial ->
            logger.lifecycle("verifyDevInstall: compiling com.dev.muse on $serial")
            ProcessBuilder(
                adbPath, "-s", serial, "shell", "cmd", "package", "compile",
                "-m", "verify", "-f", "com.dev.muse",
            ).inheritIO().start().waitFor()
        }
    }
}
tasks.matching { it.name == "installDevDebug" }.configureEach { finalizedBy(verifyDevInstall) }

/*
 * Compose Multiplatform's Android resource task emits more than the source
 * files: it also generates runtime metadata (.cvr) required by Res.string.
 * Those generated assets live in :sharedUi's copy*ComposeResourcesToAndroidAssets
 * output. Copy that complete output into the app variant; copying only
 * src/commonMain/composeResources omits the metadata and crashes at runtime.
 */
abstract class StageSharedUiComposeResources : org.gradle.api.DefaultTask() {
    @get:org.gradle.api.tasks.InputFiles
    @get:org.gradle.api.tasks.PathSensitive(org.gradle.api.tasks.PathSensitivity.RELATIVE)
    abstract val sourceFiles: org.gradle.api.file.ConfigurableFileCollection

    @get:org.gradle.api.tasks.OutputDirectory
    abstract val outputDirectory: org.gradle.api.file.DirectoryProperty

    @org.gradle.api.tasks.TaskAction
    fun stage() {
        val inputs = sourceFiles.files.filter { it.exists() }
        if (inputs.isEmpty()) {
            throw org.gradle.api.GradleException(
                "No generated Compose Android assets were found. " +
                    "Check the :sharedUi Compose resource generation tasks."
            )
        }
        val target = outputDirectory.get().asFile
        project.delete(target)
        project.copy {
            from(inputs)
            into(target)
        }
    }
}

val sharedUiComposeAssetsTasks = project(":sharedUi").tasks.matching {
    // The Compose plugin also registers Android source-set copy tasks whose
    // outputDirectory is intentionally unset when that source set has no
    // resources (for example copyAndroidMainComposeResourcesToAndroidAssets).
    // Depending on those tasks makes Gradle fail validation before staging.
    // Select only tasks that actually declare an output.
    it.name.endsWith("ComposeResourcesToAndroidAssets") &&
        it.outputs.files.files.isNotEmpty()
}
val stageSharedUiComposeResources = tasks.register<StageSharedUiComposeResources>(
    "stageSharedUiComposeResources"
) {
    dependsOn(sharedUiComposeAssetsTasks)
    sourceFiles.from(provider {
        sharedUiComposeAssetsTasks.flatMap { it.outputs.files.files }
    })
    outputDirectory.set(layout.buildDirectory.dir("generated/sharedUiComposeResources/assets"))
}


androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(
        stageSharedUiComposeResources,
        StageSharedUiComposeResources::outputDirectory,
    )
}
