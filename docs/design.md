# Kaede Gallery design

This document records the implementation contract for the repository. The
approved Kotlin Multiplatform / Compose Multiplatform migration brief is the
source of truth for the target architecture and migration phases. Flutter was
the historical compatibility reference for Phase 13; that acceptance gate has
passed and Flutter is no longer an active application or delivery path. Report
other conflicts instead of silently overriding either contract.

## Purpose and scope

Provide an offline gallery for media and metadata in an Obsidian Vault,
targeting Linux, Android, and Windows Desktop. Physical Windows execution was
not included in Phase 13 acceptance; that historical test boundary is not a
statement that Windows is unsupported.
Rust owns parsing, scanning, indexing, filtering, and image thumbnails. Kotlin
Multiplatform and Compose Multiplatform are the target application and shared
UI layers; Android and desktop integrations remain platform-specific. The
Vault is always read-only.

The application must not edit, create, delete, or move Vault files; render
Markdown; synchronize data; automatically access the network; send telemetry,
ads, or crash reports; or generate/tag images with AI. Only fictional test
notes and media may be committed.

## Architecture and migration phase order

Target dependency direction:

```text
Compose UI -> Kotlin state/repository -> Rust FFI facade -> gallery-core -> gallery-parse
```

Dependencies point downwards only. `gallery-parse` is pure parsing without
filesystem I/O. `gallery-core` does not know about Kotlin, Compose, or the FFI
facade. Common Kotlin code owns domain-facing models, repositories, state,
settings, navigation, and shared UI. UI calls Rust only through a repository
and a coarse-grained FFI facade; Composables do not call bindings directly.
Platform-specific behavior is injected behind platform capabilities. Android
SAF and Media3 remain separate from desktop filesystem, window, and video
integrations.

1. **Complete (historical):** Rust parser, core, CLI, fictional fixture
   generator, and initial benchmark.
2. **Complete (historical):** Flutter/Linux gallery list with native
   video-frame thumbnails.
3. **Complete (historical):** Viewer, details, Obsidian links, and video.
4. **Complete (historical):** Android, including Storage Access Framework
   support.
5. **Complete (historical Flutter delivery; retired in Phase 14):** Windows x64
   builds previously used a manual GitHub Actions workflow. The KMP replacement
   now provides Windows-host JVM tests, Compose Desktop packaging, and a manual
   release-attachment workflow. Windows Desktop is a supported runtime target.
6. **Complete:** Rust Core readiness. The Rust API, safety, tests, limits, and
   performance baseline have been audited; the Kotlin-facing facade contract
   is documented. Reuse existing functionality instead of duplicating it.
7. **Complete (foundation):** Add Kotlin Multiplatform / Compose Multiplatform
   modules and build/test infrastructure while retaining the Flutter app.
8. **Complete for shipped KMP targets:** Generated Kotlin bindings sit behind
   the read-only repository API. Android and desktop JVM builds pass, and the
   Windows-host JVM ABI and distributable have passed CI. The separate
   `mingwX64` library is not used by the Windows Compose application.
9. **Implemented; parity acceptance tracked in phase 13:** Gallery, Search,
   Filter, and Viewer use shared Compose UI with immutable state, paging, and
   stable keys.
10. **Implemented; parity acceptance tracked in phase 13:** Shared settings,
    localization, theme, and Material 3 Expressive presentation use private
    app data and do not write into the Vault.
11. **Implemented and fixture-accepted:** Android SAF and lifecycle
    integration use the Android-native video backend. The 2,000-note
    unchanged-scan target is met on the tested device/provider with the shared
    bound; see `docs/performance-history.md`.
12. **Implemented; runtime acceptance is target-specific:** Linux uses desktop
    filesystem/window/video integrations. Windows Desktop is a supported
    runtime target; Windows-host JVM packaging and tests pass CI, including the
    embedded-mpv platform-selection path. Physical Windows execution was not
    included in Phase 13 acceptance.
13. **Complete (acceptance gate passed):** Cross-platform functional parity,
    security properties, build/release paths, and performance evidence have
    been checked against the documented fictional fixtures and target-specific
    acceptance plan.
14. **Complete:** Flutter/Dart application sources, the old Cargo bridge, and
    retired build/release paths have been removed. Kotlin Multiplatform /
    Compose with the Rust parser, core, and UniFFI is the active application
    path. Nix defaults, Gradle dependency locking, Android/Linux release
    scripts, Windows packaging/workflows, license assets, and active developer
    documentation target this implementation. Linux, Android, and Windows
    Desktop are supported runtime targets; Windows JVM build/package checks
    have been exercised. The Phase 13 acceptance record below does not include
    physical Windows execution. Linux x86_64 and AArch64
    packages are available, including the x86_64-hosted `aarch64Cross` path
    that cross-compiles the Rust FFI and assembles a target-native runtime
    without executing target binaries. Android debug and Linux AArch64 optional
    builds are manual-only; local builds remain the default. The owner closed
    Phase 14 by approval on 2026-10-12. This records completion of the
    migration phase, not the current availability of release assets.
15. **Future platform:** Keep the common architecture extensible to macOS and
    iOS. iOS external Vault access remains blocked on a separate design
    decision; do not imply it is supported by this migration.

Implementation for shared UI, settings, Android, and desktop is present.
Phase 13 acceptance and Phase 14 migration/owner-approved closure are recorded
below as historical evidence. GitHub Actions run Windows tests/package checks
on push and pull request, with Android debug and Linux AArch64 optional build
artifacts available only through manual dispatch. Local builds remain primary,
and the optional workflow does not sign or publish Android releases.
Full Actions-only production release is not implemented: the signing flow uses
the release owner's local KeePassXC database. See `docs/releasing.md` for
release procedures. Verify the public GitHub Release and its actual assets
before documenting release availability. Flutter and Dart are not active
application, build, or release paths.

### Phase 13 acceptance status

Phase 13 acceptance compared observable behavior on the same fictional Vault
and settings fixtures; it did not require pixel-identical rendering. At that
time the Flutter app and tests were the reference. That acceptance gate passed,
and KMP is now the maintained application.

**Owner-approved exception (2026-10-07):** GNOME wallpaper interaction testing
is excluded from Phase 13 acceptance and may be checked or fixed after this
phase. Do not change the host desktop wallpaper during development or
acceptance. This exception applies only to the GNOME wallpaper interaction; it
does not waive other Linux desktop, Android, Windows, or parity checks.

| Area                                                                         | Evidence                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 | Status                                                                                                                                   |
| ---------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| Rust parsing, indexing, filtering, and FFI                                   | Workspace tests pass against fictional data; Vault immutability and bounded SAF scan behavior are covered.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               | Verified                                                                                                                                 |
| Shared gallery, search, filters, paging, settings transfer, and note details | KMP state, codec, and UI tests pass; Android API 36 fixture checks cover gallery/search/detail navigation and settings transfer. A disposable 30-note fictional SAF fixture confirmed indexed jumps, backward paging, and filter clearing. Settings-transfer fixtures cover Flutter `showItemCount`, the separate KMP tile-count preference, and older KMP v1 exports. The details panel now expands from 40% to 90% over 220dp and unzoomed media-area vertical drags forward to its scroll state. A post-change API 36 check with an unzoomed fictional image confirmed vertical swipes over media expand and collapse the details panel; JVM tests cover the exact density-scaled threshold and hidden/fullscreen/video/zoom suppression. New Flutter and KMP repository-adapter tests independently read the same read-only `testdata/dummy-vault` with temporary private index/cache data and assert matching 12-note/1-warning scans, `note-000000.md` details/image, and `source/rating/safe` filtering. Both tests pass in the pinned Nix development shell. The API 36 side-by-side acceptance run then used the same disposable fictional Vault in Flutter and KMP: both showed the same two gallery notes and matching note 000004 details (title, date, visible tags, body, and related targets). It exposed KMP's missing hidden-tag handling and duplicate link labels; KMP now honors persisted hidden prefixes and uses the same human-readable link labels; Android and Desktop also avoid upscaling the fixture's 1×1 image, matching Flutter's natural-size rendering. These changes are covered by new JVM tests and the rebuilt, rechecked acceptance APK. Search/filter/paging/settings transfer retain their existing automated and target-specific coverage; this run directly compared gallery and note details. | Repository fixture and recorded Android gallery/detail runtime parity verified                                                           |
| Android SAF, media, and performance                                          | API 36 fixture checks cover SAF selection, image and video display, navigation, and private-index reuse; the 2,000-note scan and scroll measurements are recorded in `docs/performance-history.md`.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       | Verified for the recorded device, provider, and scenarios only                                                                           |
| Linux Compose Desktop                                                        | An earlier packaged-launcher Xvfb smoke test with fresh private app data covered fictional Vault selection, gallery, note detail, fullscreen, file-manager reveal, and external image open. On Niri/XWayland, the owner-confirmed resize check found and fixed black margins by synchronizing X11 client geometry with AWT and Compose window state while accounting for AWT insets; JVM tests cover the inset conversion and the 540×720dp (3:4) minimum window size. Linux Vault selection now calls `org.freedesktop.portal.FileChooser.OpenFile` with directory mode; on the current Niri host, the portal returned a request handle and displayed its GTK picker. The owner subsequently confirmed end-to-end selection of the fictional Vault through the Compose UI and GTK portal on this host. Settings import and export also use the system portal's `OpenFile` and `SaveFile` methods, with Swing fallback only when a portal request cannot be started; parameter and path-resolution JVM tests cover those integrations. JVM tests cover request construction, request/response parsing, and local-directory validation. If the portal request cannot be started, desktop falls back to the Swing directory chooser. Once a Portal request may have opened a dialog, failures are shown in the app instead of launching a second chooser. Direct calls against fictional `media/pixel.png` returned a portal request from `xdg-open` and `()` from `FileManager1.ShowItems`; process inspection showed Koko opening the fixture and Dolphin launched with `--select` for that path. These direct handler calls exercise the current non-GNOME dispatch, but were not clicks through the Compose Desktop UI. GNOME wallpaper interaction is explicitly waived for Phase 13 by the owner-approved exception above; no host wallpaper was changed.                                                                                                                                                                                                                           | Linux Vault selection confirmed through Compose UI; documented Xvfb/handler checks verified; GNOME wallpaper check waived                |
| Windows Compose Desktop                                                      | [CI run 15](https://github.com/hanaretamae/Kaede-Gallery/actions/runs/37635275860) on `bebb37e` passes the Windows JVM test set and `:desktopApp:createDistributable`, and uploads the Windows x64 artifact. Runs 13 and 14 exposed path-handling issues in the new fixture-parity assertion; the final separator-normalized assertion passes on Windows. Physical-device execution remains outside this acceptance plan.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                | Windows-host tests and distributable verified; physical execution excluded                                                               |
| Viewer and platform media actions                                            | Shared KMP viewer retains media-only/detail/fullscreen transitions and forwards unzoomed media-area vertical gestures to the note details. On API 36 with a fictional SAF fixture, typed Open displayed image handlers; wildcard Reveal opened Files at the media folder with `pixel.png` selected; the wallpaper intent displayed the destination confirmation, which was canceled without applying a wallpaper. The offline license screen opened bundled Apache-2.0 text. Desktop resolves media canonically inside the Vault, uses Linux `FileManager1.ShowItems` and Windows Explorer selection, and exposes GNOME wallpaper setting. JVM tests cover image eligibility, Vault containment, desktop resource contents, and file-manager arguments. The earlier packaged Xvfb Compose UI smoke test exercised file-manager reveal and external image opening; current Niri direct handler calls also opened the fictional image in Koko and launched Dolphin with the item selected. The final Android details-gesture threshold/visibility guard was rechecked on API 36 with an unzoomed image and fictional fixture. GNOME wallpaper interaction is waived for Phase 13; it was not exercised and no wallpaper was changed.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       | Android fixture interactions and gallery/detail parity verified; Linux packaged UI/handler checks recorded; GNOME wallpaper check waived |

On 2026-10-07, Rust workspace tests, Flutter's 64 widget tests and analysis,
KMP Rust/settings/UI/desktop JVM tests, Linux Compose Desktop packaging, and
the earlier Android acceptance assembly passed. A fresh `:androidApp:assembleDebug`
also passed with the installed Rustup 1.98.1 compiler and Android targets. The
default Nix `RUSTC` failed that Android build because its standard library is
host-only (`can't find crate for core`/`std`). KMP JVM tests cover the
density-scaled detail-panel geometry, license catalog, and bundled Desktop
license resources; the Android APK and Desktop package contain the offline
license assets. On API 36, the KMP acceptance app
was exercised with two disposable fictional SAF fixtures. The short fixture
verified typed image Open, SAF Reveal selecting `pixel.png`, and the wallpaper
destination prompt (canceled before application). An earlier long fictional note showed media-area swipes expanding and collapsing
the panel, but that check preceded the final threshold conversion and guard. A
fresh API 36 check on the final acceptance APK used a disposable copy of
`testdata/dummy-vault`; on `Fictional note 000004`, a vertical swipe over the
unzoomed image visibly expanded the details panel and the reverse swipe
collapsed it. The exact 220dp threshold and hidden/fullscreen/video/zoom guards
remain covered by JVM tests. The offline license page loaded the bundled
Apache-2.0 text. The installed acceptance app and device fixture were removed
after the check; the separate Flutter release package was not changed.

A Flutter arm64 debug APK was built using a temporary acceptance application ID
and a writable SDK view of the installed Nix Build Tools. On 2026-10-08, the
connected API 36 RMX6688 ran separate Flutter and KMP acceptance builds against
the same disposable fictional Vault copied under Downloads. Both showed the
same two gallery notes and the same note 000004 title, creation date, visible
tags, synthetic body, external link label, and linked note. The live comparison
was gallery/detail-focused; search, filter, paging, and settings transfer remain
covered by their existing tests and recorded KMP fixture checks. No real Vault
was selected or modified. The
earlier Linux Xvfb fixture run covered Vault selection,
gallery, detail, fullscreen, file-manager reveal, and external image opening;
it did not exercise the new GNOME wallpaper action; that interaction is
explicitly waived for Phase 13 by the owner-approved exception above. No
GNOME or Android wallpaper was applied. Windows physical-device testing is not
required by the current plan. KMP's in-app license list is available offline
but groups Maven dependencies rather than matching Flutter's per-package
registry granularity. `cargo fmt --all -- --check` with the Nix rustfmt reported
import-order differences in generated `crates/gallery-bridge/src/frb_generated.rs`;
no Rust files were changed here. New same-fixture Flutter/KMP repository tests cover repository-boundary parity.
The live comparison found and closed two detail-rendering differences: KMP now
applies the shared hidden tag prefixes, shows human-readable linked labels
without duplicate URL/target text, and renders the fixture's 1×1 pixel image at
natural size like Flutter. The updated JVM tests pass and the rebuilt acceptance
APK was installed and rechecked on API 36. The owner confirmed Linux
Vault selection through the portal UI; the earlier packaged Xvfb run covers the
remaining documented Compose gallery/viewer actions. Windows-host CI runs 13 and 14 exposed platform-specific media-path assertion failures in the new fixture-parity test. After changing the assertion to compare a separator-normalized path suffix, run 15 passed the full Windows JVM test set and Desktop distributable packaging; the artifact was uploaded successfully. The pinned Nix development shell provides Flutter, Rust/Cargo, JDK 17, GitHub CLI, KeePassXC, `xdotool`, `wtype`, and `xwd`; it exports explicit `RUSTC`/`RUSTDOC` paths so UniFFI binding generation works under Gradle, but those Nix compiler paths are host-only for Rust Android cross-builds. The installed Rustup 1.98.1 targets were used for the successful current Android debug APK assembly. The 2026-10-07 Flutter and KMP results above are Linux-host results, not Windows-host CI. GitHub CLI authentication is available through the system keyring; Windows-host CI run 15 passed for Kotlin commit `bebb37e`, including upload of the x64 distribution artifact. Phase 13 acceptance is complete for the documented scope; Phase 14 may begin. The GNOME wallpaper exception and exclusion of physical Windows runtime testing remain as recorded above.

The API 36 viewer follow-up also verified that a note opens with its media
controls and details hidden, a media tap reveals the note details, toolbar
actions can be horizontally reached on the device, and full-screen entry and
Escape return to the expected presentation. Escape from the detail view returns
to media-only mode. Together with the 2026-10-08 same-fixture Flutter/KMP gallery/detail check and the recorded fixture, build, and target-specific tests, this closes the Phase 13 parity and acceptance gate.

### Phase 14 migration status

On 2026-10-08, the repository was switched to KMP/Rust delivery: the Flutter app and
`gallery-bridge` crate were removed; the old Windows Flutter workflow, Dart SAF
generator, and Flutter-only Android benchmark harness were retired. Python now
generates the shared Rust/Kotlin SAF limits. `VERSION` is the single app version
source, and the Nix default package plus NixOS/Home Manager modules select KMP.
Gradle dependency capture and the Rust license report now describe the KMP/Rust
graph only. Android IDs remain intentionally distinct
(`com.hanaretamae.vault_gallery` historically and `com.hanaretamae.kaede` for
production KMP); users must reselect the Vault and manually import compatible
settings if desired.

Local verification passed for the Rust workspace tests, formatting, Clippy, and
cargo-deny checks; KMP Rust/settings/UI/desktop JVM tests and Linux Desktop
distributable; Android debug APK assembly; and signed Android release APK
assembly with a disposable self-signed validation key. The validation APK was
verified as `com.hanaretamae.kaede`, signature-valid, and free of network and
broad-storage permissions. Media3's merged `ACCESS_NETWORK_STATE` permission is
explicitly removed because the gallery does not need network state.
`nix build --no-link .#default` passed on x86_64 Linux, including the Gradle
bundle and license installation. `nix bundle --system x86_64-linux` also
produced the self-contained Linux release bundle. The Gradle dependency updater
completed and its JSON output parsed successfully. No user's Vault was used.

**Phase 14 complete (owner-approved closure, 2026-10-12):** The Kotlin
Multiplatform migration and its documented acceptance scope are closed. This
phase record is not evidence that any particular release or asset is currently
published. The owner verified the declared AArch64 Linux Desktop build on
2026-10-09 with
`nix build --system aarch64-linux --no-link .#packages.aarch64-linux.kmpDesktop`
(exit status 0); the exact builder mechanism was not recorded. Windows builds
remain automatic, while Android debug and Linux AArch64 builds can be
dispatched manually as artifact-only jobs; local verification remains the
default.

### KMP implementation and target-acceptance status

The Flutter/Dart-to-Kotlin migration is complete. The active application is
Kotlin Multiplatform / Compose with shared gallery, search, filtering, paging,
settings, note details, and viewer behavior; Rust provides parsing, indexing,
and the FFI. Android, Linux Desktop, and Windows Desktop are supported
application targets. Windows JVM CI and release packaging are configured.
Physical Windows execution was outside the Phase 13 acceptance scope recorded
below; this does not mean that Windows is unsupported. Flutter and Dart remain
only in the historical acceptance record below and are not active application,
build, or release paths.

The common viewer delegates media rendering to a platform capability. Linux
image display is implemented in `desktopApp`;
Android has an application module with SAF selection, bounded staged scans,
private-index reuse on launch, explicit rescan, bounded image decoding, and a
Media3 video player. API 36 device smoke tests verified fixture selection and
reading, indexed position and linked-note navigation, private-index reuse,
gallery-target-prefix editing and rescan, and visible image tile previews. On
2026-10-07, KMP was also exercised through Android's Documents provider with a
dedicated 2,000-note fictional fixture; search, note details, grid paging, and
horizontal action scrolling worked. Viewer controls now respect the status-bar
safe area. Compose scrolling was measured at the device's active 120 Hz mode;
results and explicit SAF rescan timings are recorded in
`docs/performance-history.md`. Android visual/interaction acceptance is
complete for these fixture scenarios. A bounded SAF reader scheduling change
reduced the measured 2,000-note unchanged rescan from 12.7 s to 3.59–3.95 s
with the shared limit of 16 concurrent note reads; these measurements meet
the broad few-seconds target on this device and provider. The app also provides
a confirmed forget-Vault action that removes the private index and releases the
persisted read grant. Its debug APK and Android arm64/x86_64 native libraries
build successfully.
Linux/JVM Compose Desktop packaging is available. Windows x64 and ARM64 release
packaging is configured, with CI verification of the JVM FFI ABI and
application packaging.
Common appearance, gallery-pagination, and gallery-target-prefix settings
models, state, controls, and Android and desktop private-settings adapters are
present. Both platforms now
support versioned, size-bounded settings-file import/export with Vault-safe
destination checks. Theme selection,
pure-black surfaces, platform system-locale fallback, and Android dynamic-color
scheme injection are wired at the shared app boundary.
Rust selected-Vault storage calls and filesystem session open,
initial scan, index reuse on launch, rescan, and disposal are wrapped by typed
Kotlin repositories; an integration test exercises initial scans, index reuse,
and explicit rescan against a temporary fictional Vault. Both Android and
desktop offer a confirmed forget-Vault action.
The `desktopApp` Compose Desktop module provides Linux and Windows/JVM entrypoints,
directory selection, private settings persistence, Rust filesystem indexing,
index reuse on launch, an explicit rescan action, and bounded-resolution image
display. Shared gallery tiles now load bounded image previews through the
platform boundary; only gallery tiles use thumbnails. The viewer decodes the
original image source at a bounded display resolution and shows the expressive
Material loading indicator while its source is loading. Android extracts
scaled video frames through the SAF read-only file descriptor on API 27 and
later, with a bounded
`getFrameAtTime` and resize fallback on older Android versions and when
scaled-frame extraction fails. If `MediaMetadataRetriever` cannot decode a
frame, Media3 `FrameExtractor` is the final fallback, with a 10-second wait
limit and a `Presentation` effect that bounds output dimensions without
cropping. Unsupported codecs still depend on the device's Android media
decoders. Linux Desktop extracts one bounded PNG frame
through FFmpeg for gallery tiles. The same extractor supports Windows when an
`ffmpeg` executable is available on `PATH`; Windows runtime behavior has not
yet been verified. A fictional H.264 video was selected from a dedicated SAF
fixture on an API 36 device; the viewer played it and the gallery tile displayed
its magenta video frame. Desktop video playback uses the embedded mpv child
window on Linux and Windows; Windows runtime playback still requires
independent runtime acceptance. Video player controls and accessibility labels
follow the selected English or Japanese language. Linux starts AWT with the
`on-the-spot` input method style for inline IME composition. The 2026-10-07 KMP
fixture run completes visual acceptance for gallery/search/note-detail
surfaces; media playback and thumbnail behavior were separately smoke-tested
on API 36. Android gallery
thumbnails first request bounded provider-generated previews on API 29+, with
bounded SAF decode fallback, four concurrent thumbnail jobs, a 32 MiB in-memory
decoded-thumbnail LRU, and the existing private disk cache. The memory and disk
caches are invalidated on rescan or Vault removal. Video previews also fall
back across multiple sync-frame timestamps when the first MP4 frame cannot be
decoded. These changes still require a fresh large-media latency benchmark.
Linux and Windows video are rendered in an embedded native child window from a
separate `mpv` process. Linux release bundles include pinned `mpv-unwrapped` and
`ffmpeg-headless` inside the self-contained runtime closure. The release script
verifies both tools in each target closure before packaging. Windows CI
artifacts and release ZIPs include pinned GPL `mpv.exe`/`ffmpeg.exe` in
`tools/` beside `Kaede-Gallery.exe`; these take precedence over `PATH`.
Rust may return Windows extended-length Vault paths (`\\?\`); the desktop
platform layer removes that prefix only for Java path parsing and display,
while passing the original locator to the Rust filesystem repository.
Launch disables mpv user configuration, scripts, subtitle/audio auto-loading,
mpv's OSC, non-subtitle OSD, default input bindings, and automatic sidecar
loading. Linux playback forces mpv's X11 video output so its `--wid` targets
the Swing canvas under XWayland instead of creating a separate Wayland window.
The Linux Nix runtime uses `mpv-unwrapped`, `ffmpeg-headless`, and a Temurin 25
`jlink` image containing the desktop modules, charset and crypto providers,
zip filesystem support, and English/Japanese locale data. Its Java launcher
uses the target Nix runtime loader and libc path so the bundled closure does not
depend on a host-specific ELF interpreter. The build JDK is not part of the
runtime closure. The Linux desktop distribution retains only
Material Icons Extended classes referenced by its shared and desktop Kotlin
sources. Its launcher prepends the pinned `mpv` and `ffmpeg-headless` binaries
to `PATH`. Linux release archives and AppImages are
self-contained `nix bundle` executables whose closure includes those pinned
tools and their runtime libraries; they do not depend on host `mpv` or
`ffmpeg`. The release script checks both tools are in each target package
closure and includes the third-party notices and license texts with the
archive and AppImage. AppImages use the host Fontconfig configuration,
defaulting to `/etc/fonts/fonts.conf` when available, and preserve explicit
`FONTCONFIG_FILE` or `FONTCONFIG_PATH` settings. The launchers also include the
GTK GSettings schema and dconf GIO module required for the accent fallback, so
system appearance does not depend on host `gdbus` or `gsettings` executables.
Japanese and other CJK glyph availability therefore depends on fonts installed
on the host. Desktop video
thumbnails limit ffmpeg to local file input, one
frame, 512-pixel bounds, a
4 MiB output cap, a 10-second timeout, and two concurrent extraction
processes. Desktop playback controls are rendered by Compose rather than
mpv's on-screen display. A private
Unix-domain socket on Linux or a randomized local named
pipe on Windows controls play/pause, seeking, speed, looping, and mute while
mpv supplies embedded video rendering. When video details are expanded, the
viewer preserves at least 240dp for the video surface and controls. Reverse
scrolling returns note content to its top before using any remaining scroll
delta to collapse the details panel. A basic localized About section now
links to the project and license. Windows x64 CI passed for the
current migration branch at commit `076436a`
([workflow run](https://github.com/hanaretamae/Kaede-Gallery/actions/runs/37559570910)).
This verifies the Windows build and packaging path, not execution on physical
Windows hardware or runtime availability of native mpv embedding there.
Android visual/interaction checks are complete for the documented fixture
scenarios. The Phase 13 parity gate passed for the documented acceptance
scope. Phase 14 migrated the build and release paths to KMP/Rust and retired the
Flutter application. The following Android/Windows workflow references and
pending release items describe an earlier migration checkpoint; Phase 14 was
later closed by owner approval. This Phase 13 record is migration history, not
evidence of current KMP behavior or release asset availability. Verify actual
assets on the public Releases page; build procedures are in `docs/releasing.md`.
KMP now supports editing Flutter-compatible tag color and filter-category
rules. The most-specific color prefix is applied to filter options and viewer
tags; category changes are written to private Rust settings and rescan the
index while preserving base note-structure settings. Transfer continues to
preserve the complete tag-settings JSON. Note-structure aliases and note-detail
block order/visibility are editable and applied to the KMP viewer. The parser
now exposes bounded, link-aware post-text-end lines through both Rust FFI
surfaces and both viewer models, and Flutter and KMP render the block according
to configured order and visibility. This resolves the former design/Flutter
contradiction in favor of the documented viewer contract. Visual acceptance
on API 36 is recorded below; Rust parser/core/FFI tests, KMP JVM adapter/viewer tests, the
Android debug APK build, and a connected API 36 launch smoke test pass for this
change. Flutter analysis and full Flutter widget tests pass with the installed
Rust and Flutter SDK links. The recorded 7,806-note and 20,000-note
measurements cover Rust CLI operations only. Android SAF and Compose
frame-time measurements for the 2,000-note KMP fixture are recorded in
`docs/performance-history.md`; the latest measured explicit SAF rescan is within
the broad few-seconds target on the tested device and provider, though this
does not establish performance across all SAF providers. Windows x64 CI passed
on commit `0064076` (see the workflow run linked above); physical Windows
runtime testing is intentionally outside this acceptance plan.

KMP settings transfer now reads and writes Flutter's version-1 JSON appearance
and tag-settings structure while retaining unexposed note-structure fields
verbatim as bounded JSON; supported gallery settings are updated in
place, and the prior line-oriented KMP format remains readable. Settings tests
cover this transfer compatibility, strict validation, bounds, and legacy
imports. KMP exposes Flutter's tag color and category rules, persists category
changes to the private Rust settings document on Android and desktop, and
preserves unrelated note-structure values when applying them. Fresh KMP exports
use Flutter's default tag-color rules and system-accent default, avoiding
changes to those settings on a
Flutter import. KMP also exposes Flutter's included and hidden tag-prefix
rules, persists them in private settings, includes them in transfer JSON, and
applies them to available filter options; oversized exports are reported rather
than written.
KMP's note-structure editor also updates heading/frontmatter aliases, link
resolution, quoted-post-text behavior, note-detail block order, and visibility.
The viewer applies order and visibility to author, post text, memo, related,
and post-text-end blocks; fixed frontmatter fields remain ahead of those
blocks. Media continues to use the platform viewer surface, matching Flutter's
separation.
The KMP viewer now offers an explicit Open in Obsidian action. Android builds
the URI from the selected SAF Vault name and validated relative note path;
Desktop resolves the note canonically inside the selected Vault before
launching the absolute-path URI. Desktop tests cover URI encoding, traversal,
and symlink escapes. The action is visible in the API 36 note-detail toolbar;
the URI was not dispatched because an installed Obsidian handler was not part
of this fixture check.
The KMP viewer toolbar also now derives Flutter-compatible filename title and
author fallbacks, validates HTTP(S) URLs without credentials, and exposes
author-profile, original-page, and copy-URL actions for valid X/Twitter status
links. Shared tests cover URL validation, profile extraction, and metadata
fallbacks. An API 36 fictional-note interaction verified the derived title and
author, all three toolbar actions, and the localized copy confirmation. External
profile and post URLs were not dispatched during the check.

The current parity follow-up maps Flutter's `pagination.showItemCount` to the
KMP loaded-range display without conflating it with tile counts, while retaining
imports of earlier KMP v1 transfer files. Scan warning counts refresh after
successful rescans and the Vault settings expose a privacy-safe warning
explanation. Android media actions now distinguish typed Open, wildcard SAF
Reveal, and supported image wallpaper intents; Linux GNOME wallpaper and
Windows Explorer item selection have corresponding desktop integrations. API 36
fixture interactions confirm Android Open, Reveal, and wallpaper dispatch
through the target chooser/UI without applying a wallpaper. KMP also provides an
offline license list for Apache-2.0, JNA's Apache/LGPL alternatives, and the
Rust/UniFFI report. The list is intentionally grouped and does not yet match
Flutter's per-package dependency registry. The owner-approved Phase 13
exception waives GNOME wallpaper interaction testing; the final Android viewer
gesture path has been rechecked on API 36, with its geometry and suppression
guards covered by JVM tests.
The 2026-10-07 tag-color/category follow-up adds a localized category editor,
strict path/size validation, Flutter JSON round-trip coverage, and private Rust
settings updates on Android and desktop. Category updates preserve other
note-structure fields and rescan the index; a Rust regression test confirms the
new categories override only category rules from the base settings file.

The note-structure follow-up adds validated Flutter-compatible block ordering
and hidden-block settings to KMP transfer and persistence, plus settings
controls and matching viewer behavior for author, post text, memo, and related
blocks. It preserves the Flutter legacy default orders and continues to keep
fixed frontmatter and platform media rendering outside the reorderable content
blocks. Settings and shared-UI JVM tests, Desktop tests, Android compilation,
and debug APK assembly passed; the updated APK was installed and launched on
the connected API 36 device. This launch check does not replace visual or
fixture-based acceptance.

The 2026-10-07 follow-up added a bounded Linux FFmpeg video-tile thumbnail
extractor and a fictional-video extraction test. Kotlin settings/shared-UI and
desktop tests, Android debug APK assembly, and Linux Desktop distribution
packaging pass. The APK was installed and launched on the connected API 36
device; this was a startup smoke check, not a visual/settings interaction test.
The Rust workspace tests, formatting, Clippy, Flutter tests, and Flutter
analysis pass. Current Linux CLI scans of fictional 7,806- and 20,000-note
fixtures indexed the expected eligible subsets with zero warnings; the
measurements are recorded in `docs/performance-history.md` and do not replace
Android SAF or Compose frame-time acceptance. At the time of this checkpoint,
Windows CI had not yet verified the then-uncommitted migration changes.

The settings-transfer follow-up passed all 13 settings tests, shared UI JVM
tests, desktop tests, Android Kotlin compilation and debug APK assembly; Rust
formatting and workspace tests also pass. The updated APK was installed and
launched on the connected API 36 device with its activity resumed. A later
API 36 smoke test selected only the synthetic SAF fixture, exported a valid
version-1 settings file to the device's Documents directory outside the
fixture Vault, imported a modified page size (31), then restored the exported
value (24). The generated export file was removed after verification; no Vault
file was written. A separate video fixture test used only a synthetic note and
generated H.264 clip on device storage; it confirmed SAF video playback and
thumbnail decoding/rendering.
The tag-color/category follow-up passed settings and shared-UI tests, the Rust
workspace suite and Clippy, desktop tests, and Android debug APK assembly. That
APK was installed and launched on the connected API 36 device; no Vault was
selected for this smoke launch.

Recorded local verification snapshot (2026-10-07): Rust workspace tests,
formatting, Clippy, and dependency policy checks passed. Kotlin/JVM tests and
compilation, including generated UniFFI bindings, Android host tests and
Android source compilation, Android arm64 and x86_64 Rust FFI builds, the
Compose Android debug APK, and the Linux Compose Desktop distribution build
passed. The Android
build uses the installed Rust 1.98.1 Android target libraries and Android NDK
clang for native cross-compilation; the Nix-packaged Rust compiler alone does
not include those target libraries. The retired Flutter application also
passed its 62-test suite at that time. These recorded checks validate
compilation and packaging only; shared UI state-holder tests cover
indexed position jumps and loading pages after a jump. A manual Android API 36
device smoke test selected only `testdata/dummy-vault` through the system folder
picker, loaded the fixture gallery, rendered SAF-backed note details and an
image, verified indexed position navigation, opened a parseable but
gallery-ineligible linked note from the detail view, then force-stopped/restarted
the app and confirmed the private index was reused. A subsequent device test
saved an empty gallery-target prefix, rescanned to zero eligible notes, restored
defaults, and confirmed both fixture notes and image tile previews returned.
On 2026-10-07, a separate fictional SAF fixture verified Android H.264 playback
and exposed a note-tile bug: note summaries had no representative-media kind,
so video covers were sent to the image decoder. Rust summaries and the UniFFI
record were updated to carry representative-media kind and availability; note
tiles selected the correct decoder and showed the same missing-media state as
media tiles. The
same device fixture rendered its magenta video thumbnail.
The Android private-settings writer was corrected to validate the canonical
app-private path; the update and rescan succeeded on-device. The fixture hashes
matched the original fictional fixture before and after these tests. This is a
basic device smoke test, not full Android
acceptance or parity/performance acceptance. Windows x64 JVM-host FFI and
distributable packaging had passed CI for the migration revision at this
checkpoint; later migration changes were subsequently verified by the workflow
run linked above. The bounded
SAF staging integration tests verify cancellation preserves the committed index
and removes its temporary scan file. Settings transfer codec and state tests
cover round-trip, malformed input, bounds, and failed imports; desktop transfer
tests also verify vault-contained export is rejected before creating a file.
The embedded-video launch argument test checks the Linux player disables
mpv's user configuration, scripts, and automatic sidecar loading.

Complete and verify one development phase before starting another. Phase 14
and the Flutter/Dart-to-Kotlin migration are complete; no migration acceptance
work remains open. Preserve the target-specific verification limits above and
in the bilingual release guide when documenting platform support.

## Application language

The maintained Kotlin Multiplatform UI supports Japanese and English. System
language is the default: Japanese is selected only when the system locale is
Japanese; all other system locales use English. Users can override this with
System, Japanese, or English in Appearance settings. The selection is
persisted in private app data and never changes Vault contents. Presentation
strings live with the shared Compose gallery, viewer, and settings screens;
keep both locales' string sets in sync. Rust parser/index contracts and
stored user-provided note/category labels are not translated.

Phase 4 delivered a privately sideloaded APK; this does not imply
store-distribution readiness. Android Vault access targets an ordinary
user-selected folder, such as one under
Documents; no Syncthing-specific integration is needed. The current core scans
ordinary filesystem paths, while Android's Storage Access Framework grants
access to document URIs that are not necessarily usable as filesystem paths,
even when the selected folder is an ordinary Documents directory. Android
uses `ACTION_OPEN_DOCUMENT_TREE` with a persisted read-only grant; the native
platform layer enumerates the selected tree and reads bounded note/media
content through `ContentResolver` in batches capped by note count and payload
size, with at most four note reads concurrent per batch. This avoids one
platform-channel round trip per note while keeping memory use bounded. Rust
receives only normalized relative paths and bounded note bytes for
parsing/indexing. Vault files are not copied to app storage; only the
disposable index and thumbnails are stored there.
Media document IDs are resolved beneath the selected tree before opening, and
the SAF path applies document-count, depth, path, note-size, and aggregate-byte
limits. On Android, a successful scan is reused on later launches to avoid
re-reading the whole Vault at startup; the index and scan summary stay in
private app data. The validated relative-path-to-document-URI lookup is also
cached in a private SQLite database, so thumbnails do not need to re-enumerate
deep folder paths after process restart. SAF thumbnails are cached privately
with bounded count and size, and discarded on rescan. Android image reads are
decoded and downscaled natively to display resolution before crossing the
platform channel. On SAF-backed Vaults, video thumbnails use the bundled media
decoder through a validated read-only file descriptor before falling back to
the platform frame extractor. Only the resulting thumbnail is cached in app
data.
SAF note details are loaded on demand by resolving the indexed note's validated
relative path under the selected tree and reading at most 2 MiB through
`ContentResolver`; the bytes are passed directly to Rust for parsing and are
not cached or logged. Media summaries include their parent note path so this
also works when opening a note from the media grid.
Nearby thumbnails are prefetched while scrolling. Rescanning remains explicit,
so users can refresh after changing Vault contents. Keep this behavior
read-only and do not request broad all-files access.
The SAF resource contract is: at most 100,000 entries, depth 64, 32 MiB of
aggregate relative-path bytes, 2 MiB per note, 128 notes and 16 MiB per read
batch, at most 16 concurrent note reads, and 512 MiB of total note content
per scan. The scan-wide content bound is larger than one batch but remains
finite, and scan batches are staged on disk rather than retained together in
memory. Kotlin and Rust must use the generated shared limit; contract tests
must prevent these limits from drifting.
Android performance checks use generated fictional notes/media in a dedicated
test location, never a user's Vault. Record only aggregate duration, peak
memory, cache-hit rate, and frame timings; do not log paths or note content.
The retired Flutter benchmark is historical evidence only and is not an active
KMP measurement. The Linux CLI baseline is not a substitute for Android SAF
or Compose frame measurements.
An explicit “forget selected Vault” action is separate from settings reset. It
requires confirmation and removes the selected Vault URI/path, its private
index and SQLite sidecars, scan summary, document-URI mapping, and thumbnail
cache, then releases its persisted Android read grant. It does not modify the
Vault or remove global appearance and note-structure settings. Report cleanup
or grant-release failures; never report success when either operation fails.
Opening a media item in another application shows the Android `ACTION_VIEW`
chooser and grants read-only access to the selected media document. On Linux,
the file-manager action uses `org.freedesktop.FileManager1.ShowItems` to open
the containing location and select the media item. Android file-manager
selection opens the selected media document with a read-only grant instead of
opening a folder picker.

The maintained UI uses Compose Multiplatform Material 3 Expressive and Material
You. Follow the official Compose Material 3 guidance for semantic color roles,
dynamic color, typography, and shape theming rather than inventing per-control treatments:
https://developer.android.com/develop/ui/compose/designsystems/material3.
The shared UI uses `MaterialExpressiveTheme`, the expressive `MotionScheme`,
and the Material 3 Expressive default shape scale. When system color is off or
unavailable, light and dark schemes are generated from the launcher's maple-leaf
red seed (`#D0342C`) with MaterialKolor's Material You `Expressive` palette and
the 2025 color spec; the Material baseline purple is not used. Android 12+
uses Compose Material 3's platform `dynamicLightColorScheme` and
`dynamicDarkColorScheme` roles when system color is enabled; other platforms
use the same Material semantic roles with their available system accent or the
built-in seed. Expressive components
are preferred: buttons and icon buttons use press shape-morphing `shapes`
overloads, indeterminate loading uses `LoadingIndicator`, switches show a check
thumb icon when on, the gallery app bar uses the title/subtitle slots, settings
groups use `SegmentedListItem` rows separated by the segmented gap, and
single-choice settings (theme, language) and the filter sheet's sort field and
direction use connected `ToggleButton` groups. Dropdown menus (gallery content
switch) use the Expressive `DropdownMenuPopup`/`DropdownMenuGroup` with
segmented item shapes. Viewer media actions expand as an in-layout tonal group
below the toolbar so platform video surfaces cannot clip the menu. Single-choice
menus use `SelectableDropdownMenuItem` with a check icon.
Android and Desktop video controls float directly over/below the video with no
shared panel background: a seek slider above a row of a filled play/pause
button, an elapsed/total time pill, a speed pill with selectable choices
(0.25x, 0.5x, 0.75x, 1x, 1.25x, 1.5x, 1.75x, and 2x), tonal loop and mute
toggles, and a fullscreen toggle. The time and speed pills and each toggle use
distinct Material color roles so playback controls are visually differentiated.
Seeking or
pressing play after playback ends permits replay without maximizing the player.
On Android, the viewer measures the control row inside its central media area
and fits the video into the remaining space so controls remain visible across
video aspect ratios.
Desktop speed choices expand inline in the player scene, avoiding a native
popup above embedded video. Controls wrap at narrow widths. Maximized
video controls initially appear, then animate out after inactivity during playback;
both Android and Desktop keep the same explicit reveal-controls and
restore-window buttons available. Seeking keeps a
stable slider state and preview while dragging, including forward and backward
movement before release. Android renders video
into a `TextureView` so returning to the gallery does not flash a black
surface. Desktop IPC control writes, including seeks, run on a bounded
background queue so a slow player cannot block the Compose event thread.
The Unix-domain IPC reader reads directly from the socket channel so a blocking
read does not hold the stream adapter lock needed by concurrent command writes.
Prefer
Material components for app bars and dropdown menus, modal bottom sheets,
selectable filter chips, grouped detail surfaces, list rows, switches, and
navigation transitions; keep selected states and
foreground/background roles accessible. Android dynamic color is supplied by
the platform; fallback colors and pure black remain legible in light and dark
modes. Current dependency versions are listed in
`kotlin/gradle/libs.versions.toml`: Compose Multiplatform and its Material 3
library are `1.13.0-alpha02`, AndroidX Material 3 is `1.5.0-beta01`, and the
shared icon artifact is `1.7.3`; fallback and desktop portal accent generation use
MaterialKolor `6.0.0-beta01` with the Expressive palette and 2025 color spec.
The Android Compose artifacts require compile SDK 37.1, configured for both
the KMP UI module and Android app. The Android Material 3 dependency raises the
application minimum SDK to 24.

The launcher uses the supplied leaf artwork through Android adaptive-icon
resources. Keep the foreground inside the 66dp mask-safe region:
https://developer.android.com/develop/ui/views/launch/launcher-icons#design_adaptive_icons.

Gallery navigation shows the selected Vault name and item count in the app bar,
without the app name. Notes and media are switched with a dropdown menu at the
top app bar using an icon button; the switch no longer adds a second toolbar
row. The app-bar title and count are leading-aligned. Gallery tiles
prioritize media and show no note title or Vault path; media, memo, and related
counts use `secondaryContainer` / `onSecondaryContainer` icon badges rather
than the error-colored default badge, and videos use an accessible
video icon. Numeric count badges use the brighter `primaryContainer` /
`onPrimaryContainer` roles. The video badge is larger than other tile badges,
uses `tertiary` / `onTertiary`, and sits at the lower right. Tiles use a 3:4
aspect ratio and at least two adaptive columns; users may choose an explicit
column count in Settings, with zero selecting adaptive columns. Search, tag
filters, publication/creation date, and sort
order are available in an adjustable Material 3 Expressive modal bottom sheet.
Its standard drag handle has no popup/highlight treatment, and the sheet supports
partial positions with horizontal window margins and expanded positions with no
horizontal margins. When expanded,
the handle is hidden and an animated circular close button appears to the left
of the heading. The heading remains draggable using the standard sheet gestures;
closing the sheet animates its dismissal.
Tag filters use selectable chips with distinct selected-mode icons, and
categories start collapsed. A category with selected tags or virtual filters
shows their count in a badge immediately before its name; included, required,
excluded, and selected virtual filters count. Expanded tags remain inside their
category's tonal surface. Matching categories temporarily expand during tag
search before restoring the prior expansion state. The filter legend shows
executable note-search terms: `#tag` includes a matching tag (OR), `+#tag`
requires the tag (AND), and `-#tag` excludes it; the older `&#tag` AND spelling remains
accepted. Fuzzy matching can be disabled from Filters; prefixing a word with
`~` forces fuzzy matching for that word, while `=` requires a whole-word match.
Unprefixed words follow the fuzzy-search setting. The setting is presented as a
list row outside and directly below the sort surface. Date-field and sort-direction choices
share one tonal group. Search uses a
rounded filled field without embedded buttons; note-search and clear actions
are right-aligned outside the field, with 56dp actions and 28dp icons to match
the field height. Text entry uses filled Material 3 `TextField` components
with expressive theme shapes. Filter actions use icons, and tag-chip rows use
tight vertical spacing. Vault change and forget
actions are available only in Settings. The app bar uses icon buttons for
filters, item jump, rescan, and settings.
Gallery, settings, and detail-view toolbars share the 64dp small top app bar
height below their platform status-bar insets, with `titleLarge` titles. The
gallery and settings bars use pinned scroll behavior with a transparent
container until content scrolls underneath; only then does the bar use
`surfaceContainerHigh`, independently of the page background. Their color is
derived from the actual list/scroll position so returning to the top restores
the transparent state. The viewer detail toolbar transitions from transparent
to `surfaceContainerHigh` when vertical scrolling expands the details panel or
scrolls its content, and returns to transparent when both return to the top.
The same vertical drag over media and details expands/collapses the panel;
drags over details resize it first, then scroll its content when the panel
reaches its limit. Reverse drags scroll back to the top before collapsing the
panel, avoiding simultaneous remeasurement and scrolling. Toolbar color stays
independent of the black media background.
Adaptive gallery columns use a 200dp minimum tile width in shared UI and a
180px density-adjusted minimum on Desktop, with 12dp spacing and 24dp horizontal
content padding, and keep at least two columns. A fixed count of 1–12 can be
selected in Settings; zero selects the adaptive layout. The shared layout
yields four columns at an 866dp content width; Desktop fits four columns in an
866px window across common display scales.

Settings follows Material 3 Expressive list styling: the page uses the
`background` role in light, dark, and pure-black themes, matching the Gallery
page. The top app bar is pinned (container
`background`, scrolled `surfaceContainerHigh`), and grouped items are
`SegmentedListItem` rows on `surfaceContainer` separated by the segmented gap,
with 16dp group spacing and `titleSmall` primary-colored headings. Rows that
open another page show a 40dp circular tonal icon container and a chevron.
Other item icons have no tonal container. Settings groups have no outline
borders; separation comes from tonal surfaces, segmented gaps, and headings.
Toggleable segmented items retain Material 3 Expressive's default selected
colors and interaction-dependent shape morphing, including switch changes.
Connected single-choice groups use `surfaceContainerLow` and `onSurfaceVariant`
for unselected choices while retaining Material's selected and disabled colors
and checked semantics. The example-note preview uses a one-dp `outline`
frame in both themes. Help guidance is grouped under localized headings and
rendered as native text.
The home page starts with Appearance controls, grouped into Theme (including
system accent and pure black), Language, and Font lists. Appearance also contains
a Gallery list subpage (page size, columns, display switches, and unavailable-media
icons). The remaining groups are Vault (selected Vault
with a change button, scan-warning summary with details and rescan, and a
destructive forget row); Notes (navigation to Note and Tags pages); and About
this app (About, Data — import/export/reset — and Help).
Appearance settings include theme, language, system accent, pure black, and a
font choice between the system family and bundled Google Sans Flex. Selectable
settings choices have identifying icons, and their values are included in
settings persistence and transfer. Google Sans Flex is redistributed under
the SIL Open Font License 1.1, included in the offline license viewer.
The About page presents the 120dp app icon, release version, name, and
description in a separate large `tertiaryContainer` card, with informational
links below.
Theme changes animate every color role with the expressive slow-effects spec.
Pure black applies only to dark mode and changes only the page `background`
role to black. All other surfaces, selection colors, and foreground roles retain
the current Material You scheme, including its accent. This pure-black page
background is an app-specific dark-mode option, not a generated Material color
role. Initial Vault selection
uses saved appearance and system-language preferences; the Vault-selection
screen does not provide direct access to Settings. Settings become available
after a Vault is selected. On launch, restore the saved Vault and open
its session before showing the Vault picker, avoiding a picker flash for an
already selected Vault. Restoration shows a gallery-shaped loading screen with
saved appearance rather than loading inside the Vault picker.
Desktop defers an initial scan until the gallery is composed, then scans before
the first query, once per gallery state holder. Android also holds the first frame (up to
2.5 seconds) until saved settings and the Vault session resolve so an
already-selected Vault opens straight into the gallery. Linux Desktop reads the
standard `org.freedesktop.portal.Settings` `color-scheme` and `accent-color`
settings through GIO's D-Bus API at startup and when the portal emits
`SettingChanged`; it does not require the `gdbus` executable. GNOME, KDE Plasma,
and COSMIC can supply these values through their portal backends. GTK accent is
the fallback through GSettings, with the required schema and D-Bus backend
included by the Linux Nix launchers rather than relying on host CLI executables.
Linux system color is enabled by default, and the accent color seeds a Material
3 Expressive 2025 scheme; users can disable system color in Appearance settings.
Portal absence, unsupported keys, and invalid accent values fall back to the
built-in scheme. The Linux portal integration has not been runtime-tested.

Navigation between the gallery, settings, and nested viewer notes uses
Material 3 Expressive spatial/effects motion specs for its horizontal
transitions; entering the viewer fades in place so its media is centered from
the first displayed frame. Viewer controls and the details panel use the same expressive
motion scheme, including animated layout expansion so the media viewport does
not jump when the toolbar appears. Android predictive-back gestures use
`PredictiveBackHandler` to track left- and right-edge gesture progress and move
the current route before popping the viewer stack; this is a custom route
transition, not a Material 3 component-provided predictive-back transition.
The viewer starts with media only and mobile Android hides the system bars
until details are shown,
shows tags as a wrapping row of chips, and groups dates, post text, memos, and
related content into tonal surfaces. The author is shown directly below the
note title, outside the date surface; profile, source-page, and copy-URL
actions stay right-aligned in that same row. The configured author frontmatter
alias defaults to `author`; when no author key matches, existing leading-link,
URL, and filename fallbacks remain. The date surface contains dates
only. The toolbar keeps back and the title on the left and other actions on the
right. Trackpad horizontal scroll events and touch swipes both navigate among
media in a note. Its toolbar uses icons for host-window fullscreen, a media-action menu,
and opening the note in Obsidian; the fullscreen and media-action buttons
remain available for video. Entering fullscreen switches to media-only viewer
mode; returning to details exits both viewer and host-window fullscreen. On
Android, fullscreen hides system bars; on desktop it toggles the actual
operating-system window fullscreen state through the viewer toolbar. Image taps
and the video player's separate fullscreen control remain viewer-level actions.
The video player's fullscreen control exits media-only mode and returns to note
details in one action; from details it enters viewer-level fullscreen without
changing the operating-system window state. Media navigation is by swipe/keyboard rather
than toolbar previous/next buttons. Fullscreen has an explicit exit button and
also exits with Escape or Android system Back. Desktop also handles Escape while
the embedded native video canvas owns focus. Repeat is off by default and can
be enabled with the player toggle. Speed, repeat, mute, and maximize actions are
right-aligned, moving to a separate right-aligned row in narrow windows. Speed
choices stay in the player scene instead of opening a native dialog or popup,
avoiding separate-window interactions with Swing video embedding. Selecting a
speed returns focus to the controls so Escape remains available.
The Linux real-window regression uses a fictional embedded video and semantic
bounds for pointer clicks: speed selection remains operable during playback
after the auto-hide delay, then while paused; mute and window restoration still
work afterward. Android
SAF document IDs and bounded image/video thumbnails are cached only in private
app data and invalidated on rescan or Vault removal.
Viewer tag chips use compact vertical spacing; date metadata uses the smaller
body size, and clicking an image to hide details does not show a pointer
highlight. Playback-speed choices smoothly compress the lower note-details panel instead
of shrinking the media viewport. Images support touch pinch and
cursor-anchored Ctrl+scroll zoom; horizontal trackpad scrolling uses desktop
wheel units and consumes one navigation per gesture, including momentum.
The current media index/count is shown at the bottom right for multi-media notes.
Viewer loading avoids serial waits: a media entry resolves its location in
parallel with the note detail, resolved locations for the note are kept in a
bounded per-viewer cache, and the next/previous images are resolved and
decoded ahead of time. Android keeps decoded viewer images in a separate
memory LRU sized to one sixth of the heap (24–96 MB), shows the cached grid
thumbnail immediately while the full image decodes, and reports a localized
unavailable state if the source image cannot be loaded. Desktop decodes with
Skia and keeps a 128 MB in-memory bitmap LRU that is cleared on rescan and
session close; it immediately reuses the largest cached grid preview while the
viewer image loads and reports an unavailable state on failure.
Note details become visible without waiting for media-location resolution.
The FFI session mutex is released after preparing a validated thumbnail request,
before decoding and writing its private cache. The global decoder lock still
bounds concurrent memory use and coordinates cache clearing; each prepared
request revalidates source containment before opening.
External media actions resolve validated paths through the same cache; Vault
files remain read-only. Pull-to-refresh is disabled; rescanning remains an
explicit toolbar/Settings action.

Keep Material You roles, accessible icon descriptions, and clear selected/
unselected states across light, dark, dynamic-color, and pure-black themes.
Platform routes, file pickers, and media overlays remain platform-specific
rather than being replaced by unrelated UI controls.

## Note parsing and gallery selection

Notes use YAML frontmatter containing a `tags` list and optional `url`,
`author`, `published`, `created`, `updated`, and `cover`. UTF-8 BOM and
LF/CRLF are accepted. Dates may remain original strings when not understood.
Unknown keys are ignored. A note is eligible when at least one original tag matches a
configured gallery-target prefix; the default is `source/art`. Prefixes can be
changed or cleared in Note settings.
Other parseable notes with valid tags are retained in the private index only as
internal-link targets; they are excluded from gallery results, tag counts, and
pagination totals.
Read/parse failures are reported as aggregate scan warnings because their tags
cannot be checked to decide whether they belong in the gallery. Display
exclusions never remove eligible notes from the index. The application requests validated video paths from the core. For
SAF-backed folders, it tries the platform thumbnail API first and falls back to
the bundled media decoder through a validated file descriptor; filesystem
galleries use the platform video-thumbnail backend. Linux development requires
FFmpeg libraries.
The settings screen explains that aggregate warning count, typical read/parse/
limit causes, and that these entries are neither confirmed gallery exclusions
nor added to the gallery. It does not reveal note names or contents.

The actual sanitized note examples provided by the user use Markdown image
embeds, including `![](<relative/path.webp>)` and `.mp4`, and repeat the
frontmatter `cover` in the body. Relative Markdown links and Obsidian wikilinks
in `関連` are resolved to parseable Markdown notes inside the Vault. Image
embeds (`![[note]]`, `![](note.md)`) in related sections are navigable when
their destinations resolve to Markdown notes.
The media order is `cover` followed by Markdown body embeds in source order,
without duplicates. Support image and video extensions, URL-decoded paths,
and missing media. Media paths are relative to
the note and must resolve inside the Vault. Body sections named `関連` and
`覚書` (default aliases also include `Related`, `Memo`, `Notes`, `Document`; the
UI language is Japanese or English, English unless the system language is
Japanese, and is user-selectable) are extracted by heading name at any heading level. Their content is
not restricted to list items: plain text, quoted text, and code-block contents
are retained. Related links can open any parseable indexed note inside the
Vault, including notes not eligible for the gallery. The UI displays extracted
fields and tokens; it does not render
Markdown.

Tag categories use the final tag component as the option and all earlier
components as its category. Parent paths are indexed for matching but are not
independent options when descendants exist. The default UI hides tag prefixes
`moc`, `add`, `pin`, and `source/art`; these are user-editable display rules,
not exclusions from indexing. User tag settings independently define prefixes
available in filter controls, hidden in filter controls and note details, and
tag-color prefixes. These settings are stored in private app data, never in the
Vault. Filter-prefix settings limit the UI's available tag controls; note tags
are still indexed so the gallery can query them and display their metadata.
Target tags, tags shown in filters, tags hidden from filters, tag-color rules,
and filter categories use validated add/edit/remove segmented lists instead of
multiline bulk editors. The hidden-tag list has its own heading; the category
page groups unmatched-tag behavior under an Other category heading.
Tapping a tag-color rule row opens its editor; the row retains dedicated remove
and edit actions.
The internal-link-resolution choices sit below the note-detail order list on a
separate settings panel. A `Markdown Link / WikiLink` row contains the shared
resolution choices below its heading. The Note structure reset action sits
below this panel with extra vertical spacing.
Tag settings and appearance settings can be exported together as JSON.
Flutter's private `tag-settings.json` contains configurable gallery-target tag
prefixes, Markdown heading aliases for memo, related items, and the end of post
text, and Frontmatter key aliases for tags, title, URL, dates, and cover media.
KMP also supports author-key aliases, defaulting to `author`; an empty
author-key list ignores frontmatter author values.
The KMP settings editor stores its target-prefix override separately in private
`gallery-tag-settings.json`, so it does not discard the remaining parser and
category settings. Defaults retain the current behavior. Changing parsing
settings invalidates scan state and reparses notes so virtual filters and details
agree. Markdown and Wikilink resolution can be set to shortest-path,
note-relative, or Vault-root-relative;
links are only resolved against parseable indexed notes inside the Vault.
Obsidian basename wikilinks also resolve by nearest matching filename, then
exact note title. Filename and eligible-note indexes keep link resolution and
tag filtering bounded without exposing link-only notes in the gallery. The settings
screen groups Vault, scan, note, and data settings; Notes links to Note, Tags,
and Example note pages. The example page shows a fictional note as selectable
Markdown that can be copied, but is never written to the Vault. The Vault
picker displays the same example using default settings; after selection the
example reflects that Vault's current settings. The example is available in
English and Japanese according to the selected UI language and uses the
configured frontmatter keys, tags, heading aliases, block order, and quotation
setting. Settings can be exported to or
imported from versioned JSON, or reset to defaults. The Note and Tags pages
each offer a confirmed, page-scoped reset. Resetting Note restores its aliases,
link resolution, and viewer block order and visibility while preserving
gallery eligibility and tag settings. Resetting Tags restores gallery
eligibility, tag filter visibility, colors, and categories while preserving
Note structure and unrelated settings; category defaults follow the selected
UI language. The Data page retains the whole settings reset.
In the note viewer, frontmatter remains fixed first; author, media, post text,
the post-text end marker, related, and memo blocks follow the configured order.
The default order places the post-text end marker after post text, followed by
related and then memo. Media participates in the reorderable list.
Media thumbnails are not repeated in the details panel; the main viewer remains
the only media display. Blocks can be reordered and hidden independently.
Frontmatter keys have their own inline section at the top of the Note page,
outside the block-order list. Memo and related headings/rules and post-text end
headings open their own scrollable settings dialogs from the block-order list. Each block has an
explanation popup; blocks without independent settings do not show a settings
action. Memo and related use configurable heading names without level or
list-style restrictions. The fictional Markdown example is shown directly
without an explanation list and reflects current block order and tag settings.
List page size and the loaded-item range are configurable; the range is enabled
by default. One-based gallery item numbers on note and media tiles are separately
configurable and disabled by default; the tile label is numeric only. Grouped
note tiles also show a separate media-count badge when a note contains multiple
media items. Note memo and related counts remain visible in both grouped and
all-media tile modes. The gallery shows the indexed total and
currently loaded range, with a direct start-position jump beside the filter
control. A fixed count is configurable in Settings; adaptive columns are the
default.
Counts, ranges, and jump limits reflect active filters and search. A
jump loads the target page and its immediately preceding page (when available),
then scrolls to the target so earlier items remain reachable; normal
scrolling automatically loads subsequent pages without a separate load-more
button, and scrolling above the target loads preceding pages while preserving
the visible position before the data update to avoid
rebuilding visible media placeholders during prepends. Progress appears in a cancellable
dialog that closes on success and remains open on failure; the target receives
two animated outline flashes. The count range follows the visible configured page, not
the number of items prefetched into memory. Thumbnail loading never disables
gallery scrolling. Stable gallery tiles animate their placement and size as
pages are prepended or appended; search and page requests show progress. The
right-margin scrollbar sits in the narrow gutter between the window edge and
tiles, appears while scrolling or dragging, and fades away after inactivity.
Hovering its track also reveals the pill. Dragging it shows the target
one-based item position and result count without a count suffix in a tonal
Material 3 Expressive popup to the left of the track, sized to its content.
Scrollbar position calculations use 64-bit result counts and interpolate
within the visible grid row, keeping the thumb smooth even when only a few
rows remain. Reaching a loaded jump target animates to the target item.
Gallery item placement is not
animated during page prepends/appends, avoiding isolated thumbnail movement
while scrolling after a long press.
Pull-to-refresh is disabled; use the explicit rescan action.
General usage guidance is grouped under a separate Help screen rather than shown
as a settings-only explanation.
Within a category ordinary included tags are OR; between categories conditions
are AND. A distinct all-tags mode requires every selected tag to match, while
excluded tags remove notes matching any of them. The tag search only filters
visible tag options; the separate note search filters note paths and titles and
accepts `#tag` for included tags, `-#tag` for excluded tags, and `&#tag` for
tags that must all match. Unprefixed note-search terms also match tag names,
in addition to note titles and paths. These query tags affect gallery results
only; they never filter the tag options shown in the filter panel. Both search
fields support bounded typo-tolerant matching; in note search `~word` forces
fuzzy matching and `=word` matches only a complete word, regardless of the
global fuzzy-search setting. A non-empty tag search
expands the matching categories while preserving their prior expanded/collapsed
state. Named saved searches retain the content mode, note-search text, fuzzy
search setting, included/AND/excluded tags, virtual filters, and sort order;
loading one uses the current page size and starts at the first result. Saved
searches are stored in private application settings and included in settings
transfers, never in the Vault. The saved-search menu uses Material 3 Expressive
grouped items. A details action shows every saved condition; editing loads the
conditions into the filter panel and keeps the original name as the update
target. Updating replaces that saved search, while canceling edit mode leaves
the stored search unchanged.
Filter categories are user-configurable rules (`tagCategories` in the private
tag settings): a name plus an exact path (`source/art`) or a subtree path
(`source/count/*`). The most specific matching rule wins, rules sharing a name
form one category, and the defaults are ソース, 人数, アートスタイル, 性別, メタ,
レーティング, タイプ and 作品 (`copyright/*`). Each wildcard rule can optionally
split tags three or more levels below its root into per-parent groups (off by
default). An optional その他 category collects tags matching no rule and is
omitted when empty; it has the same split option. Categories without visible
options are not shown. Selecting a category-root option matches notes with any
tag in that category. The content category also provides virtual filters for
multiple media, video, memo, and related links; these filter options are
separate from persisted tag-category rules.

## Storage, safety, and failure handling

The SQLite index and later thumbnail/config caches are disposable application
data outside the Vault and outside shared media locations. The index is
recreated/reconciled on scanning; changed notes are reparsed and removed notes
are deleted. Missing media remains indexed and is checked again on later
scans. A bad note is a warning, not a reason to abort the whole scan.
Appearance preferences are stored as a small JSON file in the same private
application-support directory; they never modify the Vault.

Do not follow symlinks while walking. Canonicalize media paths and reject
anything outside the canonical Vault root. Reject an index path inside the
Vault and hard-linked database files. Unix index data is owner-only. Do not
include note paths, names, contents, tags, or URLs in logs or errors.

Parser limits: note size 2 MiB, frontmatter 256 KiB, 256 tags, and 64 levels of
YAML nesting. The chosen Serde-compatible YAML parser does not expose an alias
expansion budget; Phase 1 rejects YAML alias tokens rather than risking
expansion exhaustion. This conservative limitation must be documented if
real notes use aliases.

Core crates declare `forbid(unsafe_code)`. Network dependencies are disallowed.
SQLite is explicitly bundled through `rusqlite`/`libsqlite3-sys`, which brings
native C code; this is documented as a conscious dependency trade-off.

## Phase 1 interface

`gallery-cli` offers:

- `scan <vault> [--database <database>]`: index/reconcile eligible Markdown notes and print
  aggregate indexed/warning counts.
- `categories <vault> [--database <database>]`: display non-excluded category options and
  counts.
- `list <vault> [--database <database>] [tag ...]`: list notes matching tag conditions.

The gallery opens a detail viewer from either grid mode. It displays images
with zoom, plays local videos in-app, and shows extracted note metadata, tags,
`覚書`, and `関連` text without rendering Markdown. Media source paths are
returned only for indexed media that still resolves inside the canonical
Vault. The Obsidian `obsidian://open` URI uses the absolute note path for
filesystem Vaults and the selected Vault name plus relative note path for
Android SAF Vaults, which do not expose a stable filesystem path. URI launching
occurs only after an explicit user action. HTTP(S) source links are also
explicit user actions;
relative Markdown note links and Obsidian wikilinks in `関連` resolve to
parseable paths inside the Vault and open in a new in-app viewer. X/Twitter post
URLs produce an explicit profile link for the author. The viewer offers a
dropdown for choosing an application to open the current media or revealing the
selected item in the file manager, also only after an explicit action.
When a note filename follows `<username>-on-X-<excerpt>`, the viewer title
uses the excerpt. A leading standalone author link is extracted and excluded
from the post text before the `文書`/`関連`/`覚書` section;
unordered/ordered list markers and two-space indentation levels are retained
for memo and related-list presentation without drawing bullet glyphs. The viewer
shows the author directly below the note title, with profile, source-page, and
copy-link actions on that same row; the author and profile action follow the
configured author visibility. Frontmatter author values are read only from the
configured author-key aliases (default `author`). Post text appears in the
detail area without a post-text label or duplicated author. The viewer fills
the app window on entry with a black background and centered, fit-contained
media; details are initially hidden and can be shown by tapping the media.
While an image's note details, source path, or display-sized source decode is loading,
keep the viewer's black media background and show the Material 3 Expressive
loading indicator rather than the gallery thumbnail or a transient decode
error.
The viewer uses an animated transition between media and details. Opening
details resets image zoom. Dates, post text, memo, and related content use
grouped Material 3 surface containers; section headings such as Related sit
outside their tonal content surfaces, like the tag heading. The shared details
panel uses nested scrolling rather than manually dispatching raw scroll deltas,
so Android touch flings and desktop wheel/trackpad scrolling retain their
native scroll behavior; the Desktop gallery also scrolls on direct vertical
pointer drags. Wheel-driven expansion is limited to content that
actually overflows, alongside unzoomed vertical drags over media. Inner details scrolling stops at its
content bounds, including when the content does not overflow; a details panel
with no scrollable overflow cannot resize itself through wheel scrolling.
A post
body containing only empty blockquote markers is not displayed. The appearance
settings independently select system/light/dark brightness, use of the OS
Material You system color, and an optional pure-black dark surface style.
Windows uses the system accent color through the Windows `dynamic_color`
plugin. On Linux, dynamic color prefers the standard XDG Desktop Portal
`org.freedesktop.appearance/accent-color` setting and reapplies the theme when
the portal emits `SettingChanged`; portal-backed desktops such as KDE Plasma
are supported. GTK system accent colors are the fallback; if neither source
is available, the app palette is used. Media
swipes, horizontal trackpad scrolling, and arrow keys
change media with overlays shown or hidden. Pinch and zoom/pan do not toggle
overlays. An image tap or the video player's own full-screen control toggles viewer-level
full-screen mode and hides details and controls. Tapping the media, using the
visible media full-screen exit button, or pressing Escape/Android system Back
returns to details and exits viewer-level full-screen mode. The
page counter is shown in the media
area when not full-screen. Viewer and filter tags use consistent category
colors and selection remains attached to stable tag identities.
Dates show a space instead of the ISO `T` separator.
On Android, the media-only viewer automatically hides system bars and restores
them when note details are shown. Android video playback loops the current
media by default (toggleable) and overlays the independent controls described
above on the video, with no shared control-panel background; tapping the video
toggles them and playback hides them after inactivity.
Video playback uses Media3 on Android and embedded mpv on Linux and Windows;
keep the platform-specific playback implementations separate.

The tag-filter panel has separate tag-option and note-name/path search fields.
A tag chip cycles through OR include, AND include, exclude, and inactive.
Tapping a visible tag in note details exits the viewer and opens the gallery
with that tag as the sole included tag; other tag selections are cleared while
the note search, content mode, virtual filters, and sort order are retained.
The filter sheet uses the Material 3 `ModalBottomSheet` maximum width
(`BottomSheetDefaults.SheetMaxWidth`), so it fills compact windows and remains
centered and width-constrained on larger windows. It supports partially
expanded and expanded positions and keeps the standard Material 3 drag handle
visible in both states instead of adding a separate expanded-state close button;
filter categories are segmented list rows.
Follow [official window size class guidance](https://developer.android.com/develop/ui/compose/layouts/adaptive/use-window-size-classes)
and the [Compose modal bottom sheet API](https://developer.android.com/develop/ui/compose/components/bottom-sheets).
Rapid tag changes
are coalesced before querying, and repository calls that may cross the Rust FFI
run off the UI thread. Leaving the viewer preserves the gallery grid's
scroll position; a changed query still returns to the top.
Gallery tiles show an icon-free one-based position in its own badge when
enabled. Grouped note tiles show separate memo and related-item counts when
present. Choices with no matches under active filters remain
visible but disabled. Expanded filter sections retain their state while the
category data refreshes. Gallery and category results remain visible while
filter-triggered reloads are pending, avoiding a loading-indicator flash.
On Linux, the folder chooser remains a native GTK dialog and therefore follows
the desktop's GTK/system theme, independently of the Compose application theme.

The default database is under `$XDG_STATE_HOME/vault-gallery` or
`$HOME/.local/state/vault-gallery`, never in the Vault. `tools/` generates
fictional notes/media and measures initial and unchanged scan time.

## Deferred decisions and confirmation points

Before implementing parser behavior against real user material, inspect
sanitized examples of image and video-cover notes, including frontmatter,
headings, and embeds. Confirm the actual paths for provisional `source/meta`,
`source/format`, and `source/type` labels, and whether category-wide selection
means “has any tag in this category.” Before Android, confirm personal
sideloading versus store distribution. Obsidian URI path opening follows the
official `obsidian://open?path=...` form. Platform and dependency details are
verified against current official documentation when adopted.

Performance targets are measured, not assumed: current Vault size 7,806 notes,
growth case at least 20,000, a few seconds for an unchanged scan, responsive
filtering, and smooth lazy grid scrolling.

On Desktop, a remembered Vault opens directly into the gallery using its
private index; when an initial scan is needed, it starts after the gallery
appears. The resizable window opens at 1000×700dp, has a 400×500dp minimum, and
uses the host's Compose density for display scaling without a fixed aspect ratio.
Linux X11 window synchronization derives scale from the full AWT transform so
rotated displays retain correctly sized windows. Desktop gallery direct-drag
scrolling uses the shared fling behavior to retain touch momentum.
On Linux, the AWT app class, desktop-entry ID, and `StartupWMClass` use the same
identifier so Waybar's Niri window module can resolve the Niri app ID to the
installed desktop icon.
