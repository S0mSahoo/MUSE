# Playback architecture and lifecycle

This note records the ownership boundaries for the Android playback path. It is
intended to make changes to buffering, queueing, output routing and service
lifecycle safer without moving policy into the audio callback.

## Runtime ownership

| Component | Owns | Must not own |
|---|---|---|
| PlaybackService | Android MediaLibraryService lifecycle, active/standby ExoPlayer pair, service-scoped jobs, session construction, route-change orchestration, notification/controller integration | Stream catalogue policy, cache writer lifetime, queue ordering rules |
| StableSessionPlayer | The stable Player facade exposed to MediaSession; delegates commands/events to the current session player across deck swaps | ExoPlayer construction or stream resolution |
| SessionPlayer | Session command policy: party deferral, Cast routing, user intent, transport and queue command translation | Decoder and cache ownership |
| CrossfadeController | Transition state machine, standby preparation, two-deck gain automation, AutoMix/LoopMix lifecycle and transition visuals | Android service teardown or MediaSession ownership |
| QueueCoordinator / QueueTimeline | Queue-tier invariants, deterministic ordering, pruning, replay and jump plans | Stream resolution or audio-device policy |
| AudioCache / AudioCacheWorkCoordinator | Process-wide SimpleCache, prefetch/analysis writers, eviction and clear fencing | Current-player selection or queue semantics |
| StreamResolver | YouTube extraction, resolved-URL cache and single-flight resolution per media ID | Queue mutation |
| SourceResolver | Addon/source matching, candidate ranking and bounded source races | AudioTrack ownership |
| DirectSourceGate | Direct Source Stream admission window and one shared addon lookup per media ID | Player lifecycle; its window and outstanding lookups must be reset when the owning service is destroyed |
| Per-player audio processors and sinks | DSP/filter state and output state for the physical player that owns them | Shared mutable filter state between the two players |
| BitPerfectOutput | Process-wide exclusive DAC/transport ownership and device-level status | Queue and track transitions |
| CastPlayback / PartySync | Remote speaker reconciliation and shared-party playback coordination | Local decoder ownership |

## Threading and blocking boundaries

- ExoPlayer and MediaSession mutations are made on the service/player application
  looper. Expensive queue-item construction is moved to Dispatchers.Default
  before the resulting list is applied on the player looper.
- ResolvingDataSource.Resolver and cache-backed DataSource.open are synchronous
  Media3 loader-thread boundaries. The runBlocking calls there are intentional
  bridges to suspending resolver APIs; they must remain off the main thread,
  have bounded network waits, and allow loader interruption to cancel the wait.
- UI, service callbacks and audio processors must not introduce new
  runBlocking calls. In particular, no network lookup belongs in an audio
  render callback.
- Cancellation means the owner no longer wants the work. Cache prefetch,
  analysis, lyric lookup and service-scoped resolution must rethrow
  CancellationException rather than continuing the rest of a stale batch.

## Lifecycle invariants

1. player is the current session deck; spare is the standby deck. Their
   processor roles move together at handoff.
2. Only the deck currently exposed by the session owns audio focus and
   handleAudioBecomingNoisy. The standby must not compete for focus.
3. The StableSessionPlayer identity does not change when a crossfade or
   version/output handoff replaces the delegate.
4. Output reconfiguration waits for an active transition to settle. It builds
   and prepares replacement decks before retiring the old pair. If replacement
   construction/configuration fails, the existing pair is restored and resumed.
5. Service destruction cancels service-owned work, releases both decks and
   resets the process-wide Direct Source admission window/lookups. It also
   cancels both ordinary queue prefetch and Direct Source prefetch. The
   process-wide audio cache and stream resolver caches remain owned by their
   own components.
6. Playback recovery is single-flight per current media item. A delayed retry
   or skip must still own its recovery ticket and the same item must still be
   current before it mutates the player.
7. Cache clear fences new writers, cancels and joins registered writers, then
   removes cache resources. A cancelled writer must not be reported as a
   successful prefetch operation.

## Existing deduplication boundaries

- StreamResolver coalesces concurrent URL resolution for a media ID.
- DirectSourceGate coalesces addon lookups for a media ID.
- AudioCacheWorkCoordinator tracks cache writers and coordinates them with
  cache clear.
- PlaybackRecoveryState coalesces duplicate Media3 error callbacks and
  invalidates delayed work when the current item changes.

## Validation boundary

Unit tests cover queue, cache-writer, output-policy, transition, recovery and
admission-window rules. Instrumented renderer/Keystore lifecycle tests and
physical audio-device checks are grouped into the final consolidated device
validation, rather than being repeated at every implementation phase.
