# Third-party spatial audio notices

MUSE uses **libspatialaudio** by VideoLabs for its optional headphone binaural
renderer. The source is pinned in `app/src/main/cpp/CMakeLists.txt` to commit
`d149ed9744fd399b835c6f2920511f8cbcfce5ea` (upstream version 0.4.1).

- libspatialaudio is licensed under LGPL-2.1-or-later; the full upstream
  license is included beside this notice.
- The built-in MIT HRTF implementation and its data are credited to Aristotel
  Digenis, with HRTF data credit to Bill Gardner and Keith Martin, and are
  licensed under the MIT license as noted in the upstream source; its license text is
  included in `MIT-HRTF-LICENSE`.
- MUSE enables the bundled MIT HRTF and disables libmysofa/SOFA support. No
  external HRTF dataset is downloaded or bundled.
- The renderer is dynamically linked. The Kotlin DSP chain retains a lightweight
  fallback for unsupported sample rates, unavailable native code, external
  speakers and mono speakers.

Upstream: https://github.com/videolan/libspatialaudio
