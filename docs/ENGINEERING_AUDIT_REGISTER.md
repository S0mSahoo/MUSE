# MUSE Engineering Audit Register

**Last updated:** 2026-12-17  
**Scope:** Ten-phase repository engineering initiative. This register records known findings, their evidence, dependencies, tests, and current status. Update it after every merged PR; add newly discovered small issues without duplicating an existing record.

## Status and sequencing rules

- **Pending** — identified, not yet implemented.
- **In progress** — implementation or CI validation is underway.
- **Fixed** — implementation is merged and its required automated checks passed.
- **Verified** — final verification within the approved software and automated-validation scope is complete.
- Physical-device verification is excluded from the approved programme completion criteria. Android unit/emulator tests, native tests, server tests, static analysis, and CI remain in scope. Hardware-specific behaviours (including USB DAC negotiation, Bluetooth routing, device-specific output behavior, and thermal/battery characteristics) are not claimed as verified. A **Fixed** entry means implementation and required automated checks are complete within this scope.
- **Phase 1 (release/update infrastructure) is explicitly deferred to the very end.** Do not start it early. Do not add an unsigned production APK build step; inspect signed-release logs instead.

## Audit entries

### AUD-001 — In-app updater has no release endpoint

- **Priority:** P1
- **Category:** Phase 1 — Release/update
- **Exact file / location:** `app/src/main/java/com/music/muse/data/AppUpdateChecker.kt`, `LATEST_RELEASE_URL` and the early return in `checkForUpdate()` (around lines 56–79).
- **Problem:** `LATEST_RELEASE_URL` is blank, so the update checker exits before checking GitHub Releases.
- **Evidence:** The current source has `LATEST_RELEASE_URL = ""`; `checkForUpdate()` returns when it is blank.
- **Impact:** Users cannot discover or install a published update through the in-app updater.
- **Proposed solution:** At the final Phase 1 pass, point the checker at the canonical latest-release API and verify ABI-specific selection, universal fallback, SHA-256/size verification, package identity, version ordering, and installer handoff.
- **Risk:** Incorrect asset naming or update metadata can make valid releases invisible or select an incompatible APK.
- **Dependencies:** Phase 1 is deferred until Phases 2–10 are complete; depends on the final signed-release asset contract.
- **Tests:** Existing `AppUpdateChecker` version/asset-selection unit tests; add end-to-end release metadata and installer compatibility coverage during Phase 1.
- **Status:** Pending

### AUD-002 — Signed APKs are not published as GitHub Release assets

- **Priority:** P1
- **Category:** Phase 1 — Release/update
- **Exact file / location:** `.github/workflows/android.yml`, `Build Signed Prod Release APK` and `Upload APK Artifact` (around lines 64–71).
- **Problem:** The workflow builds signed production APKs but uploads them as a workflow artifact; it does not publish ABI APKs and a universal APK as GitHub Release assets with checksums.
- **Evidence:** The workflow ends with `actions/upload-artifact@v4` and the `muse-prod-release-signed` artifact.
- **Impact:** The updater has no release assets to discover, and users lack a stable release-download/checksum contract.
- **Proposed solution:** In the final Phase 1 pass, publish signed ABI-specific and universal APK assets with the expected `Muse-` naming and SHA-256 metadata; verify upgrade/install compatibility.
- **Risk:** Incorrect signing, naming, or ABI selection can prevent installation or break upgrades.
- **Dependencies:** AUD-001; valid release-signing material; Phase 1 remains deferred.
- **Tests:** Release workflow validation, asset-manifest tests, checksum verification, and signed APK install/upgrade checks.
- **Status:** Pending

### AUD-003 — Release signing workflow currently fails validation

- **Priority:** P1
- **Category:** Phase 1 — Release/update
- **Exact file / location:** `.github/workflows/android.yml`, `Validate release signing material` (around lines 35–59).
- **Problem:** The current release workflow run failed during signing-material validation.
- **Evidence:** The latest main-branch Android Release APK run `49462364292` (run 208, commit `fe0fcb4deb`) failed at `Validate release signing material`; the signed APK build and artifact upload were skipped. No signing secrets were changed. The workflow's validation step failed before Gradle packaging.
- **Impact:** A signed production APK cannot currently be produced by that workflow run.
- **Proposed solution:** At the final Phase 1 pass, inspect the failed step logs and validate the configured signing inputs. Do not expose, print, or replace signing secrets, and do not add an unsigned production build as a workaround.
- **Risk:** Mishandling signing material can compromise release identity or block future updates.
- **Dependencies:** AUD-001 and AUD-002; explicitly deferred to the end of the programme.
- **Tests:** Re-run the signed release workflow after correcting the underlying configuration; verify the APK signature and package identity.
- **Status:** Pending; latest completed release run 208 failed at `Validate release signing material`. Phase 1 remains deferred to the very end; signing secrets were not modified and no unsigned production build was introduced.

### AUD-004 — LoopMix splice diagnostics used an expensive lag scan

- **Priority:** P2
- **Category:** Phase 2 — Native audio / LoopMix
- **Exact file / location:** `app/src/main/java/com/music/muse/playback/loopmix/LoopMixPort.kt`, `spliceLag()`.
- **Problem:** The diagnostic splice-correlation path used a nested sample/lag scan.
- **Evidence:** PR #74 replaced the scan with the existing FFT-backed correlation engine and added a focused correlation test.
- **Impact:** The previous diagnostic path performed unnecessary work on a real-time-adjacent audio path.
- **Proposed solution:** Implemented with the FFT correlation engine; retain the normalized-correlation and silence/bounds regression coverage.
- **Risk:** Correlation changes can alter diagnostic alignment results if normalization or lag bounds regress.
- **Dependencies:** Existing `VersionAudioAligner` correlation implementation.
- **Tests:** `LoopMixPortSpliceCorrelationTest`; native LoopMix tests in CI.
- **Status:** Fixed

### AUD-005 — LoopMix JNI/native lifecycle needed stronger ownership and concurrency protection

- **Priority:** P1
- **Category:** Phase 2 — Native audio / LoopMix
- **Exact file / location:** `app/src/main/cpp/jni/loopmix_jni.cpp`, `native/loopmix/loop_mix_renderer.cpp`, `native/loopmix/loop_mix_renderer.h`.
- **Problem:** JNI staging, array pinning, exception translation, and renderer lifecycle/concurrent close paths needed hardening.
- **Evidence:** PR #78 preallocated native staging, bounded JNI array pinning to the copy, translated native exceptions, and added lifecycle/concurrency tests.
- **Impact:** Unbounded JNI pinning or unsafe teardown can stall the runtime or cause native crashes.
- **Proposed solution:** Implemented; retain the bounded-copy and concurrent render/disarm/release/close invariants.
- **Risk:** Native regressions may be device/ABI-specific despite host/native CI passing.
- **Dependencies:** Final device validation pass; do not perform device testing early.
- **Tests:** `LoopMixRendererLifecycleTest`; `native/loopmix/tests/loop_mix_renderer_test.cpp`; native LoopMix CI.
- **Status:** Fixed

### AUD-006 — Credential storage fallback and backup/restore policy needed fail-closed behavior

- **Priority:** P1
- **Category:** Phase 3 — Security / credentials
- **Exact file / location:** `app/src/main/java/com/music/muse/auth/AuthStore.kt`, `app/src/main/java/com/music/muse/auth/EncryptedPrefs.kt`, `app/src/main/java/com/music/muse/data/listentogether/ListenTogether.kt`, `app/src/main/java/com/music/muse/data/settings/AppSettings.kt`.
- **Problem:** Keystore failure, credential migration, backup/device-transfer exclusions, and recovery behavior required explicit fail-closed handling.
- **Evidence:** PR #81 removed disk-backed plaintext fallback when Keystore is unavailable, retained memory-only usability, added transactional migration/readback verification, and aligned backup/device-transfer exclusions.
- **Impact:** A weak fallback could persist secrets in plaintext or lose credentials during migration/recovery.
- **Proposed solution:** Implemented; retain memory-only fallback and transactional migration guarantees.
- **Risk:** Keystore and restore behavior can vary by Android version/device; final device/upgrade validation remains required.
- **Dependencies:** Final device validation pass.
- **Tests:** `EncryptedPrefsRecoveryTest`; `CredentialBackupPolicyTest`.
- **Status:** Fixed

### AUD-007 — Playback lifecycle, cancellation, queue ownership, and output recovery needed hardening

- **Priority:** P1
- **Category:** Phase 4 — Playback reliability
- **Exact file / location:** `app/src/main/java/com/music/muse/playback/PlaybackService.kt`, `CrossfadeController.kt`, `DirectSourceGate.kt`, `DirectSourceWindow.kt`, `PlaybackRecoveryState.kt`, and `AudioCache.kt`.
- **Problem:** Playback ownership and cancellation boundaries, stale prefetch invalidation, recovery single-flight behavior, output-engine rebuild/rollback, and teardown needed coordinated protection.
- **Evidence:** PR #83 merged the lifecycle/reliability hardening and added `docs/PLAYBACK_ARCHITECTURE.md`.
- **Impact:** Stale work, duplicate recovery, or unsafe player replacement can cause playback stalls, glitches, or resource leaks.
- **Proposed solution:** Implementation merged; preserve ownership/cancellation contracts and recovery generation checks.
- **Risk:** Route changes, focus interruptions, Bluetooth/USB switching, and service recreation still require physical-device verification.
- **Dependencies:** Device validation is deferred to the final pass, as requested.
- **Tests:** `DirectSourceWindowTest`; `PlaybackRecoveryStateTest`; Android unit tests and instrumented-test compilation.
- **Status:** Fixed

### AUD-008 — Module network requests lacked a whole-call deadline

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `app/src/main/java/com/music/muse/data/sources/module/ModuleSandboxPolicy.kt` and `QuickJsExecutor.kt`, module fetch client configuration.
- **Problem:** Per-read timeouts alone allow a server to keep a response alive by trickling bytes.
- **Evidence:** PR #84 added a 45-second whole-call deadline and explicit connect/read/write bounds for module fetches.
- **Impact:** A remote module could occupy a bounded QuickJS engine indefinitely.
- **Proposed solution:** Implemented with a dedicated module fetch deadline.
- **Risk:** Too-short deadlines could reject legitimate large/slow module downloads; the 2 MiB module bound remains in force.
- **Dependencies:** Module sandbox byte/redirect limits.
- **Tests:** `ModuleSandboxPolicyTest`; Android unit tests.
- **Status:** Fixed

### AUD-009 — QuickJS pool retirement could close an interpreter in active use

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `app/src/main/java/com/music/muse/data/sources/module/QuickJsExecutor.kt`, pool retirement, unload, LRU eviction, and fetch binding.
- **Problem:** Pool retirement needed to distinguish idle engines from checked-out engines and wake waiters; module `fetch` needed coroutine cancellation.
- **Evidence:** PR #85 added retirement-safe engine disposal, free-channel closure, and cancellation-aware fetch.
- **Impact:** Unsafe close can race native-backed JavaScript execution; uncancelled fetch can retain a VM until timeout.
- **Proposed solution:** Implemented; retain serialized retirement/release and cancellation propagation.
- **Risk:** Native QuickJS lifecycle issues can evade JVM-only tests.
- **Dependencies:** Module sandbox limits; final device validation.
- **Tests:** Android unit suite, instrumented-test compilation, development APK build.
- **Status:** Fixed

### AUD-010 — Downloads and addon fan-out could starve playback request slots

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `shared/src/androidSharedMain/kotlin/com/music/muse/data/Http.kt`, `app/src/main/java/com/music/muse/download/Downloader.kt`, `app/src/main/java/com/music/muse/data/sources/addon/AddonClient.kt`.
- **Problem:** Download and addon requests shared playback's dispatcher capacity; addon latency was not observable.
- **Evidence:** PR #86 added a bounded download dispatcher and a separate addon dispatcher while retaining shared DNS/connection pooling; addon calls now log redacted endpoint latency.
- **Impact:** Large downloads or addon fan-out could delay playback and source resolution.
- **Proposed solution:** Implemented with isolated dispatchers and shared connection pooling.
- **Risk:** Dispatcher limits that are too low can reduce download/addon throughput; validate contention in the final device pass.
- **Dependencies:** Transport credential isolation; final device validation.
- **Tests:** `AddonTransportAuthTest`; Android unit tests.
- **Status:** Fixed

### AUD-011 — WebDAV calls did not consistently propagate coroutine cancellation

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `app/src/main/java/com/music/muse/data/webdav/WebDavClient.kt`.
- **Problem:** Synchronous OkHttp calls inside suspend operations could continue after their owner was cancelled; `runCatching` could turn cancellation into an ordinary failure.
- **Evidence:** PR #87 moved calls to the cancellation-aware response bridge and explicitly rethrows `CancellationException`.
- **Impact:** Cancelled WebDAV work could keep sockets/IO workers occupied and continue after the user leaves the operation.
- **Proposed solution:** Implemented; preserve cancellation through all result wrappers.
- **Risk:** Server-specific PROPFIND/PUT behavior still needs interoperability coverage.
- **Dependencies:** Existing WebDAV authentication and request policy.
- **Tests:** `WebDavTest`; Android unit tests.
- **Status:** Fixed

### AUD-012 — Stream probes and NewPipe fallback calls were not promptly cancellable

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `shared/src/androidSharedMain/kotlin/com/music/muse/data/OkHttpCancellation.kt` and `shared/src/androidSharedMain/kotlin/com/music/muse/data/innertube/StreamResolver.kt`.
- **Problem:** Blocking probe/NewPipe requests were bounded by timeouts but were not tied to the owning coroutine; cancellation could leave resolver work running.
- **Evidence:** PR #88 added a cancellation-aware response bridge, a scoped registry for blocking NewPipe calls, late-registration race handling, and cancellation propagation from stream probes.
- **Impact:** Stale resolver work can occupy IO workers and delay queue/read-ahead work.
- **Proposed solution:** Implemented with per-operation call scopes; unrelated requests are not cancelled.
- **Risk:** The NewPipe integration relies on its synchronous Downloader executing on the scoped calling thread; retain the call-scope regression tests.
- **Dependencies:** Stream resolver coalescing and service lifecycle cancellation.
- **Tests:** `CancellableManifestRequestTest`; Android unit tests and instrumented-test compilation.
- **Status:** Fixed

### AUD-013 — Module index/script downloads shared the transport dispatcher and swallowed cancellation

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `shared/src/androidSharedMain/kotlin/com/music/muse/data/Http.kt` and `app/src/main/java/com/music/muse/data/sources/module/ModuleManager.kt`.
- **Problem:** Module index and script downloads used synchronous calls inside suspend functions and shared playback's dispatcher; `runCatching` could swallow cancellation.
- **Evidence:** PR #89 added a dedicated module dispatcher and whole-call timeout, used cancellation-aware response handling, and rethrew cancellation.
- **Impact:** Module catalogue work could occupy playback capacity or outlive its owner.
- **Proposed solution:** Implemented with an eight-request/four-per-host module dispatcher and a 45-second call deadline.
- **Risk:** The deadline must remain aligned with module size and sandbox limits.
- **Dependencies:** Module sandbox policy and shared transport pool.
- **Tests:** `ModuleManagerCancellationTest`; `AddonTransportAuthTest`.
- **Status:** Fixed

### AUD-019 — Module/source lookups need single-flight sharing and bounded result caching

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `app/src/main/java/com/music/muse/data/sources/module/SharedCalls.kt`, `get()` / `prune()`; `shared/src/androidSharedMain/kotlin/com/music/muse/data/innertube/StreamResolver.kt`, `coalescedResolve()`.
- **Problem:** Concurrent callers and repeated queue/source passes can ask for the same module search, stream URL, or video resolution more than once.
- **Evidence:** `SharedCalls` shares in-flight Deferred work, retains successful/empty results for the configured TTL, removes failures, and bounds/prunes its map; StreamResolver coalesces in-flight resolution by video ID.
- **Impact:** Duplicate requests waste bandwidth, increase provider load, and can delay source selection.
- **Proposed solution:** Implemented with per-key single-flight work, bounded TTL caches, failure eviction, and resolver coalescing.
- **Risk:** TTLs that are too long can serve stale source data; running work must not be evicted or detached.
- **Dependencies:** Resolver scope lifetime, module cache invalidation, and source-specific TTL policy.
- **Tests:** `SharedCallsTest`; StreamResolver coalescing/reliability tests.
- **Status:** Fixed

### AUD-014 — Canvas provider traffic shared playback capacity and cached misses indefinitely

- **Priority:** P2
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `shared/src/androidSharedMain/kotlin/com/music/muse/data/Http.kt`, `app/src/main/java/com/music/muse/data/canvas/CanvasHttp.kt`, `CanvasRepository.kt`, `SpotifyCanvas.kt`, `SpotifyToken.kt`, and `SpotifyCanvasQuery.kt`.
- **Problem:** Optional artwork/token requests used shared request capacity without a whole-call deadline; negative Canvas results could remain cached until LRU eviction; Spotify request paths needed cancellation propagation.
- **Evidence:** PR #90 adds a dedicated Canvas dispatcher and 20-second whole-call deadline, 10-minute negative/6-hour positive cache TTLs, and cancellation-aware Spotify search/token/query-hash paths.
- **Impact:** Slow artwork providers can compete with playback; stale misses can hide newly published artwork; cancelled Spotify lookups can be incorrectly cached.
- **Proposed solution:** Dedicated unauthenticated Canvas transport, explicit cache expiry, and cancellation-aware Spotify paths.
- **Risk:** Provider-specific rate limits and token behavior need regression coverage; the legacy synchronous Canvas helper paths should remain bounded and not be reintroduced into new suspend code.
- **Dependencies:** PR #88 and #89 are merged; PR #90 CI must pass.
- **Tests:** `CanvasRepositoryCacheTest`; `SpotifyCanvasQueryTest`; `AddonTransportAuthTest`.
- **Status:** Fixed

### AUD-015 — Apple Music, Tidal, and Community Canvas requests were still synchronous

- **Priority:** P2
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `app/src/main/java/com/music/muse/data/canvas/AppleMusicCanvas.kt`, `TidalCanvas.kt`, `CommunityCanvas.kt`, `CanvasRepository.kt`, and `CanvasHttp.kt`.
- **Problem:** These providers still used synchronous GETs; cancellation of the owning lookup could leave requests running until the transport deadline. Apple token refresh and Community manifest refresh also needed coroutine-safe serialization.
- **Evidence:** PR #91 converts provider methods and HTTP helpers to suspend/cancellable calls, replaces JVM monitor locking across network suspension with coroutine Mutexes, and preserves cancellation through CanvasRepository fallbacks.
- **Impact:** Optional artwork work can outlive the caller and delay other provider lookups.
- **Proposed solution:** Implemented in PR #91; retain the suspend/cancellation contract and coroutine-safe refresh serialization.
- **Risk:** Provider API changes can affect matching/fallback order; keep existing provider matching tests.
- **Dependencies:** PRs #90 and #91 merged; final device validation remains deferred.
- **Tests:** Existing `CanvasSourceCancellationTest`, Community/Tidal provider tests, and Android unit suite; PR #91 CI passed.
- **Status:** Fixed

### AUD-020 — WebDAV control-plane requests need their own dispatcher and whole-call deadline

- **Priority:** P2
- **Category:** Phase 5 — Network/source integrations
- **Exact file / location:** `shared/src/androidSharedMain/kotlin/com/music/muse/data/Http.kt` and `app/src/main/java/com/music/muse/data/webdav/WebDavClient.kt`.
- **Problem:** WebDAV cancellation was propagated, but protocol requests still used the general authenticated client/dispatcher without a whole-call deadline; a slow/trickling server could retain request capacity for too long.
- **Evidence:** PR #93 adds a dedicated authenticated WebDAV client with an 8-request/4-per-host dispatcher, 60-second write timeout, and five-minute whole-call deadline while leaving ExoPlayer's media client unchanged.
- **Impact:** Long WebDAV operations could compete with media requests or remain active indefinitely.
- **Proposed solution:** Implemented in PR #93; retain shared connection pooling and the WebDAV-only authentication interceptor.
- **Risk:** A five-minute deadline may be too short for unusually large uploads; validate against realistic WebDAV payloads and keep upload cancellation working.
- **Dependencies:** PRs #87 and #93 merged; final device validation remains deferred.
- **Tests:** `AddonTransportAuthTest`; `WebDavTest`.
- **Status:** Fixed

### AUD-016 — Listen Together deployment blueprint still references BitChord paths/names

- **Priority:** P2
- **Category:** Phase 7 — Listen Together server
- **Exact file / location:** `server/render.yaml`, root-directory comment and `rootDir: backend` (around lines 1–20).
- **Problem:** The duplicate Render blueprint named the old BitChord service and pointed at a nonexistent `backend` directory rather than the current MUSE server layout.
- **Evidence:** The root `render.yaml` already defines the canonical MUSE Docker deployment; the nested blueprint used stale BitChord names and Go build commands.
- **Impact:** Competing deployment definitions could direct operators to a broken or unrelated service.
- **Proposed solution:** Removed the obsolete nested blueprint and made the repository-root `render.yaml` the single deployment source of truth.
- **Risk:** Operators using the retired nested blueprint must switch to the root blueprint; the active Render service is not modified by this repository change.
- **Dependencies:** Confirmed root Dockerfile, server module path, Render health endpoint, and single-instance in-memory state model.
- **Tests:** CI builds and starts the Docker image, then probes `/healthz`; Go vet, race tests, and build remain required.
- **Status:** Fixed


### AUD-032 — Legacy VM deployment scripts still deploy the upstream BitChord service

- **Priority:** P1
- **Category:** Phase 7 — Listen Together server
- **Exact file / location:** `server/deploy/`, including the deploy hook, systemd unit, setup script, and proxy configuration.
- **Problem:** The retained VM scripts clone the upstream BitChord repository, build its old `backend` directory, and install BitChord-named services and domains. They are not a deployment path for MUSE.
- **Evidence:** The deploy hook fetched `kushagrasinghx/BitChord`; the setup script invoked `$SRC/backend/deploy/setup.sh` and installed `bitchord-jam.service`.
- **Impact:** An operator following these scripts could deploy or restart an unrelated upstream service instead of MUSE.
- **Proposed solution:** Removed the obsolete VM deployment scripts. The documented root Render blueprint is the supported deployment definition; do not silently retarget the old privileged host installer.
- **Risk:** Anyone still operating the legacy BitChord VM must retain its own copy of those scripts outside this MUSE repository before migrating; no remote host or running service was changed.
- **Dependencies:** Root Dockerfile and Render blueprint.
- **Tests:** Repository tree review and container build/health smoke test in CI.
- **Status:** Fixed

### AUD-033 — WebSocket deployment documentation advertised the wrong subprotocol

- **Priority:** P2
- **Category:** Phase 7 — Listen Together server
- **Exact file / location:** `server/README.md`, browser WebSocket token handshake section.
- **Problem:** The README instructed browser clients to offer `bitchord.v1` and `bitchord.token.<token>`, while the MUSE server accepts and returns `muse.v1` and `muse.token.<token>`.
- **Evidence:** The constants in `server/main.go` use the MUSE protocol names.
- **Impact:** A browser client implemented from the server README could fail to authenticate or negotiate the expected subprotocol.
- **Proposed solution:** Corrected the documented subprotocol and aligned deployment guidance with the root Render blueprint.
- **Risk:** Existing browser clients must already use the MUSE constants; this documentation change does not alter the wire protocol.
- **Dependencies:** Current server constants in `server/main.go`.
- **Tests:** README/source comparison and server CI.
- **Status:** Fixed

### AUD-034 — Runtime container used an end-of-support Alpine base and ran as root

- **Priority:** P1
- **Category:** Phase 7 — Listen Together server
- **Exact file / location:** Repository-root `Dockerfile`, final runtime stage.
- **Problem:** The runtime stage used Alpine 3.20, whose security support ended on 2026-04-01, and did not switch away from the container's default root user.
- **Evidence:** The current Dockerfile selected `alpine:3.20` and had no `USER` directive.
- **Impact:** The deployed server image missed ongoing base-image security updates and had unnecessary container privileges.
- **Proposed solution:** Move the runtime to supported Alpine 3.24, create a dedicated unprivileged user, and run the server as UID/GID 10001.
- **Risk:** The server currently needs no writable application directory; validate the actual container startup and health endpoint in CI.
- **Dependencies:** Docker runtime and existing statically linked Go binary.
- **Tests:** Docker build and container `/healthz` smoke test in CI; Alpine lifecycle checked against the official release table.
- **Status:** Fixed


### AUD-035 — Render blueprint did not expose the browser Origin allowlist

- **Priority:** P2
- **Category:** Phase 7 — Listen Together server
- **Exact file / location:** Repository-root `render.yaml`, `JAM_ALLOWED_ORIGINS` environment variable.
- **Problem:** The server rejects browser WebSocket and presence requests unless their exact Origin is allowlisted, but the Render blueprint did not expose that operator-specific setting.
- **Evidence:** `config.IsAllowedOrigin` defaults to an empty allowlist; `server/README.md` documents the requirement, while the root Render blueprint omitted the variable.
- **Impact:** A browser player deployed against the Render service would be rejected until the allowlist was configured manually.
- **Proposed solution:** Expose `JAM_ALLOWED_ORIGINS` as an unsynced, operator-managed Render environment variable and document that exact browser origins must be supplied; native clients require no Origin entry.
- **Risk:** The correct browser origin is deployment-specific and must not be guessed or replaced with a wildcard.
- **Dependencies:** Actual browser-player public origin, if one is deployed.
- **Tests:** Render blueprint review and existing exact-origin server tests; operator must set the real origin before enabling browser clients.
- **Status:** Fixed

### AUD-017 — CI does not yet include a dedicated Android lint/static-analysis gate

- **Priority:** P2
- **Category:** Phase 9 — Testing / CI
- **Exact file / location:** `.github/workflows/check.yml`, Android job.
- **Problem:** CI previously ran Android unit tests, instrumented-test compilation, and a development APK build, but did not run Android lint.
- **Evidence:** The Phase 9 CI update adds `./gradlew :app:lintDevDebug` as a required Android job step.
- **Impact:** Manifest, resource, API-usage, and other Android-specific issues can now be caught during pull-request validation rather than after merge.
- **Proposed solution:** Run the focused app-variant lint task in the normal Check workflow. Keep existing warnings visible without converting the entire legacy warning backlog into errors; do not add redundant analyzers or an unsigned production APK build.
- **Risk:** Lint runtime adds work to CI; the focused variant task shares Gradle configuration/cache with the other Android checks.
- **Dependencies:** Android Gradle Plugin lint task for the devDebug variant.
- **Tests:** `./gradlew :app:lintDevDebug` on the PR head.
- **Status:** Fixed by the Phase 9 CI update after the required Check workflow passes; existing non-fatal lint warnings remain visible for separate review.

### AUD-018 — Final physical-device and performance verification remains outstanding

- **Priority:** P1
- **Category:** Phase 9 — Testing / CI
- **Exact file / location:** Device-validation matrix to be maintained with the programme; relevant playback, audio routing, LoopMix, UI and server integration paths.
- **Problem:** Current PR CI compiles instrumented tests but does not execute the full final device matrix or sustained-playback/performance checks.
- **Evidence:** The workflow compiles instrumented tests; the initiative explicitly defers device validation until the end. No dedicated Macrobenchmark/Baseline Profile project is present in the current tree; the only benchmark-named Android test file is a standby queue-transfer benchmark.
- **Impact:** Hardware-specific regressions in audio routing, focus, Bluetooth/USB transitions, service recreation, long playback, frame timing and battery usage may remain undetected.
- **Proposed solution:** Complete a structured device matrix after implementation phases: representative Android versions/devices, wired/Bluetooth/USB outputs, focus/interruption, streaming/download/offline, queue/crossfade/LoopMix, Android Auto, Listen Together, memory soak, and measured CPU/battery/frame/audio latency baselines.
- **Risk:** Device-specific behavior can differ from emulator and host CI; performance comparisons require controlled conditions and repeatable workloads.
- **Dependencies:** Phases 2–9 implementation closeout and reproducible test builds.
- **Tests:** Physical-device functional matrix, sustained playback, Perfetto/Android Profiler measurements, audio underrun/glitch observation, and before/after CPU, memory, battery and frame-time comparisons.
- **Status:** Pending; deliberately deferred until implementation phases are complete.

### AUD-021 — Artist detail lazy collections lacked stable item identity

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `app/src/main/java/com/music/muse/ui/screens/DetailScreen.kt`, artist top-song columns, artist shelves, and nested shelf cards.
- **Problem:** Several dynamic LazyRow/LazyColumn collections relied on positional identity and did not declare content types.
- **Evidence:** The artist top-song columns, `page.sections`, and nested `displayItems` were passed to `items` without stable keys; heterogeneous row collections also shared the default content type.
- **Impact:** When catalogue data changes, Compose can associate remembered item state with a different item and may reuse compositions across unrelated item layouts.
- **Proposed solution:** Add identity keys derived from stable song/shelf identifiers and explicit content types for top-song columns, shelves, cards, and song rows.
- **Risk:** Duplicate or missing provider identifiers could produce duplicate keys; fallbacks include shelf title/subtitle and the first available catalogue identifier.
- **Dependencies:** Existing `ShelfItem`, `HomeShelf`, and `Song` identity fields.
- **Tests:** Android unit suite and development APK build; manually verify artist shelves and top songs after data refresh and navigation.
- **Status:** Fixed

### AUD-022 — Lyrics LazyColumn used positional identity and untyped row reuse

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/PlayerLyrics.kt`, `LyricsPanel()`, `itemsIndexed(lines)`.
- **Problem:** Lyric rows had no explicit key or content type despite mixing sung lines, blank gaps, and Genius section headers.
- **Evidence:** The lyrics LazyColumn used the default positional key and default content type for every row.
- **Impact:** A provider replacing/refining lyrics while the panel remains composed can reuse row composition state for a different line; mixed row shapes also lose content-type-aware reuse.
- **Proposed solution:** Key rows using timing, text hash, and index (the index disambiguates repeated identical lines); classify section headers, gaps, and lyric rows separately.
- **Risk:** Index remains part of the key to guarantee uniqueness for duplicate lines; provider list insertions can still change subsequent identities.
- **Dependencies:** Existing `LyricLine.timeMs` and `LyricLine.text`.
- **Tests:** Android unit suite and development APK build; verify lyric replacement, repeated lines, scrolling, auto-follow, and line picking on device.
- **Status:** Fixed

### AUD-023 — Fluid artwork animation ignored the Reduce Animation preference

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/BeatSyncFluidArtworkLayer.kt`, `BeatSyncFluidArtworkLayer()` and `rememberFluidArtworkTextures()`.
- **Problem:** The fluid artwork shader continued its 30 Hz rhythm/render-state loop and cover morph animation while the app's Reduce Animation setting was enabled.
- **Evidence:** The layer's frame loop was keyed only on playback state, and texture transitions always animated; unlike `ArtworkMeshBackdrop`, this renderer did not observe `PlayerSettings.reduceAnimation`.
- **Impact:** Users who request reduced motion still receive continuous dynamic artwork updates, consuming CPU/GPU and battery unnecessarily.
- **Proposed solution:** When reduced motion is enabled, stop the rhythm loop, settle the shader to a static frame, snap the reveal, and skip texture morph transitions.
- **Risk:** Visual behavior changes only while the existing accessibility/performance preference is enabled; verify normal motion remains unchanged when disabled.
- **Dependencies:** Existing `PlayerSettings.reduceAnimation` flow and fluid renderer.
- **Tests:** Android unit suite and development APK build; verify both preference states on an Android 13+ device while monitoring frame activity.
- **Status:** Fixed

### AUD-024 — Fluid artwork decode swallowed coroutine cancellation

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/BeatSyncFluidArtworkLayer.kt`, `rememberFluidArtworkTextures()`, image-loader execution.
- **Problem:** A broad `runCatching` wrapped the suspend image-loader call and converted `CancellationException` into an ordinary missing-image result.
- **Evidence:** The old decode path called `SingletonImageLoader.execute(request)` inside `runCatching(...).getOrNull()`.
- **Impact:** A cancelled track-scoped decode did not preserve structured coroutine cancellation semantics and could continue the effect's failure path as if the image were simply unavailable.
- **Proposed solution:** Rethrow `CancellationException`; handle ordinary `Exception` failures as an unavailable artwork result without swallowing fatal errors.
- **Risk:** Minimal; ordinary image-load failures retain their existing fallback behavior.
- **Dependencies:** Coil image loader and Compose `LaunchedEffect` lifecycle.
- **Tests:** Android unit suite and development APK build; verify rapid track changes cancel stale fluid artwork requests.
- **Status:** Fixed

### AUD-025 — Home shelf LazyRows lacked stable identity

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/screens/HomeScreen.kt`, `RecentShelf()` and `Shelf()`.
- **Problem:** Recent-track columns and regular home shelf cards were submitted to LazyRows without stable item keys or content types.
- **Evidence:** `items(shelf.items.chunked(RECENT_TRACKS_PER_COLUMN))` and `items(shelf.items)` relied on positional identity.
- **Impact:** Home feed refreshes can shift item identity and cause unnecessary composition reuse or loss of per-item state; video and still cards also share an unspecified content type.
- **Proposed solution:** Key recent columns by their first stable catalogue item and key shelf cards by browse/video identity with title/subtitle fallback; distinguish recent columns, video cards, and still cards by content type.
- **Risk:** Fallback identity depends on provider title/subtitle when catalogue IDs are missing; duplicate fallback values should be monitored in provider data.
- **Dependencies:** Existing `ShelfItem` and `HomeShelf` identity/layout fields.
- **Tests:** Android unit suite and development APK build; manually refresh Home shelves and verify horizontal scroll continuity.
- **Status:** Fixed

### AUD-026 — Account profile selector rows relied on positional identity

- **Priority:** P3
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `app/src/main/java/com/music/muse/ui/components/AccountProfileSelector.kt`, account headings and profile rows.
- **Problem:** Profile rows were emitted using only a count-based LazyColumn item builder without keys; account section headings were also unkeyed.
- **Evidence:** `items(account.profiles.size)` and anonymous `item` entries were used inside the account loop.
- **Impact:** If account/profile lists change while the selector remains composed, positional identity can associate row state with another account or profile.
- **Proposed solution:** Key account headings by account ID and profile rows by account ID plus profile ID; declare a profile-row content type.
- **Risk:** Profile IDs must be unique within an account; the composite key scopes them to the owning account.
- **Dependencies:** Existing `accountId` and `profileId` fields.
- **Tests:** Android unit suite and development APK build; manually add/remove/switch accounts while the selector is open.
- **Status:** Fixed

### AUD-027 — Player loading and lossless shimmer animations ignored Reduce Animation

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/PlayerControls.kt`, `ShimmerText()`; `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/PlayerLyrics.kt`, `LyricsSkeleton()`.
- **Problem:** The lossless/output-caption shimmer and lyrics loading skeleton continued infinite animation even when Reduce Animation was enabled.
- **Evidence:** Both composables used `rememberInfiniteTransition` without observing `PlayerSettings.reduceAnimation`; the surrounding player already used that preference for other animations.
- **Impact:** The app kept scheduling continuous animation work for decorative loading/quality effects despite the user's reduced-motion preference, increasing draw activity and battery use.
- **Proposed solution:** Remove the infinite animation when reduced motion is enabled and draw a static, low-contrast skeleton/label instead.
- **Risk:** Only the animated highlight is removed under the existing preference; text, layout, loading feedback, and normal-mode animation remain.
- **Dependencies:** Existing `PlayerSettings.reduceAnimation` flow.
- **Tests:** Android unit suite and development APK build; manually verify lossless badge/output caption and lyrics loading with both preference states.
- **Status:** Fixed

### AUD-028 — Explore shelf list keys could collide on duplicate titles

- **Priority:** P3
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/screens/ExploreScreen.kt`, successful Explore feed shelf list.
- **Problem:** Explore shelves were keyed only by their displayed title.
- **Evidence:** The successful-state branch used `items(state.data, key = { it.title })`.
- **Impact:** Distinct shelves with the same localized/display title could collide, causing invalid LazyColumn identity and incorrect state reuse.
- **Proposed solution:** Use a composite key from title and available browse/item identity, with the list index as a final uniqueness fallback; classify all Explore shelf rows under one content type.
- **Risk:** The index fallback is used only when provider identifiers are absent; normal shelves retain catalogue-based identity.
- **Dependencies:** Existing `HomeShelf` and `ShelfItem` identifiers.
- **Tests:** Android unit suite and development APK build; verify Explore refresh and navigation with multiple shelf categories.
- **Status:** Fixed

### AUD-029 — Search playing bars continued animating in Reduce Animation mode

- **Priority:** P3
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `app/src/main/java/com/music/muse/MainActivity.kt`, `barsMotion` composition-local provider; `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/components/Common.kt`, `SearchPlayingBars()`.
- **Problem:** The search/library playing-indicator bars were paused when their page was hidden, but not when Reduce Animation was enabled.
- **Evidence:** `barsMotion` depended on artwork visibility and navigation transition state only; `SearchPlayingBars` runs a frame loop while that composition local is true.
- **Impact:** A decorative 40 Hz draw loop could continue despite the user's reduced-motion preference.
- **Proposed solution:** Include the existing `reducePlayerMotion` preference in the central `barsMotion` gate so all row indicators become static consistently.
- **Risk:** The playing indicator becomes static only under the existing preference; playback state and row content remain unchanged.
- **Dependencies:** Existing `AppSettings.reduceAnimation` state and `LocalPlayingBarsMotion`.
- **Tests:** Android unit suite and development APK build; manually verify playing bars in Home, Search, and Library with both preference states.
- **Status:** Fixed

### AUD-030 — Home artwork loops ignored the Reduce Animation preference

- **Priority:** P2
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `app/src/main/java/com/music/muse/MainActivity.kt`, `artworkMotion` gate; `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/screens/HomeScreen.kt`, Top Picks, mood artwork, and sign-in banner motion.
- **Problem:** Home's decorative Top Picks/mood mesh loops were gated by foreground/player visibility, but not by Reduce Animation.
- **Evidence:** `artworkMotion` was computed as `appForeground && !showNowPlaying`; the setting was collected later for player docking and did not participate in this gate.
- **Impact:** Decorative mesh animation could continue on Home even when the user had requested reduced motion.
- **Proposed solution:** Move the existing reduced-motion state collection before the shared motion gate and include it in `artworkMotion`, pausing Home artwork and row animation consistently.
- **Risk:** Only decorative Home motion is paused; artwork, colors, cards, navigation, and playback remain intact.
- **Dependencies:** Existing `AppSettings.reduceAnimation` flow and `LocalArtworkMotion`.
- **Tests:** Android unit suite and development APK build; manually verify Top Picks, mood tiles, sign-in banner, and playing indicators with both preference states.
- **Status:** Fixed

### AUD-031 — Search result rows shared one LazyColumn content type

- **Priority:** P3
- **Category:** Phase 6 — UI / Compose performance
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/screens/SearchScreen.kt`, search result `itemsIndexed(section.rows)`.
- **Problem:** Search results mix top-track placeholders, playable track rows, and browse rows but declared no content types.
- **Evidence:** The list keyed each row by result kind and identity, but omitted the `contentType` parameter.
- **Impact:** Compose treated distinct row layouts as one reusable content type, limiting type-aware lazy composition reuse.
- **Proposed solution:** Assign a distinct content type for top-track, track, and browse result rows while retaining existing stable keys and result behavior.
- **Risk:** None expected; this changes only lazy composition reuse classification.
- **Dependencies:** Existing sealed `SearchResult` variants.
- **Tests:** Android unit suite and development APK build; manually verify mixed search results and incremental result updates.
- **Status:** Fixed

### AUD-036 — R8 version did not meet Kotlin 2.4 shrinker compatibility

- **Priority:** P1
- **Category:** Phase 8 — Build / dependencies
- **Exact file / location:** `build.gradle.kts`, explicit `com.android.tools:r8` buildscript dependency; `.github/workflows/check.yml`, minified dev benchmark validation.
- **Problem:** The explicit R8 override (8.13.23) was below the Android compatibility requirement for Kotlin 2.4. AGP 8.13.2 bundles R8 8.13.19, which is documented for Kotlin 2.3.
- **Evidence:** PR #102 updated the override to the published Google Maven artifact R8 9.1.31. CI also ran `minifyDevBenchmarkWithR8` successfully on the PR head, in addition to Android tests, instrumented-test compilation, and the development APK build.
- **Impact:** An older shrinker can fail or mishandle Kotlin 2.4 metadata during minification.
- **Proposed solution:** Use the compatible published R8 9.1.31 override and retain a targeted minified development-variant CI check.
- **Risk:** Shrinker behavior can still expose release-only rules or device/runtime issues; the targeted CI task is not a production release build.
- **Dependencies:** AGP 8.13.2 and Kotlin Gradle Plugin 2.4.20.
- **Tests:** `minifyDevBenchmarkWithR8`; Android unit tests; instrumented-test compilation; development APK assembly.
- **Status:** Fixed

### AUD-037 — AGP 8.13 does not officially cover the project's API 37 compile SDK

- **Priority:** P1
- **Category:** Phase 8 — Build / dependencies
- **Exact file / location:** Root Android Gradle Plugin version in `build.gradle.kts`; `gradle.properties` unsupported compile SDK suppression; Android configuration in `app`, `shared`, and `sharedUi`.
- **Problem:** The project compiles against API 37 while AGP 8.13 supports through API 36.1. The existing suppression property hides the warning but does not establish toolchain compatibility.
- **Evidence:** The project currently uses AGP 8.13.2 with Kotlin Multiplatform Android library modules. Android's current compatibility table states AGP 8.13 supports up to API 36.1; API 37.0 requires at least AGP 9.1.1. AGP 9.5 supports API 37 and requires Gradle 9.6. Official references: https://developer.android.com/build/releases/agp-8-13-0-release-notes and https://developer.android.com/build/releases/agp-9-5-0-release-notes.
- **Impact:** Building against an API level newer than the officially supported AGP range can produce tooling gaps and less predictable build behavior; the suppression property hides the warning but does not provide compatibility.
- **Proposed solution:** Plan a dedicated AGP 9/Kotlin Multiplatform migration based on the current supported AGP/Gradle matrix, including the Android KMP library plugin/source-set DSL and Android app Kotlin integration. Select a compatible AGP/KGP/KMP combination before changing the wrapper; validate all modules and CI before removing the suppression.
- **Risk:** A broad plugin/DSL migration can affect source-set wiring, variants, dependency resolution, and CI; do not combine it with the focused R8 correction.
- **Dependencies:** Dedicated AGP 9/KMP migration plan and full CI validation.
- **Tests:** Android unit tests, instrumented-test compilation, all app/library variants, development APK, native/server checks, and final build-configuration review.
- **Status:** Fixed by PR #115 after the AGP 9/API 37 toolchain migration passed the complete Check workflow.

### AUD-038 — GitHub Actions Java setup action is deprecated

- **Priority:** P2
- **Category:** Phase 8 — Build / CI tooling
- **Exact file / location:** `.github/workflows/check.yml` and `.github/workflows/android.yml`, JDK 17 setup steps.
- **Problem:** Both workflows used `actions/setup-java@v4`, and the Android workflow log emitted an explicit deprecation warning directing users to v5.
- **Evidence:** Android job 151410206104 in Check run 49217175585 reported: `setup-java v4 is deprecated and will no longer receive updates`.
- **Impact:** Continued use leaves CI dependent on an action release that no longer receives updates and adds avoidable workflow warnings.
- **Proposed solution:** Upgrade both workflow references to `actions/setup-java@v5`; verify the complete Android, native, and server checks. Track any remaining Node.js `punycode` deprecation separately as an upstream action/runtime dependency if v5 still emits it.
- **Risk:** Action runtime/toolchain behavior can change; validate JDK 17 setup and Gradle cache behavior on CI.
- **Dependencies:** None.
- **Tests:** Full Check workflow; inspect setup logs for remaining action/runtime deprecations.
- **Status:** Fixed (PR #104 merged; Android, Native LoopMix, and Listen Together Server checks passed).

### AUD-039 — Kotlin compiler warning baseline is not controlled

- **Priority:** P1
- **Category:** Phase 8 — Build quality / Kotlin source health
- **Exact file / location:** Android Kotlin compilation across `shared`, `sharedUi`, `app`, unit tests, and instrumented tests.
- **Problem:** The Android CI log contains a large warning backlog that was not represented in the original Phase 8 R8-only remediation.
- **Evidence:** A deduplicated review of Android job 151410206104 (Check run 49217175585) identified 193 distinct compiler diagnostics by source path, line, and message: 76 deprecated API/override diagnostics; 44 unnecessary safe calls; 23 opt-in or ineffective opt-in diagnostics; 18 constant-condition/Elvis diagnostics; 11 unnecessary non-null assertions; 5 Java nullability mismatches; 3 redundant conversion/cast diagnostics; and 13 other diagnostics. Repeated messages from multiple build variants were deduplicated. After PR #105, Android job 151427154956 reported 83 distinct compiler diagnostics (110 fewer, approximately 57% lower); unnecessary safe calls fell from 44 to 7. This measurement predates the subsequent PR #109 and #110 merges, so a fresh main-branch baseline is still required.
- **Impact:** Warnings obscure newly introduced defects, leave stale or unsafe assumptions harder to spot, and make toolchain/API migrations more difficult to review.
- **Proposed solution:** Remediate diagnostics by category in small changes. Prefer removing provably redundant null handling and adding required opt-ins; use current platform/Compose/Media3 APIs where semantics are clear. Do not blanket-suppress warnings or change playback/audio behavior solely to reduce the count. Retain an evidence-based baseline and introduce a warning gate only after the existing backlog is addressed.
- **Risk:** Automated cleanup can change nullability assumptions or test behavior; playback, network, and download paths require regression tests. Deprecated audio APIs require explicit behavior review.
- **Dependencies:** Current compiler output and focused regression tests.
- **Tests:** Android unit tests, instrumented-test compilation, development APK assembly, minified dev benchmark, and source-level diff review.
- **Status:** In progress. PR #105 reduced the deduplicated Kotlin diagnostics from 193 to 83; the latest recorded main-branch scan (Android job `151467344870`) found 48 distinct Kotlin diagnostics after PRs #107–#112, a 75% reduction from the original baseline. PR #113 subsequently merged its seven redundant-conversion fixes in `EmbeddedArt.kt`; no fresh post-#113 diagnostic count has been recorded. PR #151 removed a redundant source-MIME non-null assertion and merged; PR #152 removed the Last.fm error non-null assertion and merged, both after all required automated checks. These focused changes do not establish a new compiler-warning count. A fresh warning scan on current main remains required; the seven unnecessary safe calls and separate manifest-merger/R8 toolchain warnings remain part of the follow-up review.

### AUD-040 — Manifest merger reports an unmatched READ_PHONE_STATE removal directive

- **Priority:** P3
- **Category:** Phase 8 — Android manifest / permission hygiene
- **Exact file / location:** `app/src/main/AndroidManifest.xml`, `uses-permission android.permission.READ_PHONE_STATE` with `tools:node="remove"`; surfaced by dev/debug manifest merge.
- **Problem:** The merger warns that the removal directive has no matching declaration in the current dev/debug dependency manifests.
- **Evidence:** Android job 151410206104 reports the unmatched directive for both `app/src/debug/AndroidManifest.xml` and `app/src/dev/AndroidManifest.xml`. The directive in the main manifest is an intentional defensive rule to prevent a dependency from introducing a permission the app does not request or use.
- **Impact:** The rule creates a repeated manifest warning, but removing it would also remove the explicit guard against a future dependency declaration.
- **Proposed solution:** Keep the least-privilege guard for now and document the warning as intentional; investigate a merger-supported targeted selector or other non-behavioral way to retain the guard without an unmatched-rule warning. Do not add the permission to the merged manifest.
- **Risk:** Removing the directive without an equivalent guard could allow an unintended permission to enter through a future dependency update.
- **Dependencies:** Manifest merger behavior and dependency manifest inventory.
- **Tests:** Inspect merged manifests for dev/debug and confirm READ_PHONE_STATE is absent.
- **Status:** Accepted warning; the defensive permission-removal guard is intentionally retained and the unmatched merger warning remains visible. No safe targeted selector has been verified yet.

### AUD-041 — Deprecated Android and Media3 APIs remain in playback and platform integrations

- **Priority:** P1
- **Category:** Phase 8 — Platform API compatibility
- **Exact file / location:** `PlaybackService.kt`, `PrecisionAudioSink.kt`, `BluetoothAudioTracker.kt`, `AudioDecoder.kt`, `LyricsShareVideo.kt`, `AppUpdateChecker.kt`, and related Media3 integrations.
- **Problem:** The warning baseline includes deprecated playback/session commands, folder metadata, audio parameter and buffer configuration APIs, Bluetooth APIs, codec APIs, decoder constants, media-export constructors, and APK installer intent constants.
- **Evidence:** The Android job log reports deprecated `setEnableAudioTrackPlaybackParams`, legacy device-volume command constants, the old `AcceptedResultBuilder(MediaSession)` constructor, `MediaMetadata.setFolderType` and `FOLDER_TYPE_*`, `AudioSinkConfig.preferredBufferSizeOverride`, Bluetooth adapter/codec APIs, `INFO_OUTPUT_BUFFERS_CHANGED`, deprecated media-export constructors, and `Intent.ACTION_INSTALL_PACKAGE`.
- **Impact:** Deprecated integration points can become harder to maintain and may eventually be removed; audio-path changes can also alter latency, routing, or bit-perfect output if migrated carelessly.
- **Proposed solution:** Migrate behavior-preserving APIs first: use the current audio playback-parameter setter, flagged device-volume commands, the session/controller-aware accepted-result builder, browsable/media-type metadata, and context-provided Bluetooth services. Treat buffer sizing, codec reflection, decoder handling, installer flow, and media-export API changes as separate reviewed changes with compatibility tests.
- **Risk:** High for custom audio sink buffer sizing and session/Android Auto behavior; no buffer or bit-perfect changes should be made without regression evidence.
- **Dependencies:** Media3 version and Android API compatibility review.
- **Tests:** Existing playback/session/Android Auto tests, LoopMix/native regression, instrumented-test compilation, and final physical-device checks after implementation phases complete.
- **Status:** In progress. PRs #105, #107, #109, #110, #111, and #112 are merged; main Check run 618 passed Android, Native LoopMix, and Listen Together Server jobs. PR #111 accurately annotates retained legacy session/player overrides; PR #112 removes compiler-proven redundant non-null assertions. PR #134 additionally extracted the pure Bluetooth codec-name, sample-rate, bit-depth and LDAC quality-mode telemetry mappings behind `BluetoothCodecMappings`; its Android, API 35 emulator, dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian checks all passed before merge. This was a behavior-preserving mapping extraction; it does not claim to remove the remaining platform codec reflection or all deprecated Bluetooth integration diagnostics. Remaining review areas include PrecisionAudioSink buffer sizing, APK installer flow, Bluetooth platform discovery/compatibility, and legacy volume-command compatibility; none should be changed merely to silence warnings.

### AUD-042 — Git checkout emits the legacy initial-branch hint

- **Priority:** P3
- **Category:** Phase 8 — Build / CI tooling
- **Exact file / location:** `.github/workflows/check.yml` and `.github/workflows/android.yml`, immediately before each `actions/checkout@v4` step.
- **Problem:** Git initializes a fresh worktree using its default `master` initial branch name and emits a hint that this default will change to `main` in Git 3.0.
- **Evidence:** Android job 151417452021 (PR #104) showed the hint during repository initialization even after `actions/setup-java@v5` removed the setup-java v4 deprecation and Node.js `punycode` warning.
- **Impact:** The hint is not a build failure, but it adds repetitive noise to workflow logs and makes actionable warnings harder to spot.
- **Proposed solution:** Set `git config --global init.defaultBranch main` before every checkout in both workflows.
- **Risk:** This affects only the name Git uses for a newly initialized local repository before the requested ref is checked out; it does not change the repository's remote branch or checked-out commit.
- **Dependencies:** None.
- **Tests:** Full Check workflow and signed release workflow; inspect checkout logs for absence of the Git initial-branch hint.
- **Status:** Fixed (PR #108 merged; Android, Native LoopMix, and Listen Together Server checks passed; Android and server logs show no Git initial-branch hint or Node.js 20 / punycode / url.parse deprecation warnings).

### AUD-043 — Workflow actions still target the deprecated Node.js 20 runtime

- **Priority:** P2
- **Category:** Phase 8 — Build / CI tooling
- **Exact file / location:** `.github/workflows/check.yml` and `.github/workflows/android.yml`, GitHub Action references.
- **Problem:** After upgrading `actions/setup-java` to v5, the Android job still emitted a runner warning because checkout, artifact upload, and Gradle setup actions were on releases targeting Node.js 20.
- **Evidence:** Android job 151417452021 (PR #104) emitted a Node.js 20 deprecation annotation naming `actions/checkout@v4`, `actions/upload-artifact@v4`, and `gradle/actions/setup-gradle@v4`. Follow-up job 151428031804 (PR #108, before its latest action upgrades) also named `actions/setup-go@v5` and emitted Node.js `punycode` and `url.parse()` deprecations from action dependencies.
- **Impact:** The runner is forcing older action runtimes onto Node.js 24, and these action versions are approaching the end of their supported runtime window.
- **Proposed solution:** Upgrade checkout to v7, setup-go to v7, upload-artifact to v6, and setup-gradle to v6; retain setup-java v5, already migrated in PR #104. Verify all workflows and inspect logs for any remaining Node deprecations.
- **Risk:** Major action versions can change credential handling, artifact behavior, and Gradle cache setup. Validate the complete workflows and artifact outputs.
- **Dependencies:** GitHub-hosted runner support for Node.js 24 (available on current hosted runners).
- **Tests:** Android, Native LoopMix, Listen Together Server, signed release workflow, and artifact upload/download verification.
- **Status:** Fixed (PR #108 merged; Android, Native LoopMix, and Listen Together Server checks passed; Android and server logs show no Git initial-branch hint or Node.js 20 / punycode / url.parse deprecation warnings).

### AUD-044 — R8 reports that the AGP class-file provider does not support asynchronous parsing

- **Priority:** P3
- **Category:** Phase 8 — Shrinker / toolchain diagnostics
- **Exact file / location:** R8 minified dev benchmark step, emitted by R8 9.1.31 when invoked through AGP 8.13.2.
- **Problem:** R8 emits `Class file resource provider does not support async parsing` for AGP's `OrderedClassFileResourceProvider`.
- **Evidence:** Android job 151417452021 (PR #104) emitted this warning twice during `minifyDevBenchmarkWithR8`; the task and full Android job completed successfully.
- **Impact:** This is a toolchain capability warning, not an app-code warning or a failed shrinker run. It may mean R8 cannot use asynchronous parsing with this AGP-provided resource provider.
- **Proposed solution:** Keep the R8 version override and successful minified-dev benchmark verification. Track the diagnostic against the AGP/R8 integration and revisit when the AGP 9/KMP migration (AUD-037) is evaluated. Do not add speculative R8 flags or suppress the message without evidence.
- **Risk:** Changing shrinker options or AGP versions prematurely could affect release output and build compatibility.
- **Dependencies:** AGP/R8 compatibility and the future KMP migration.
- **Tests:** Continue running the minified dev benchmark and compare warning output after supported AGP/R8 updates.
- **Status:** Accepted toolchain warning; no safe app-level remediation identified.

### AUD-045 — Android instrumented and secondary native tests were not executed in CI

- **Priority:** P2
- **Category:** Phase 9 — Testing / CI coverage
- **Exact file / location:** `.github/workflows/check.yml`, Android and Native LoopMix jobs.
- **Problem:** CI previously compiled Android instrumented tests without executing them, and ran only the standalone LoopMix native C++ test.
- **Evidence:** The Phase 9 CI update runs `connectedDevDebugAndroidTest` on a reproducible API 35 Google APIs x86_64 emulator and compiles/runs all three standalone native regression programs: LoopMix renderer, ISO packet policy, and USB stream.
- **Impact:** Runtime assertions, Android lifecycle behavior, and the USB/ISO regression suites are now part of the pull-request validation path.
- **Proposed solution:** Execute Android instrumented tests on one cost-conscious emulator configuration and all host-compatible native tests directly with the C++ compiler. Keep the existing Android unit, development APK, R8, server race/build, and LoopMix checks.
- **Risk:** Emulator startup and runtime can increase CI duration; test failures may reveal existing environment assumptions that need focused fixes rather than disabling coverage.
- **Dependencies:** Existing AndroidX test runner and standalone native test sources.
- **Tests:** `connectedDevDebugAndroidTest` on API 35 x86_64; `iso_packet_policy_test`, `usb_stream_test`, and `loop_mix_renderer_test`.
- **Status:** Fixed by the Phase 9 CI update after all required checks pass. Emulator coverage does not replace the final physical-device and hardware audio validation tracked by AUD-018.

### AUD-046 — Gradle dependency versions are not centrally governed and drift across modules

- **Priority:** P2
- **Category:** Phase 8 — Build / dependency management
- **Exact file / location:** `app/build.gradle.kts`, `shared/build.gradle.kts`, `sharedUi/build.gradle.kts`; no `gradle/libs.versions.toml` exists.
- **Problem:** Dependency versions are declared inline across modules, with observable version drift for shared libraries. For example, coroutines are declared as 1.10.2 in `shared` and 1.9.0 in `sharedUi` and app integrations; kotlinx serialization is declared as 1.11.0 in Android/shared dependencies and 1.7.3 in common/sharedUi source sets.
- **Evidence:** Current main build files contain these explicit declarations and no version catalog is present in the repository tree.
- **Impact:** Version alignment is harder to review, transitive resolution may obscure intended runtime versions, and upgrades can introduce inconsistent compile/runtime assumptions.
- **Proposed solution:** Produce a resolved dependency report first, identify intentional compatibility constraints, then centralise versions using a version catalog or convention plugin in a separate, reviewable change. Do not blindly force every module onto the newest version.
- **Risk:** KMP source-set dependency resolution, Compose compiler/runtime compatibility, and binary API changes can break builds or runtime behavior.
- **Dependencies:** Resolved dependency graph and compatibility matrix.
- **Tests:** Gradle dependency insight for affected configurations; full Android unit tests, instrumented-test compilation, development APK, R8 benchmark, native and server CI.
- **Status:** Fixed by PR #115: direct dependency and plugin versions are now centrally declared in the version catalog. Distinct legacy compatibility pins remain explicit rather than being forced to one version.

### AUD-047 — APK and repository asset footprint needs a measured review

- **Priority:** P2
- **Category:** Phase 8 / Phase 10 — Build size and repository hygiene
- **Exact file / location:** `app/src/main/res/font/`, `app/src/main/assets/*.onnx`, `app/libs/onnxruntime-android-1.28.0-automix.aar`, and `app/src/main/jniLibs/`.
- **Problem:** The repository contains five SF Pro font files, two ONNX models, a custom ONNX Runtime AAR, and ABI-specific native libraries. The available devDebug artifact and source-tree contents have been measured. A minified/release APK comparison is not available from the current CI artifacts; the R8 benchmark task runs successfully but does not publish a minified APK.
- **Evidence:** The latest main-branch recursive Git tree at `1fd2e679` contains 1,447 entries (1,168 blobs) and 87,528,501 bytes (83.47 MiB) of tracked blobs. The two ONNX models total 32,193,022 bytes (30.70 MiB) and are excluded from APK assets by `ignoreAssetsPattern`; `AutomixModels` downloads them on demand and verifies exact size plus SHA-256. The five SF Pro Display font files total 11,485,556 bytes (10.95 MiB) and all five are referenced by current and legacy font families in `Theme.kt`; they are not orphaned resources. The custom ONNX Runtime AAR is 15,726,015 bytes (15.00 MiB), with its custom operator-reduced build documented in `app/build.gradle.kts`; `app/src/main/jniLibs/` contains 6,323,364 bytes (6.03 MiB) across three ABIs. The successful PR #116 CI artifact archive is 336,514,710 bytes and contains four devDebug APKs: arm64-v8a 94,869,711 bytes (90.47 MiB), armeabi-v7a 89,008,173 bytes (84.88 MiB), x86_64 96,959,542 bytes (92.47 MiB), and universal 129,352,591 bytes (123.36 MiB). ZIP inspection of the universal APK shows 50.46 MiB of native libraries, 55.42 MiB of compressed DEX, and 7.55 MiB of compressed font resources; its packaged `assets/` contains only two logos and the public-suffix list, not the ONNX models. The R8 benchmark task passed in Check run `49290829789`, but CI does not package or retain a minified benchmark APK. The production release workflow still stops at signing validation, intentionally deferred to Phase 1.
- **Impact:** Potentially avoidable APK size, repository clone size, and ABI-specific download cost. No size regression should be assumed without inspecting built artifacts.
- **Proposed solution:** Keep the verified ONNX on-demand delivery and all referenced fonts/native ABIs. Do not remove or subset resources without a demonstrated size win and license, multilingual-coverage, and device-compatibility checks. Compare minified/release APK contents when the final signed-release artifact becomes available in Phase 1.
- **Risk:** Font subsetting can break multilingual glyph coverage; native pruning can break device/ABI support or ONNX inference.
- **Dependencies:** Reproducible dev APK artifacts and asset/license review.
- **Tests:** Existing devDebug artifact contents and per-ABI sizes were inspected; the R8 benchmark task passed. No asset/package change was made, so no additional localization, inference, or device regression test was required. Revisit package-level comparison during Phase 1 release validation.
- **Status:** Closed for Phase 10. Source-tree and devDebug per-ABI/universal APK contents and sizes were measured; all font resources are referenced, ONNX models are excluded and integrity-checked on demand, and the custom runtime/native libraries are retained intentionally. No safe, evidence-backed asset or dependency removal was identified. Minified/release package comparison is deferred to Phase 1 because the current R8 benchmark does not publish an APK and the signed release workflow is intentionally deferred.

### AUD-048 — In-app updater requests do not consistently propagate coroutine cancellation

- **Priority:** P2
- **Category:** Phase 5 — Network/source integrations (updater transport)
- **Exact file / location:** `app/src/main/java/com/music/muse/data/AppUpdateChecker.kt`, `check()` and `downloadApk()`.
- **Problem:** Both operations use synchronous OkHttp `execute()` calls inside `withContext(Dispatchers.IO)`; broad `runCatching` wrappers can convert `CancellationException` into ordinary failure, and the check/download call is not registered with the owning coroutine for prompt cancellation.
- **Evidence:** PR #118 (`0117992a`) replaced the updater's blocking request path with the repository's cancellation-aware OkHttp bridge, propagates coroutine cancellation, and preserves request ownership when checks/downloads overlap. Regression coverage exercises cancellation and overlapping ownership.
- **Impact:** Leaving the screen or cancelling the owning scope may not promptly stop network work; cancellation can be reported as an ordinary update failure.
- **Proposed solution:** Use the repository's existing cancellation-aware OkHttp bridge, propagate `CancellationException`, and keep the explicit user download-cancel behavior separate from coroutine cancellation.
- **Risk:** Incorrect call ownership could cancel a shared request or leave partial APK files; retain checksum/size validation and cleanup guarantees.
- **Dependencies:** Existing shared OkHttp cancellation bridge and updater state handling.
- **Tests:** Cancellation during release metadata lookup, response-body download, and partial-file cleanup; verify no stale Ready state and no leaked request.
- **Status:** Fixed in PR #118; cancellation and overlapping-request ownership are covered by automated tests. Release publication/signing remains separately deferred to Phase 1.

### AUD-049 — Playback service and transition controller remain very large architectural units

- **Priority:** P2
- **Category:** Phase 4 — Playback architecture / maintainability
- **Exact file / location:** `app/src/main/java/com/music/muse/playback/PlaybackService.kt` (11,048 lines), `CrossfadeController.kt` (4,307 lines), and related state in `app/src/main/java/com/music/muse/playback/AudioCache.kt` (2,516 lines) on main at `fe0fcb4deb`.
- **Problem:** Earlier lifecycle hardening is merged, but the roadmap's broader responsibility mapping and extraction of cohesive coordinators/state machines is not complete. These files still combine many responsibilities and are expensive to reason about.
- **Evidence:** Current main-branch source line counts and declarations; PlaybackService contains 322 functions and CrossfadeController 139 functions by a source-level count.
- **Impact:** Higher review complexity and risk when changing queue, focus, output routing, transitions, recovery, or service lifecycle. Large files are not themselves proof of a runtime defect.
- **Proposed solution:** Map responsibilities, state ownership, call graphs and lifecycle boundaries first. Extract only cohesive, independently testable units in small PRs; do not mechanically split files or move large functions into equally large files.
- **Risk:** Playback regressions, altered event ordering, ownership confusion, and synchronization changes.
- **Dependencies:** Existing playback architecture document, lifecycle tests, and final device verification.
- **Tests:** Focused state-machine/ownership tests, full Android unit suite, instrumented-test compilation, and final device checks for queue transitions, focus, route changes and recovery.
- **Status:** In progress. Earlier merged work includes #120–#123, #128, #129, #131 and #132. PR #141 extracted bounded-continuation retry backoff from `PlaybackService`, preserving the 2s/5s/15s schedule. PR #146 extracted AutoMix visual queue-timeline validation with queue-identity, handoff and history-trim tests. PR #147 extracted Smart Mix beat-marker planning from `CrossfadeController`, preserving downbeat anchoring and normalized marker behavior. PR #148 extracted beat-grid continuity comparison with the existing 0.5% tempo and 25ms anchor tolerances and boundary tests; full Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Server and GitGuardian checks passed before merge. PR #151's source-encoding metadata policy is merged without changing playback rendering. PR #155's LoopMix fatal-error handling fix passed complete Android, emulator, R8, native, server and security checks before merge. PR #154's account-switch cancellation fix is also merged and fully CI-verified. These are supporting policy/failure-boundary improvements, not phase completion. PlaybackService decomposition and the remaining CrossfadeController state/lifecycle responsibilities still require call-graph-led work. PR #196 extracts Smart Mix preview/waveform lifecycle into `CrossfadeMixViewCoordinator`, keeping transition planning and audio handoff in the controller. PR #197 extracts deterministic retry/skip/cache-retention decisions into `PlaybackRecoveryPolicy` while preserving existing retry budgets and evaluation order.

### AUD-050 — Large Compose/UI files still need responsibility and state-boundary review

- **Priority:** P2
- **Category:** Phase 6 — UI architecture / maintainability
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/NowPlayingScreen.kt` (4,709 lines), `app/src/main/java/com/music/muse/MainActivity.kt` (6,480 lines), `app/src/main/java/com/music/muse/ui/MainViewModel.kt` (3,745 lines), and `app/src/main/java/com/music/muse/ui/screens/SettingsSheet.kt` (3,295 lines) on main at `fe0fcb4deb`.
- **Problem:** The recorded Phase 6 LazyList identity, content-type, reduced-motion and cancellation findings are fixed, but the broader roadmap items—separating UI state from business logic, reducing large composable surfaces, and extracting reusable components by responsibility—have not been comprehensively audited.
- **Evidence:** Current main-branch file line counts. These counts indicate review scope, not by themselves unnecessary recomposition or poor runtime performance.
- **Impact:** UI changes are harder to isolate and test; broad state surfaces can make recomposition and lifecycle behavior difficult to reason about.
- **Proposed solution:** Trace state ownership and composable call graphs; identify expensive composition/effect boundaries; extract cohesive components and state holders only where the current architecture supports it. Preserve animations, gestures, haptics, navigation and user preferences.
- **Risk:** Visual/interaction regressions, state restoration changes, and accidental recomposition or animation behavior changes.
- **Dependencies:** Phase 6 source fixes and final frame/jank profiling.
- **Tests:** Compose/UI unit tests where practical, Android instrumented coverage, screenshot/interaction regression where available, and measured frame timing on representative devices.
- **Status:** In progress. Targeted LazyList/reduced-motion fixes and merged extractions #122, #124, #127, #135, #136, #137, #140, #142 and #143 passed their required automated checks. PR #149 extracted the pure AutoMix static-sleeve share decision from `NowPlayingScreen`; PR #152 removed the Last.fm login error non-null assertion; and PR #150 corrected hour-long duration formatting from total-minutes `62:33` to parser-compatible `1:02:33`. All three merged after complete Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Server and GitGuardian checks. Broader UI decomposition and measured performance work remain outstanding. PR #192 extracts the Smart Mix preview/waveform lifecycle into `CrossfadeMixViewCoordinator`, keeping transition planning, fader sampling and player/audio handoff in `CrossfadeController`; this is an incremental responsibility split, not completion of the full controller decomposition. Physical-device visual verification is outside the approved completion scope.

### AUD-051 — First Android lint execution exposes inherited findings that need a controlled cleanup baseline

- **Priority:** P2
- **Category:** Phase 9 — Testing / CI quality gate
- **Exact file / location:** `app:lintDevDebug` output and `app/lint-baseline.xml`.
- **Problem:** Enabling Android lint for the first time on the existing codebase produced 279 errors, 763 warnings, and 12 hints. The error set includes 128 Media3 unstable-API opt-in findings, 82 Compose `LocalContext.current` resource lookups, 29 missing locale plural quantities, 16 implied plural-quantity findings, 13 StateFlow reads during composition, 10 Android API-level findings, and one malformed Spanish format string.
- **Evidence:** PR #116 Check run 49260514266, Android lint report generated with AGP 9.3.2. This scan runs against source that predates the Phase 9 CI-only change.
- **Impact:** Turning on the lint task without a controlled baseline blocks CI on inherited debt and obscures newly introduced regressions.
- **Proposed solution:** Fix concrete API-level and malformed-format findings rather than suppressing them. Baseline only the 268 remaining inherited errors, preserving issue IDs, messages, and source paths; do not baseline `NewApi` or `StringFormatInvalid`. Keep warnings visible and require new lint errors to fail CI. Tackle the baseline progressively; never refresh it wholesale to silence new findings.
- **Risk:** A stale baseline can retain fixed findings or make maintenance less visible; review baseline drift and remove entries as each issue is fixed.
- **Dependencies:** AGP 9.3.2 lint runtime and the checked-in baseline.
- **Tests:** Verify `:app:lintDevDebug` passes with only the reviewed inherited entries filtered, and prove a newly introduced lint error still fails the task.
- **Status:** CI gate fixed and verified by PR #116 Check run 49278743421: lint passed with the reviewed 268-entry inherited-error baseline, and the 10 `NewApi` plus one malformed-format findings were fixed rather than baselined. The 268 inherited errors remain technical debt; remove baseline entries incrementally as each underlying issue is corrected. Do not regenerate the baseline wholesale.


### AUD-052 — Retained Git branches need a safe stale-branch review

- **Priority:** P3
- **Category:** Phase 10 — Repository cleanup / Git hygiene
- **Exact file / location:** Git branch refs in `S0mSahoo/MUSE`.
- **Problem:** The repository retains many historical implementation branches. Branch names alone are not sufficient evidence that deletion is safe.
- **Evidence:** A fresh GitHub inventory on 2026-12-14 found 122 branch refs. Cross-checking the current heads against all 118 closed PRs found 112 branch refs whose head SHA exactly matches a merged PR head, nine unmatched non-main refs, and `main`. There are no open PRs. Seven unmatched refs belong to closed, unmerged PRs: `ci/verify-minified-prod-build` (#40), `fix/spatial-audio-canvas-frame-performance` (#26), `perf/loopmix-jni-array-pin-verified` (#75), `perf/loopmix-phase2-final` (#76), `perf/loopmix-shorten-jni-array-pin` (#72), `playback/phase4-lifecycle-reliability` (#82), and `security/phase3-credential-hardening` (#80). The remaining two are `docs/audit-register-phase5-93` and `feat/music-synced-haptics-settings`, with no matching merged PR head.
- **Impact:** Retained merged branches add clutter and make active work harder to identify. Deleting an unmerged or subsequently advanced branch could discard work.
- **Proposed solution:** Keep `main` and all nine unmatched refs. The seven closed/unmerged PR branches may contain useful recovery work, and the two remaining refs have no merged-PR record; retain them rather than treating them as safe deletion candidates. The 112 exact-head merged-PR branches are confirmed cleanup candidates, but deletion must use an authorized branch-ref deletion operation.
- **Risk:** Premature deletion can remove unmerged work or useful recovery points; do not force-update refs or delete based only on age/name.
- **Dependencies:** Full branch inventory, merged PR metadata, and ancestry/diff review for unmatched branches.
- **Tests:** Re-fetched the complete branch inventory and closed/open PR lists on 2026-12-14. Confirmed no open PRs and classified all nine unmatched non-main refs. No deletion was attempted.
- **Status:** Review complete for Phase 10. All remaining non-main unmatched refs are classified and intentionally retained. The available GitHub connection exposes branch search and ref update but no branch-delete operation, so no branch was deleted or force-updated. Deleting the 112 merged-PR refs remains an administrative cleanup action outside this run.


### AUD-053 — Long-track duration backfill used minute-only formatting

- **Priority:** P2
- **Category:** Phase 6 — UI / metadata correctness
- **Exact file / location:** `app/src/main/java/com/music/muse/MainActivity.kt`, `downloadSong` / `formatDurationText` (the formatter used when active-player duration is copied into a song before download).
- **Problem:** The formatter emitted total minutes and seconds for every duration. For a 1h02m33s track it produced `62:33` instead of the parser-compatible `1:02:33`.
- **Evidence:** The existing `Song.durationMillis()` parser and `SongDurationTest` explicitly support `H:MM:SS`. The player-duration backfill passes the formatted value into download-side lyrics lookup when a queue row has no duration.
- **Impact:** An hour-long mix could be interpreted as 62 minutes rather than 62 minutes and 33 seconds. Lyrics providers that use duration for matching/ranking could select a mismatched recording or fail to match correctly.
- **Proposed solution:** Format durations below one hour as `M:SS` and durations of one hour or more as `H:MM:SS`, preserving whole-second flooring and using the existing parser's accepted form.
- **Risk:** Incorrect boundary formatting could change duration parsing; preserve minute/hour boundaries and negative-value handling.
- **Dependencies:** Existing `Song.durationMillis()` parser.
- **Tests:** Unit tests for minute boundaries, the one-hour boundary, multi-hour values, negative values, and round-trip through `Song.durationMillis()`.
- **Status:** Fixed in PR #150, merged as `65c3fffd654f16f7f2bf255dbd996e37536c4838` after all required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Server and GitGuardian checks passed. The helper formats `M:SS` below one hour and `H:MM:SS` at/above one hour, with parser round-trip regression tests.

### AUD-054 — Playback source-encoding selection contains a redundant non-null assertion

- **Priority:** P3
- **Category:** Phase 8 — Kotlin warning hygiene / playback metadata
- **Exact file / location:** `app/src/main/java/com/music/muse/playback/PlaybackService.kt`, source-encoding selection around `inputFormat.sampleMimeType` (main line ~7854).
- **Problem:** The code checks `sampleMimeType != null` and then uses `sampleMimeType!!` in the same branch.
- **Evidence:** The value is selected as metadata with existing precedence: a non-raw input MIME type wins; otherwise output MIME type is used; if output MIME is absent the fallback is `audio/raw`.
- **Impact:** The assertion creates avoidable nullability noise and obscures a small, deterministic decision. This is not evidence of an audio-rendering defect.
- **Proposed solution:** Extract the precedence into a pure helper and pass the nullable MIME values directly, preserving the existing fallback order.
- **Risk:** A changed precedence could mislabel the source format in telemetry; do not change renderer configuration or sample conversion.
- **Dependencies:** Existing `SourceDescriptor` metadata consumers.
- **Tests:** Encoded-input precedence, raw-input fallback, absent input with output, and both formats absent.
- **Status:** Fixed in PR #151, merged as `1d7828eda0a3ef25376eb006f32c2d7d8fe98f37` after all required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Server and GitGuardian checks passed. The helper preserves the existing encoded-input, output-MIME and `audio/raw` precedence; no sink, bit-perfect negotiation, routing or render-path changes are included.

### AUD-055 — Last.fm login error rendering uses a non-null assertion

- **Priority:** P3
- **Category:** Phase 6 — UI nullability / warning hygiene
- **Exact file / location:** `app/src/main/java/com/music/muse/ui/screens/SettingsSheet.kt`, Last.fm login dialog error text.
- **Problem:** The dialog checks `lastfmError != null` and then reads the delegated mutable state through `lastfmError!!`.
- **Evidence:** `lastfmError` is a nullable Compose state value; the assertion is used only to supply the optional error string to `Text`.
- **Impact:** The assertion is unnecessary UI nullability noise and adds no user-visible value.
- **Proposed solution:** Render the message using `lastfmError?.let { error -> ... }`, retaining the same text, styling, spacing, and visibility behavior.
- **Risk:** The error message could disappear if the nullable branch is changed incorrectly; keep the same nullable condition and presentation.
- **Dependencies:** Existing Last.fm login dialog state.
- **Tests:** Full Android unit/lint/instrumented CI; inspect the diff to confirm the UI branch is presentation-only.
- **Status:** Fixed in PR #152, merged as `bbd3e36839e6c06b194a282e5d24389f1d8d4959` after all required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian checks passed. The nullable presentation condition, message text, color and spacing were preserved.
### AUD-056 — LoopMix construction can suppress fatal errors

- **Priority:** P2
- **Category:** Phase 2 / Phase 4 — Native audio stability and playback recovery
- **Exact file / location:** `app/src/main/java/com/music/muse/playback/CrossfadeController.kt`, `beginLoop()` build coroutine and its `catch (failure: Throwable)` branch.
- **Problem:** LoopMix construction rethrows `CancellationException` but catches every other `Throwable`, logs it as an ordinary build failure, and falls back to the normal crossfade path.
- **Evidence:** `LoopMixRenderer` JNI control calls translate native `std::bad_alloc` into Java `OutOfMemoryError`; `LoopMixSession.build()` allocates decoded regions and native deck data before returning a session. The broad catch can therefore suppress a fatal memory error rather than allowing the process/runtime to handle it.
- **Impact:** Continuing playback after memory exhaustion may compound memory pressure, obscure the root failure, or cause a later crash in a less controlled location.
- **Proposed solution:** Catch only expected recoverable build exceptions after reviewing the failures emitted by `LoopMixSession.build()` and JNI. Preserve cancellation propagation and keep the existing `finally` cleanup/ownership transfer. Let fatal `Error` subclasses such as `OutOfMemoryError` propagate.
- **Risk:** Some expected native-library or platform failures may be represented as `Error`; normalize only explicitly recoverable cases at the JNI boundary rather than swallowing every `Error`.
- **Dependencies:** `LoopMixSession.build()`, `LoopMixRenderer` JNI exception translation, and PR #148's now-merged `CrossfadeController.kt` changes.
- **Tests:** Verify recoverable build exceptions still select fallback, `CancellationException` propagates, `OutOfMemoryError` is not swallowed, and a partially built session/renderer is still closed exactly once.
- **Status:** Fixed in PR #155, merged as `b79949fc0817370c70be1cb4221df63aae91166c` after all required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian checks passed. Recoverable exceptions still use the normal-crossfade fallback; cancellation and fatal JVM Errors propagate.
### AUD-057 — Account-switch cleanup can swallow coroutine cancellation

- **Priority:** P2
- **Category:** Phase 3 — Security / account-session lifecycle
- **Exact file / location:** `app/src/main/java/com/music/muse/ui/MainViewModel.kt`, `switchAccount()`; best-effort `ListenTogether.leaveParty()` and the enclosing transition failure handler.
- **Problem:** The suspend `leaveParty()` call was wrapped in `runCatching`, which treats `CancellationException` as an ordinary cleanup failure. The enclosing `catch (Throwable)` also swallowed cancellation and fatal `Error` subclasses.
- **Evidence:** `ListenTogether.leaveParty()` is suspend and waits for a mutex before performing IO and clearing party state. `switchAccount()` has already persisted its transition journal before this cleanup and then detaches listener state/cookies and changes the active account.
- **Impact:** A cancelled ViewModel-owned account switch could continue teardown after its owner is cancelled. A partially completed switch remains journaled for recovery, but cancellation should not be converted into ordinary success/failure handling; fatal errors should not be hidden either.
- **Proposed solution:** Keep party leave best-effort for ordinary `Exception` failures, explicitly rethrow `CancellationException`, and narrow the enclosing handler to recoverable exceptions so fatal `Error` subclasses propagate. Preserve the durable transition journal for resume/rollback.
- **Risk:** Incorrectly treating ordinary party-server failure as fatal could prevent account switching; preserve best-effort behavior for ordinary exceptions while propagating cancellation and fatal errors.
- **Dependencies:** `ListenTogether.leaveParty()`, `AccountTransitionJournal`, and `AuthStore` transition recovery.
- **Tests:** Verify ordinary party cleanup failure is non-blocking, cancellation propagates to the switch owner, fatal errors propagate, and existing account-transition journal tests remain green.
- **Status:** Fixed in PR #154, merged as `b3785183bf3fe974511fd2ae23665a3a7a02a2c0` after Android unit tests, lint, instrumented-test compilation, API 35 emulator tests, dev APK, R8, Native LoopMix, Listen Together Server and GitGuardian all passed. Ordinary party cleanup failures remain best-effort; cancellation and fatal Errors propagate.
### AUD-058 — Single-account sign-out ties party cleanup to ViewModel lifecycle

- **Priority:** P2
- **Category:** Phase 3 — Security / account-session lifecycle
- **Exact file / location:** `app/src/main/java/com/music/muse/ui/MainViewModel.kt`, `signOut()`; the call to `ListenTogether.leaveParty()`.
- **Problem:** Single-account sign-out launches party cleanup in `viewModelScope` and immediately clears the Google session. The cleanup can be cancelled when the ViewModel is cleared, while the party token is stored separately in ListenTogether's encrypted preferences.
- **Evidence:** `ListenTogether.leaveParty()` acquires the singleton's `switchMutex`, clears the in-memory and encrypted party token/state, then schedules server slot release in ListenTogether's own IO scope. `AuthStore.signOut()` clears Google account credentials but does not clear the separate party token. If the ViewModel-owned cleanup is cancelled before acquiring the mutex, the local party membership can remain active after sign-out.
- **Impact:** A user can appear signed out of MUSE while the app still retains an active Listen Together membership/credential, and the server slot may remain occupied beyond the intended leave.
- **Proposed solution:** Launch sign-out party cleanup from ListenTogether's existing application-owned scope, not the screen/ViewModel scope. Keep the same asynchronous, best-effort semantics for expected failures; propagate cancellation and fatal Errors rather than swallowing them.
- **Risk:** Cleanup must remain serialized by `switchMutex` and must not block the sign-out UI or alter multi-account transactional switching.
- **Dependencies:** `ListenTogether.leaveParty()`, its application-owned `CoroutineScope(SupervisorJob() + Dispatchers.IO)`, and `AuthStore.signOut()`.
- **Tests:** Verify ordinary cleanup exceptions remain best-effort, cancellation propagates to the application-scope owner, and fatal `Error` subclasses are not suppressed.
- **Status:** Fixed in PR #156, merged as `fe0fcb4debe95449501d39f68f48719bb696754b` after Android unit/lint/instrumented/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian passed. Single-account sign-out now requests party cleanup in ListenTogether's application-owned IO scope rather than tying it to `MainViewModel.viewModelScope`; ordinary server failures remain best-effort, with cancellation and fatal Errors propagated.
### AUD-059 — Kotlin Multiplatform common tests were not attached to CI compilations

- **Priority:** P2
- **Category:** Phase 9 — Testing / CI
- **Exact file / location:** `shared/build.gradle.kts`, `sharedUi/build.gradle.kts`, `.github/workflows/check.yml`; existing tests under `shared/src/commonTest/kotlin/`.
- **Problem:** The KMP Android library host-test source set was disabled by default, leaving the 11 `shared/src/commonTest` files unattached to an executed compilation. The Android Check workflow ran `testDevDebugUnitTest` but did not invoke shared KMP host tests.
- **Evidence:** The main Android Check Gradle output reported that `commonTest` was not attached to any compilation. The repository contained 11 shared common tests using `kotlin.test`, while the CI test step only ran the app's Android unit-test task.
- **Impact:** Shared model, time, playlist and playback-policy regressions could pass CI without their existing common tests being compiled or executed.
- **Proposed solution:** Enable `withHostTest {}` for the shared and sharedUi Android KMP targets and add explicit `:shared:testAndroidHostTest` / `:sharedUi:testAndroidHostTest` tasks to the required Check workflow. Retain test reports as failure artifacts.
- **Risk:** Enabling dormant tests can expose stale expectations or platform assumptions; fix tests against the current production behavior rather than weakening the production implementation.
- **Dependencies:** Android KMP library plugin version/configuration and the existing commonTest source sets.
- **Tests:** Run all shared host tests as a required CI step and confirm the test count/results in Gradle reports.
- **Status:** Fixed in PR #157, merged as `5f07fecc8c908508479df1ae2c85882106258a04`. Shared and sharedUi Android KMP host tests are enabled and run as required CI tasks. The previously dormant `commonTest` suites now execute. The stale AutoMix Canvas preroll boundary assertion was corrected to derive its expected boundary from `CANVAS_PREROLL_LEAD_SECONDS`; this updates the test expectation to the existing production tuning and does not change production playback timing. Main Check #806 passed the Android, Native LoopMix and Listen Together Server jobs.

### AUD-060 — Listen Together suspend request wrappers swallowed cancellation

- **Priority:** P2
- **Category:** Phase 5 — Network / source reliability
- **Exact file / location:** `app/src/main/java/com/music/muse/data/listentogether/ListenTogether.kt`; health probes, party create/fallback, join, target-first party switch, invite preview and HTTP error-body reading.
- **Problem:** Several suspending HTTP/request operations were wrapped in Kotlin `runCatching`, converting `CancellationException` into ordinary `Result.failure` or fallback values. A caller that cancelled could therefore continue through fallback/error handling or publish an ordinary failed request result.
- **Evidence:** `runCatching` catches all `Throwable`; the affected lambdas call suspending Ktor request/body operations. Existing synchronous JSON decoding wrappers are not affected by this finding.
- **Impact:** Cancelled party actions and server checks can perform unnecessary follow-on work, obscure cancellation from lifecycle owners, and potentially publish stale request state.
- **Proposed solution:** Use a suspend-aware result helper that captures ordinary `Exception` failures, explicitly rethrows `CancellationException`, and does not suppress fatal JVM `Error` subclasses. Preserve existing expected-failure return semantics and fallback eligibility.
- **Risk:** Changing failure classification could alter party fallback or user-visible error behavior; keep ordinary `Exception` handling and existing state transitions unchanged.
- **Dependencies:** Ktor request/body cancellation semantics and ListenTogether party mutex/state lifecycle.
- **Tests:** Verify success, ordinary exception-as-failure, cancellation propagation and fatal `OutOfMemoryError` propagation; run full Android and server/native checks.
- **Status:** Fixed in PR #158, merged as `7b290f084236fab79d60626e8b4dce5844dabf48`. The suspend-aware `runCatchingCancellable` helper now preserves cancellation and fatal-error propagation across the identified Listen Together suspend request paths while retaining ordinary request-failure behavior. PR checks passed before merge.
### AUD-061 — MainViewModel suspend data requests can swallow cancellation

- **Priority:** P2
- **Category:** Phase 5 — Network / source reliability
- **Exact file / location:** `app/src/main/java/com/music/muse/ui/MainViewModel.kt`; addon/source search, local library loading, listening-history summary, remote-library loading, Spotify playlist cover/tracks/matching, and stream prefetch.
- **Problem:** Several suspending operations are wrapped in `runCatching`, so a parent `CancellationException` is converted into an ordinary empty result or failed operation. The addon/source searches also need to distinguish their own timeout from cancellation by the owning ViewModel/search coroutine.
- **Evidence:** These wrappers surround suspend calls such as addon/source search, `LocalMediaRepository.getLocalMusic`, `ListeningStats.summary`, `remote.songs`, Spotify playlist operations and stream prefetch. Kotlin `runCatching` catches `CancellationException` as well as ordinary failures.
- **Impact:** Superseded searches or cleared ViewModels can continue follow-on handling, publish stale empty/error state, or keep doing matching/prefetch work after the owner has cancelled.
- **Proposed solution:** Use a suspend-aware result helper that captures ordinary `Exception` failures and rethrows `CancellationException`/fatal `Error` subclasses. Use `withTimeoutOrNull` at addon/source boundaries so the configured local timeout still produces an empty result but parent cancellation propagates.
- **Risk:** Incorrect timeout placement could change request budgets or cause source failures to cancel the full search; preserve existing timeout values and ordinary-failure fallback semantics.
- **Dependencies:** Search job ownership, addon/source timeout constants, remote library state, Spotify importer and local media repository.
- **Tests:** Verify success, ordinary exception-as-failure, cancellation propagation and fatal `OutOfMemoryError` propagation. Run the full Android unit/lint/instrumented/emulator/dev-APK/R8, Native LoopMix, Server and GitGuardian checks.
- **Status:** Fixed in PR #160, merged as `34c835867be2e067ef457d7963df87640795166f`. MainViewModel suspend data/search operations now preserve parent cancellation and fatal JVM errors while retaining ordinary-failure fallback behavior. Addon/source timeout handling preserves the existing timeout budgets. Regression tests cover success, recoverable exceptions, cancellation and fatal errors. The complete required CI passed before merge; main Check #806 also passed.
## Phase coverage snapshot

| Phase | Scope | Current state |
|---|---|---|
| 1 | Release/update infrastructure | Deferred to the very end; AUD-001–003 pending |
| 2 | Native audio / LoopMix | Core hardening merged; automated native regression coverage retained; hardware-specific output validation is excluded from this programme scope |
| 3 | Security / credentials | Core credential/backup hardening, automated recovery tests, #154 account-switch cancellation and #156 single-account sign-out cleanup are merged and fully CI-verified; device-specific Keystore/restore behavior is not claimed as verified (AUD-057, AUD-058) |
| 4 | Playback lifecycle and reliability | Core lifecycle/recovery hardening merged; #120–#123, #128, #129, #131, #132, #139, #141, #146, #147, #148, #151 and #155 are merged; remaining PlaybackService/CrossfadeController decomposition is substantial (AUD-049) |
| 5 | Network/source integrations | Core source/network hardening and the latest cancellation fixes are merged and CI-verified; #158 and #160 close AUD-060 and AUD-061. Remaining work is the broader Canvas/HTTP transport, timeout, response-bound and source reliability review. |
| 6 | UI / Compose performance | LazyList/reduced-motion fixes and #122, #124, #127, #135–#137, #140, #142, #143, #149, #150 and #152 are merged; broader UI decomposition and measured performance remain outstanding (AUD-050) |
| 7 | Listen Together server | Repository implementation merged and automated CI-verified (PR #100; AUD-016, AUD-032–AUD-035 Fixed); live deployment configuration remains an operational follow-up |
| 8 | Build / dependencies | AGP 9/API 37 migration, Gradle/Kotlin toolchain update, version catalog, Bluetooth telemetry mapping #134 and source-encoding policy #151 are merged; source/devDebug footprint review closed (AUD-047); minified/release package comparison remains a Phase 1 follow-up; AUD-039/AUD-041 residual diagnostics remain |
| 9 | Testing / CI | Main Check #806 on `34c835867be2e067ef457d7963df87640795166f` passed Android unit tests, shared KMP host tests, lint, API 35 emulator instrumented tests, dev APK/R8, Native LoopMix and Listen Together Server. PRs #157, #158 and #160 are merged and close AUD-059–061. Continue targeted regression coverage, controlled lint-baseline reduction and a fresh source/test inventory (AUD-018, AUD-039, AUD-051). |
| 10 | Cleanup / documentation | **Closed:** latest source-tree inventory and devDebug APK footprint measured; asset references and ONNX delivery verified; no unjustified assets/dependencies removed; repository docs checked; all branch refs classified, with unmatched refs retained safely (AUD-047, AUD-052). Minified/release package comparison and branch-ref deletion are explicitly deferred follow-ups, not unverified claims of completion. |

## Update log

- **2026-12-15:** Recounted the recursive source tree on current main `fe0fcb4deb` after PR #156: 807 Kotlin files (566 production, 223 `src/test`, 11 `commonTest`, 7 Android instrumented), 5 Java, 46 C/C++ source/header, 21 Go (13 tests), and 3 native C++ test files. This corrects the pre-#156 inventory, which omitted the two Kotlin files added by the sign-out cleanup.

- **2026-12-15:** Added AUD-061 for cancellation swallowed by MainViewModel suspend data/search operations. PR #160 uses a cancellation-aware `Result` helper across addon/source search, local and remote library loading, listening-history summary, Spotify playlist operations and stream prefetch; per-operation timeout handling remains `withTimeoutOrNull`. Its first corrected head `927ad10f31` preserves the existing addon timeout budget and Check run #800 is underway. Also refreshed AUD-059/#157 after the corrected host-test run passed the new KMP task, and AUD-060/#158 after its Android pipeline advanced through dev APK to R8.

- **2026-12-15:** PR #156 (single-account sign-out party cleanup lifecycle) passed Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian and was squash-merged as `fe0fcb4deb`. Marked AUD-058 Fixed. The latest main Check #795 has Native LoopMix and Server green, with Android still running. Latest Android Release APK run #208 failed at `Validate release signing material`; Gradle packaging and APK upload were skipped. Phase 1 remains deferred, and no signing secrets were modified or unsigned production build added.
- **2026-12-15:** Added AUD-059 and AUD-060. AUD-059 records that the 11 shared KMP `commonTest` files were not attached to an executed compilation; PR #157 opts in to Android host tests and adds explicit shared/sharedUi host-test CI tasks. Its first run exposed a stale Canvas preroll boundary test after production tuning changed to 1.0s; the test now uses the production tuning constant and CI is rerunning on `b6144ad0de`. AUD-060 records cancellation swallowed by suspend `runCatching` wrappers in ListenTogether request operations; PR #158 introduces `runCatchingCancellable` and targeted tests, with Native LoopMix/Server green and Android Check running.

- **2026-12-15:** Added AUD-058 after tracing the single-account `MainViewModel.signOut()` path into `ListenTogether.leaveParty()`. The old cleanup ran in `viewModelScope`, while the separate party token/state is owned by ListenTogether and is not cleared by `AuthStore.signOut()`. PR #156 moves the asynchronous best-effort cleanup to ListenTogether's existing application-owned IO scope and adds tests for ordinary failures, cancellation, and fatal Errors. Its required checks are still running.

- **2026-12-15:** PR #155 (LoopMix fatal build-error handling) passed Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian and was squash-merged as `b79949fc08`. Marked AUD-056 Fixed. Confirmed the merged main tree at `b79949fc08` contains 805 Kotlin files (565 production, 222 `src/test`, 11 `commonTest`, 7 Android instrumented), 5 Java, 46 C/C++ source/header, 21 Go (13 tests) and 3 native C++ regression files. Main Check #789 is in progress; Android Release run #207 again failed at `Validate release signing material`. Phase 1 remains deferred; no secrets were changed and no unsigned production build was introduced.

- **2026-12-15:** PR #154 (account-switch cancellation handling) passed Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian and was squash-merged as `b3785183bf`. Marked AUD-057 Fixed. Refreshed the main source/test inventory to 805 Kotlin files (565 production, 222 `src/test`, 11 `commonTest`, 7 Android instrumented), 5 Java, 46 C/C++ source/header, 21 Go (13 tests) and 3 native C++ test files. Main Check #787 is queued on `b3785183bf`; Android Release run #205 failed at signing-material validation and run #206 is underway.

- **2026-12-15:** PR #150 (hour-aware track duration formatting) and PR #151 (playback source-MIME selection policy) both passed full Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian checks and were squash-merged as `65c3fffd65` and `1d7828eda0`. Marked AUD-053 and AUD-054 Fixed; refreshed AUD-049/AUD-050 line-count baselines and Phase 4/6/8/9 snapshots. Main Check #785 is queued on `1d7828eda0`; the latest completed release run #204 failed at signing-material validation, with run #205 underway.

- **2026-12-15:** PR #152 (Last.fm login error nullability) passed the complete required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Server and GitGuardian checks and was squash-merged as `bbd3e36839`. AUD-055 is now Fixed; the Phase 6 snapshot is updated. Current main Check #782 and Android Release APK run #203 have started on the new main commit.

- **2026-12-15:** PR #148 (Smart Mix beat-grid continuity) and PR #149 (AutoMix static sleeve-share policy) both passed all required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian checks and were squash-merged as `2b6e1776b9` and `ec35446936`. Main is now `ec35446936`; the post-merge Check run #780 was interrupted during Android tests after a subsequent main-branch helper/test commit sequence, so a fresh current-main validation is still required. Production release run #202 failed at `Validate release signing material`; Phase 1 remains deferred, signing secrets were not changed, and no unsigned production build was introduced.

- **2026-12-15:** AUD-056 implementation opened as PR #155. During preparation, the `LoopMixBuildFailurePolicyTest.kt` and helper file were initially created on the default branch because two file-creation calls omitted their explicit branch argument. The helper and five tests are now present on main (`790677c4`, `d880786a`, with unused test imports removed in `743b73e8`); the PR integrates the production `CrossfadeController.beginLoop()` call site. Native LoopMix, Server and GitGuardian are green on PR #155; Android tests are still running. This sequencing mistake is recorded rather than rewriting main history.

- **2026-12-15:** Added AUD-057 after tracing the account-switch suspend cleanup into `ListenTogether.leaveParty()`. `runCatching` and the outer `catch (Throwable)` could suppress cancellation/fatal errors after the durable transition journal was written. PR #154 replaces best-effort party cleanup with a cancellation-aware helper, narrows the enclosing recovery catch, and tests ordinary failures, cancellation, and `OutOfMemoryError` propagation. Its corrected head is `ba751baa77`; GitGuardian is green and Check run #773 is pending.

- **2026-12-15:** Added AUD-056 after tracing `CrossfadeController.beginLoop()` through `LoopMixSession.build()` into the JNI control-call exception bridge. Native `std::bad_alloc` is surfaced as Java `OutOfMemoryError`, but the controller's broad `catch (Throwable)` converts it into a normal-loop fallback. Keep this as a focused playback-stability fix; do not overlap PR #148's active edit to `CrossfadeController.kt`.

- **2026-12-15:** Refreshed Phase 9 source/test inventory at main `ce266df2a0`: 793 Kotlin, 5 Java, 46 C/C++ header/source, and 21 Go files; 216 Kotlin `src/test`, 11 Kotlin `commonTest`, 7 Android instrumented-test, 13 Go, and 3 native C++ test files.
- **2026-12-15:** Reconciled the register to main at `ce266df2a0` after PRs #146 and #147 merged. PR #146 extracted AutoMix visual queue-timeline validation with identity/handoff regression tests; PR #147 extracted beat-marker planning from `CrossfadeController` while preserving downbeat anchoring and normalized marker behavior. Their required Android, Native LoopMix, Server and GitGuardian checks passed. Reviewed active PRs #148–#152: #148 beat-grid continuity policy; #149 static AutoMix sleeve-share policy; #150 hour-aware duration formatting with parser round-trip tests; #151 pure source-encoding metadata precedence; #152 Last.fm nullable error rendering. None is marked fixed before its required CI passes and merge. At last check, #148–#151 had Native LoopMix, Server and GitGuardian green, while Android jobs were still running (unit tests passed for #148/#149; #150/#151 test tasks were running); #152 had GitGuardian, Native LoopMix and Server green, with Android still running. Main Check run #761 had Android unit tests passed with lint underway. Latest Android Release APK run #197 failed at signing-material validation; Phase 1 remains deferred, secrets were not modified, and no unsigned production build was added. Added AUD-053–AUD-055 for the long-track duration mismatch and two focused nullability cleanups. Large-file line counts were refreshed from the recursive main tree; AUD-049 and AUD-050 remain in progress, not declared complete.

- **2026-12-15:** Reconciled PRs #141–#144 after merge. PR #141 extracts bounded-continuation retry backoff from `PlaybackService`, preserving the 2s/5s/15s schedule and success reset; PR #142 extracts the pure near/far LazyList scroll-to-top plan; PR #143 extracts bit-perfect status/API-level presentation mapping. Each implementation PR passed Android, Native LoopMix, Listen Together Server and GitGuardian on its current head before squash merge. PR #144 reconciles this register. The post-merge main Check workflow is running; its Native LoopMix and Listen Together Server jobs have passed, while Android is still executing unit tests. Next work remains call-graph-led Phase 4/6 decomposition and the fresh post-PR-113 Kotlin diagnostic scan for AUD-039. Phase 1 remains deferred to the very end; no unsigned production APK build was added, and physical-device verification remains outside the approved completion scope.

- **2026-12-14:** Reconciled merged PRs #139 and #140 and the next active workstreams. PR #139's Android Auto browse-context registry and PR #140's settings search matcher both passed Android, Native LoopMix, Listen Together Server and GitGuardian checks before squash merge. PR #138's post-merge Check workflow subsequently passed Android, Native LoopMix and Listen Together Server. PR #141 extracts bounded-continuation retry backoff from `PlaybackService` with tests for the unchanged 2s/5s/15s sequence, exhaustion and success reset; PR #142 extracts the pure near/far LazyList scroll-to-top plan with boundary tests; PR #143 extracts bit-perfect status/API-level presentation mapping with precedence tests. All three implementation PRs remain subject to current-head Android, Native LoopMix, Listen Together Server and GitGuardian checks before merge. AUD-039 now records PR #113 as merged and calls for a fresh warning count after that cleanup. Phase 1 remains deferred to the very end; no unsigned production APK build was added, and physical-device verification remains outside the approved completion scope.

- **2026-12-14:** Reconciled PRs #132–#140. PR #133's documentation reconciliation merged. PR #132's crossfade analysis-state policy, PR #134's Bluetooth telemetry mappings, PR #135's player artwork gradient-blur helper, PR #136's lyrics lookup/provider coordinator and PR #137's frosted library menus were squash-merged after all required Android unit/lint/API 35 emulator/dev-APK/R8, Native LoopMix, Listen Together Server and GitGuardian gates passed. #132 changes only deterministic status mapping and adds five state tests; #134 preserves the tracker API and makes no codec-selection or routing change; #135 extracts the gradient blur rendering helper without changing the live artwork/TextureView path; #136 retains `MainViewModel`'s observable flows and entry points while moving lookup/provider-selection lifecycle behind a testable coordinator; #137 preserves both menu entry points and presentation behavior. PR #139 (Android Auto browse-context registry) remains open at final Android R8 verification after unit tests, lint, API 35 emulator and dev APK passed; Native LoopMix, Listen Together Server and GitGuardian are green. PR #140 opens a Phase 6 extraction of the settings search matcher and is running its full CI. PR #138 is this documentation reconciliation and its latest commit records the #136/#137 merges and #140 work. These PRs are not marked merged or phase-complete until their current-head checks pass. Physical-device verification remains excluded and Phase 1 release/signing work remains deferred to the end.

- **2026-12-14:** PR #123 (`502c77b`), #124 (`b2bc4e5`), #125 (`0c70970`), and #126 (`090a342`) were squash-merged after every required PR check passed. Their outcomes are recorded in AUD-041/AUD-049/AUD-050 and the Phase 4/6 snapshots. Active follow-up implementation PRs: #127 (player dock-frame state), #128 (crossfade transition policy), and #129 (playback lyrics-settings flow); all remain subject to the full required CI and security checks before merge.

- **2026-12-14:** Merged PRs #123–#126 after all Android, Native LoopMix, Listen Together Server, and GitGuardian checks passed. #123 extracted crossfade mix-preview geometry; #124 extracted the player window-layout policy; #125 reconciled this register with #121/#122 and the approved completion scope; #126 replaced deprecated Bluetooth Bundle access with AndroidX `BundleCompat` while retaining the typed API 33+ parser and older-version reflective fallback. Follow-up workstreams #127 (player dock-frame state), #128 (crossfade transition policy), and #129 (playback lyrics-settings flow) were opened in parallel. Their implementation changes are in separate source files and are subject to the full required CI and security checks before merge. No minSdk or feature-support changes were made. Physical-device verification remains excluded from the approved completion criteria; hardware-specific behaviour is not claimed as verified.

- **2026-12-14:** Phase 4 decomposition continued: PR #120 extracted `CrossfadePositionClock` from `CrossfadeController` and added deterministic tests for player replacement, midpoint anchoring, playback speed, pause, extrapolation bounds, and reset. This PR extracts the immutable transition render-geometry model and tests classic defaults, beat/bar snapping, echo markers, phase lock, and vocal-clash clamping. This is an incremental responsibility split, not completion of AUD-049; PlaybackService and the remaining controller state machines still need separate review. Reconciled AUD-048 as Fixed from PR #118's cancellation-aware updater transport and overlap-ownership tests.

- **2026-12-14:** Phase 10 closeout: refreshed the main tree at `1fd2e679` (1,447 entries, 1,168 blobs, 87,528,501 bytes / 83.47 MiB); confirmed the five SF Pro font files are referenced, ONNX models remain excluded from APK assets and are fetched with size/SHA-256 verification, and the custom ONNX Runtime AAR plus three-ABI native libraries are retained. Reconciled the available PR #116 devDebug artifact by ABI (arm64 90.47 MiB, armeabi-v7a 84.88 MiB, x86_64 92.47 MiB, universal 123.36 MiB); no safe evidence-backed asset/dependency removal was identified. The R8 benchmark task passed, but no minified APK is published by CI; signed-release comparison remains with deferred Phase 1. Rechecked all 122 branch refs against 118 closed PRs: 112 exact merged-PR head matches, nine unmatched non-main refs classified (seven closed/unmerged PR branches and two without a merged-PR match), and no open PRs. No branches were deleted because the available GitHub connection has no branch-delete operation. Checked the three tracked project documents for stale deployment naming and TODO/FIXME markers; no actionable stale documentation issue was found. Phase 10 review is closed; branch deletion and minified/release package comparison remain explicitly scoped follow-ups, not silently claimed as completed.

- **2026-12-14:** Inspected the PR #116 `muse-dev-debug` artifact rather than treating its archive size as an APK size. It contains four devDebug APKs: arm64 90.47 MiB, armeabi-v7a 84.88 MiB, x86_64 92.47 MiB, and universal 123.36 MiB. Universal APK contents show 50.46 MiB native libraries, 55.42 MiB compressed DEX, and 7.55 MiB compressed font resources; the ONNX model files are absent as intended. These are unminified devDebug sizes, not release baselines. No assets removed.

- **2026-12-14:** PR #116 merged as `611b64f` after Check run 660 (`49278743421`) passed Android unit tests, lint, instrumented-test compilation, all 22 API 35 emulator tests, dev APK assembly, R8, all three native C++ regressions, and Listen Together Server checks. Updated AUD-017/AUD-045/AUD-051 and Phase 9 snapshot to reflect verified CI. Began Phase 10 inventory: main tree at `611b64f` has 1,446 entries and 87,519,664 bytes of tracked blobs; confirmed the 32,193,022-byte ONNX model pair is excluded from APK assets and fetched on demand, while fonts, ONNX Runtime AAR and ABI native libraries require APK-level measurement before any size changes. Counted 121 branch refs; 109 exactly match the head SHA of a merged PR, while ten pre-existing non-main branches need separate review. No branches or assets were deleted. Recorded AUD-052.

- **2026-12-14:** PR #116's AGP 9.3.2 rerun removed the previous lint runtime crash and completed analysis, but exposed 279 inherited lint errors, 763 warnings and 12 hints. The 10 `NewApi` findings and one malformed Spanish percent-format string are deliberately excluded from the baseline and are being fixed; the remaining 268 inherited errors are recorded by issue/message/path in `app/lint-baseline.xml`. Warnings remain visible, and the baseline must not be regenerated wholesale. The same run passed Android unit tests, all three native C++ regressions, and Listen Together Server; lint failure skipped emulator, APK and R8 steps.

- **2026-12-14:** PR #116's first Check run (`49259250166`) passed Android unit tests, all three native C++ regressions, Listen Together Server (vet/race/build/container health), and GitGuardian. The new lint gate exposed an AGP 9.3.1/JDK 17 lint runtime crash in `JavaDocParser` while analysing `FfmpegAudioDecoder.java` (`NoSuchMethodError`), not a source lint diagnostic. Android's AGP 9.3 release notes identify a JDK 17 lint/`JavaDocParser` crash fixed in AGP 9.3.2 (Issue #522845800). Updated the centralized AGP pin to 9.3.2 in PR #116; rerun the full Check workflow before treating AUD-017/AUD-045 as fixed or merging. Emulator, APK, and R8 stages were skipped after lint failed.

- **2026-12-14:** Phase 9 CI execution closeout prepared: add an Android lint gate, execute the existing instrumented suite on an API 35 emulator, run all three native C++ regression programs, and retain failure reports. AUD-017 and AUD-045 are marked fixed subject to this PR's required Check workflow passing. Physical-device/audio/performance verification remains deferred under AUD-018. Reconciled the Phase 8 snapshot after PR #115 merged: AGP/API 37 toolchain migration and version catalog are complete; APK footprint and remaining warning cleanup are still open.

- **2026-12-14:** Reconciled the master roadmap against the current main tree at `6abd745b1091fdc34cfef994b43c9f91f5f2d850`. Updated the source inventory to 757 Kotlin, 5 Java, 46 C/C++ header/source, and 21 Go files; 201 Kotlin unit-test files, 7 Android instrumented-test files, 13 Go test files, and 3 native C++ test files. Confirmed main Check run 618 passed Android, Native LoopMix, and Listen Together Server. A fresh scan of Android job `151467344870` found 48 distinct Kotlin diagnostics (down from 193 originally); PR #113 is addressing seven redundant conversions and its Android job is still running. Confirmed release workflow run `49234888139` still fails signing-material validation; Phase 1 remains deferred. Added AUD-045–AUD-050 for test execution gaps, dependency version drift, asset/APK footprint review, updater cancellation propagation, and remaining playback/UI decomposition work. Rechecked AUD-037 against current Android documentation: AGP 8.13 supports through API 36.1, while API 37 requires AGP 9.1.1 or newer; the current AGP 9.5 line requires Gradle 9.6. Phase 10 remains open; no device validation or unsigned production build was introduced.

- **2026-12-14:** Merged PR #104 (merge commit `e6a3a90b7b2e30f9552fb19866500e4b8193c796`) upgrading `actions/setup-java` to v5 in both workflows. Android, Native LoopMix, and Listen Together Server checks passed; the Android log no longer emitted the setup-java v4 deprecation or Node.js `punycode` warning. AUD-038 marked Fixed.
- **2026-12-14:** Expanded Phase 8 to include warning hygiene after reviewing the Android CI logs. Recorded AUD-038–AUD-041: setup-java v4 deprecation, a 193-diagnostic deduplicated Kotlin warning baseline, the intentional unmatched READ_PHONE_STATE removal guard, and deprecated Android/Media3 integration APIs. PR #104 upgrades setup-java to v5; PR #105 begins low-risk Kotlin, Compose, test, response-body, WebView, decoder, and Bluetooth cleanup; PR #107 migrated playback/session metadata APIs and was merged with all checks passing (`b81181094ee1b091544eac6825c03ebe6699dfb7`); PR #108 configures Git's default initial branch to remove the checkout hint; PR #109 migrates AudioProcessor flush callbacks to stream metadata; PR #110 migrates video-export sequence and bitmap-loader builders; PR #111 propagates deprecation annotations to legacy session/player compatibility overrides; PR #112 removes compiler-proven redundant non-null assertions. These are still subject to CI verification.
- **2026-12-14:** Phase 8 targeted shrinker fix merged in PR #102 (merge commit `21609ca46e5a2b7b849a8b8443b510eaea8fa2d5`). R8 override is now the published 9.1.31 artifact and the minified development benchmark task passed alongside Android, Native LoopMix, Listen Together Server, and GitGuardian checks. AUD-036 marked Fixed. The separate AGP/API 37 and Kotlin Multiplatform migration remains pending as AUD-037; no production signing or live deployment configuration was changed.
- **2026-12-14:** Phase 7 audit closeout merged in PR #101 (merge commit `889c9f64b7e6e763982200459298a7a6d1e58df1`), recording AUD-016 and AUD-032–AUD-035 as Fixed following PR #100's successful automated checks. Live Render configuration/rollout and final device verification remain operational follow-ups.

- **2026-12-14:** Phase 7 implementation merged in PR #100 (merge commit `81fc36ff9fa5d0fa15712f961817b00d25e52d46`). Android, Native LoopMix, Listen Together Server (including Go vet, race tests, build, Docker image build and `/healthz` smoke test), and GitGuardian checks passed on the PR head. AUD-016 and AUD-032–AUD-035 marked Fixed. Live Render settings (including the actual browser origin, if used), production rollout, and final device verification remain operational follow-ups; no live service was changed.
- **2026-12-14:** Added distinct LazyColumn content types for Search's top-track, playable-track, and browse result variants; recorded AUD-031. CI and device verification remain pending.
- **2026-12-14:** Extended the shared reduced-motion gate to Home Top Picks, mood artwork, and sign-in banner motion, in addition to playing indicators; recorded AUD-030. CI and device verification remain pending.
- **2026-12-14:** Added the Reduce Animation preference to the central playing-bars motion gate, preventing decorative 40 Hz row redraws when reduced motion is requested; recorded AUD-029. CI and device verification remain pending.
- **2026-12-14:** Hardened Explore shelf keys against duplicate display titles by using catalogue identity and a uniqueness fallback; recorded AUD-028. CI and device verification remain pending.
- **2026-12-14:** Extended reduced-motion review to the lossless/output-caption shimmer and lyrics loading skeleton. Both now use static presentation when Reduce Animation is enabled; recorded AUD-027. CI and device verification remain pending.
- **2026-12-14:** Extended Phase 6 LazyList review to Home shelves and the account-profile selector. Added stable identity and content types to those collections; recorded AUD-025–AUD-026. CI and device verification remain pending.
- **2026-12-14:** Merged Phase 6 UI/Compose implementation PR #98 (`b474cbcd`). AUD-021–AUD-031 are Fixed after successful Check run 49213279889: Android unit tests, Android instrumented-test compilation, development APK assembly, Native LoopMix regression, and Listen Together Server vet/race/build all passed. This is automated verification only; physical-device validation and before/after frame/CPU/battery profiling remain outstanding.
- **2026-12-14:** Started Phase 6 source-level work on artist-detail LazyList identity/content types, lyrics row identity/content types, reduced-motion handling for the 30 Hz fluid artwork renderer, and cancellation-safe artwork decoding. See AUD-021–AUD-024; implementation is in progress pending CI and device verification.
- **2026-12-14:** Reconciled merged PRs #74, #78, #81, #83–#91, and #93 with their regression-test evidence, including single-flight/cache behavior. PR #90 passed Android unit tests, instrumented-test compilation, and the development APK build (run 49161891330). PR #91 passed the full Android, instrumented-test compilation, and development APK checks (run 49162611303). PR #93 passed Android, instrumented-test compilation, development APK, Native LoopMix, and Listen Together Server checks (run 49163349904). AUD-014, AUD-015, and AUD-020 are Fixed. Phase 5 implementation and its automated checks are complete; final physical-device validation remains deferred to the programme's final pass. Phase 1 remains explicitly deferred to the very end. Phase 7 Render blueprint and Phase 9 CI/device-validation gaps remain open.


### AUD-062 — Listen Together credential generation must fail closed

- **Priority:** P1
- **Category:** Phase 3 — Security / credentials; Phase 7 — Listen Together server
- **Exact file / location:** `server/codes/codes.go`, `server/party/party.go`, `server/protocol/protocol.go`.
- **Problem:** Party-code generation substituted a predictable alphabet character when secure randomness failed. Member ID and bearer-token generation ignored `crypto/rand.Read` errors, allowing incomplete or predictable credentials to be created during an entropy-source failure. Avatar URL validation also relied on a string prefix rather than parsing an absolute HTTP(S) URL.
- **Evidence:** The prior implementations ignored entropy read failures and accepted URL strings without verifying a hostname or rejecting embedded credentials. The new regression tests inject a failing entropy reader and exercise malformed, opaque, hostless, and credential-bearing avatar URLs.
- **Impact:** An operating-system entropy failure could weaken party-code/member credentials or cause duplicate/guessable identities; malformed avatar URLs could cross the protocol boundary.
- **Proposed solution:** Propagate secure-random failures through party-code allocation and member creation, return a bounded service-unavailable error without mutating membership, and parse avatar URLs before accepting them. Preserve existing wire fields and valid HTTP(S) URL behavior.
- **Tests:** Go unit tests for code-generation entropy failure, membership creation atomicity on entropy failure, avatar URL acceptance/rejection, and concurrent presence updates; full Listen Together Server CI including race tests.
- **Status:** Fixed; merged and required automated checks passed.

### AUD-063 — Source linkage failures must not escape the source fallback boundary

- **Priority:** P1
- **Category:** Phase 5 — Network/source integrations; Phase 4 — Playback reliability
- **Exact file / location:** `app/src/main/java/com/music/muse/data/sources/SourceResolver.kt`, `attempt()`.
- **Problem:** Source calls were isolated from ordinary exceptions and coroutine cancellation, but not from `LinkageError`. A source adapter compiled against an unavailable optional method/class could therefore escape the fallback boundary and fail the playback loader instead of allowing another source to serve the track.
- **Evidence:** The source boundary wraps search and stream calls through `attempt()`; it previously caught only `Exception`. New regression cases inject `NoSuchMethodError` during search and `NoClassDefFoundError` during stream opening and verify another backend can still win.
- **Impact:** A single incompatible source/library can interrupt a track even when a healthy fallback backend is available.
- **Proposed solution:** Treat `LinkageError` as an isolated source failure, log its type and cause, continue the source race, and continue to rethrow coroutine cancellation. Do not catch fatal VM errors.
- **Tests:** Source resolver tests for linkage failures during both catalogue search and stream opening, with a healthy backend fallback; full Android unit/lint/emulator/dev-APK/R8 and cross-platform CI.
- **Status:** Fixed; merged and required automated checks passed.

### AUD-064 — Optional AutoMix artwork preparation must fail independently

- **Priority:** P2
- **Category:** Phase 6 — UI rendering / Motion Canvas; Phase 4 — playback transition reliability
- **Exact file / location:** `sharedUi/src/androidSharedMain/kotlin/com/music/muse/ui/player/ArtworkMeshBackdrop.kt`, `prefetchAutoMixArtwork()`.
- **Problem:** The incoming AutoMix cover warm-up launches multiple optional image preparations (mini cover, mesh, blur, palette and full cover). A thrown exception from an ancillary preparation could cancel the coroutine scope and prevent the remaining artwork stages from completing.
- **Evidence:** The mini-cover job is a child of the same coroutine scope and is joined before the full cover is retained; an uncaught child failure propagates through the scope. The new stage wrapper converts ordinary optional-stage failures to a miss while preserving cancellation.
- **Impact:** A failed optional image decode or cache read could discard other successfully preparable artwork and degrade the incoming transition even though its main cover could still be loaded.
- **Proposed solution:** Isolate each optional preparation stage, continue with the remaining stages after ordinary failures, and continue to propagate cancellation when the transition is replaced or disarmed. Keep the same cache keys, generation checks, and visual fallback behavior.
- **Tests:** Unit tests for successful stage results, optional exception isolation, and cancellation propagation; full Android Check including lint, API 35 emulator, dev APK/R8, Native LoopMix, Listen Together Server and GitGuardian.
- **Status:** Fixed; merged and required automated checks passed.


### AUD-065 — Android Auto Recents, Quick Picks and Home caches are not account-scoped

- **Priority:** P1
- **Category:** Phase 4 — Playback reliability; Phase 5 — Network/source integrations
- **Exact file / location:** `app/src/main/java/com/music/muse/playback/PlaybackService.kt`, Recents, Quick Picks and Home browse caches and their snapshot methods.
- **Problem:** These three caches retain timestamp/data pairs without the account cookie used to fetch them. Their snapshot methods return cached rows without validating the active account. A fetch can also finish after an account switch and repopulate a cache with rows from the previous account.
- **Evidence:** The current implementation of `cachedRecentsSongs()`, `cachedQuickPicksSongs()`, `cachedHomeFeed()`, `snapshotRecents()`, `snapshotQuickPicks()`, and `snapshotHome()` did not carry an account identity. The adjacent Liked Music and playlist-card caches already track the Innertube cookie, demonstrating the intended account boundary.
- **Impact:** Android Auto may show stale personalized rows after switching accounts on the same running service. An in-flight response may publish data after its account is no longer active.
- **Proposed solution:** Use account-bound in-memory cache entries; invalidate values and failure cooldowns when the active cookie changes; reject results whose request cookie no longer matches; cache successful empty results separately from failures; and bound repeated Quick Picks failures with a cooldown. Preserve cancellation propagation and existing browse TTLs.
- **Tests:** Account cache unit tests for account changes, switching back, stale snapshots, in-flight old-account results, successful empty responses, failure cooldown expiry, and cooldown isolation. Full Android Check and cross-platform CI.
- **Status:** Verified and merged — PR #183 merged on 2026-12-17 after the full Android Check, Native LoopMix, Listen Together Server and GitGuardian checks passed.

### AUD-066 — Music-only playback does not use installed addon audio matching

- **Priority:** P2
- **Category:** Phase 4 — Playback reliability; Phase 5 — Network/source integrations
- **Classification:** Behavioral/reliability improvement; not dead code and not evidence of the reported multi-minute buffering cause.
- **Exact files / location:** `app/src/main/java/com/music/muse/playback/PlaybackService.kt`, `app/src/main/java/com/music/muse/data/sources/SourceResolver.kt`, `app/src/main/java/com/music/muse/playback/MusicOnlyPlayback.kt`, and `shared/src/androidSharedMain/kotlin/com/music/muse/data/sources/TrackMatcher.kt`.
- **Current MUSE behavior:** Music-only conversion asks YouTube Music for an audio version. The normal addon stream resolver is separate and does not expose an addon metadata-only audio-match path to this conversion.
- **Comparative evidence:** BitChord main at `7fea3d11b6e76d142ff78ce36fd24034c820cac0` concurrently searches YouTube Music and enabled addons for a music-only row, accepts strict official-audio matches for video uploads, and gives addons a bounded preference window of 400 ms after a valid YouTube answer.
- **Expected behavior:** An enabled addon may supply the catalogue audio row when it confidently matches the selected music video, without allowing an addon request to extend the existing 15-second overall hold.
- **Proposed change:** Search active addons concurrently using MUSE's own `TrackMatcher` and source ordering; reject video rows; preserve `CancellationException`; let a fast addon answer win or allow only a 400 ms preference window after a valid YouTube answer; cancel the unused lookup; and memoize positive and negative addon attempts only for the same ordered active-addon set.
- **Safety:** Keep stream resolution, source validation, credentials and addon authentication unchanged. Do not copy BitChord's auth protocol. Do not treat this feature as a proven fix for the user's 10–15-minute buffering report.
- **Verification:** Unit tests for exact video-to-audio matching, invalid video candidates, query fallback, parallel source cancellation, bounded preference, failure isolation, addon-list invalidation, and the full Android/KMP/native/server CI matrix.
- **Status:** Verified and merged — PR #187 merged on 2026-12-17 after full Android, Native LoopMix, Listen Together Server and GitGuardian checks passed.

### AUD-067 — Playback diagnostics do not isolate player startup latency from stream resolution

- **Priority:** P1 — diagnostic gap for the reported long-buffering incident
- **Category:** Phase 4 — Playback reliability; Phase 5 — Network/source integrations; Phase 9 — Testing/observability
- **Classification:** Observability gap, not a confirmed runtime defect.
- **Evidence:** MUSE's `StreamResolver` already emits per-strategy and total resolution timings. `PlaybackService` had no matching measurement from the active player's media-item transition through `STATE_READY` to the first `onAudioPositionAdvancing` event. These represent separate stages and must not be collapsed into one resolver number. The current player data-source path also wraps YouTube/source resolution in `RESOLVE_TIMEOUT_MS = 120_000L`; non-permanent errors fall through `PermanentAwareLoadErrorPolicy` to Media3's default retry behavior, and `recoverFrom` allows up to `MAX_RECOVERIES = 2`. The shared resolver walk outlives an individual caller timeout and is coalesced per video ID. This is a multi-layer retry/wait budget worth measuring, not evidence that all budgets are necessarily spent on every track.
- **Expected behavior:** For each actively selected media item, diagnostics should record monotonic elapsed time to player readiness and to audio-position advancement, correlated by media ID.
- **Proposed solution:** Add a bounded in-memory timing state machine; start it after the service's active-player transition (excluding internal quality swaps), record the first ready event, and close it on first audio-position-advancing. Emit only durations and media ID through existing TrackLog redaction. Keep it off the audio render callback.
- **Measurement interpretation:** Compare `PLAYBACK_STARTUP` events with `StreamResolver` per-strategy and total timings. A long resolver interval points to URL/source discovery; a short resolver interval and long transition-to-ready interval points to player preparation/buffering; a long transition-to-audio interval after ready points to output start / load-control behavior. These are diagnostic brackets, not a claim that the timing alone proves the root cause.
- **Tests:** Deterministic monotonic-time tests for READY and audio-start intervals, duplicate READY callbacks, repeated transitions, missing transition events, bounded retention, and invalid deltas.
- **Status:** Verified and merged — PR #191 merged on 2026-12-17 after full Android, Native LoopMix, Listen Together Server and GitGuardian checks passed.

### AUD-068 — Automatic update checking is disabled and releases do not publish installable APK assets

- **Priority:** P1
- **Category:** Phase 1 — Release/update infrastructure
- **Classification:** Confirmed configuration and release-contract gap.
- **Evidence:** `AppUpdateChecker.LATEST_RELEASE_URL` is blank, so `check()` returns before querying GitHub. The current latest release is `v1.11.0` and contains only model files, while `.github/workflows/android.yml` builds the signed production APKs as workflow artifacts and does not publish them to the release. The APK selector expects the `Muse-` prefix, while the default AGP APK names do not use that prefix.
- **Expected behavior:** The updater should query the project's published latest release, select a signed installable ABI APK (or universal fallback), and verify the published asset size/digest before installation.
- **Proposed solution:** Use the repository's official GitHub Releases latest API endpoint; normalize the signed universal and ABI APK names to the configured `Muse-` prefix; verify each APK signature in CI; upload assets to an existing release when a release is published, with a manual dispatch option for an existing tag; and require the tag version to match the app's version.
- **Safety / blocker:** The release-signing workflow currently fails its keystore password validation. No secret was changed and no unsigned APK is published. Update discovery and asset publishing are implemented here, but a signed end-to-end release remains blocked until the repository's signing credentials are corrected and a release run succeeds.
- **Tests:** URL contract, ABI preference, universal fallback, uploaded-state filtering, unrelated-asset rejection, and empty-asset handling; production APK normalization and `apksigner verify` in the release workflow.
- **Status:** In progress; implementation and CI tracked in the associated pull request.

### AUD-069 — Stream resolver timings disappear when a stage fails or is cancelled

- **Priority:** P1 — diagnostic gap for long-buffering reports
- **Category:** Phase 4 — Playback reliability; Phase 5 — Network/source integrations; Phase 9 — Observability
- **Evidence:** `StreamResolver.timed` previously emitted `TIMING` only through `block().also`, so any failed or cancelled InnerTubeX, probe, HLS or NewPipe stage had no elapsed-duration line.
- **Impact:** The longest failing stage can be absent from the timeline, making it difficult to distinguish a slow source request from repeated failure/recovery and player preparation.
- **Proposed solution:** Emit a monotonic duration from a `finally` path and classify the outcome as success, failed exception type or cancelled, while rethrowing the original exception unchanged.
- **Tests:** Deterministic host tests for successful return, failure identity, cancellation identity and invalid monotonic deltas.
- **Status:** In progress; PR #198 implementation and full CI verification tracked separately.
