# Historical performance and acceptance measurements

This document archives dated measurements and acceptance observations; it is
not a statement of current release status or a general performance guarantee.
Flutter-era measurements are retained only as migration history and do not
measure or establish behavior of the maintained KMP/Compose app. KMP Android
SAF scan and Compose grid-frame results apply only to the recorded API 36
device, provider, and fictional fixtures, not to other providers, devices, or
large-media loading.

Measured on 2026-10-01 using the release CLI and fresh generated fictional
notes/indexes only. Timings are wall-clock values printed by Bash `time`;
fixture generation and Cargo compilation are outside each scan timing.

| Notes | Full scan | Unchanged scan | Indexed | Warnings |
|---:|---:|---:|---:|---:|
| 7,806 | 1.955 s | 0.180 s | 7,806 | 0 |
| 20,000 | 3.454 s | 0.239 s | 20,000 | 0 |

The generated fixture uses a small shared PNG and a five-pattern fictional tag
distribution. Measurements are from this Linux development environment and
are a baseline, not a hardware-independent guarantee. Actual Vault media I/O,
large or malformed notes, memory use, and filtered-query latency were not
measured here. Re-run `tools/benchmark.sh <note-count> <work-directory>` when
the scanner or index changes.

## Phase 4 readiness measurements recorded 2026-10-02

Re-measured on 2026-10-02 with the release CLI and generated fictional data.
Generation and compilation are excluded from scan timings. Query timings
include CLI startup and database opening; command output is discarded.

| Notes | Full scan | Unchanged scan | Categories | Broad tag query | Narrow tag query |
|---:|---:|---:|---:|---:|---:|
| 7,806 | 1.315 s | 0.069 s | 0.032 s | 0.193 s | 0.072 s |
| 20,000 | 3.164 s | 0.139 s | 0.045 s | 0.256 s | 0.238 s |

All scan runs indexed the expected number of notes with zero warnings. The
20,000-note unchanged scan was well below the “few seconds” target, and both
representative tag-filtered list queries completed in under half a second.
These query timings are single wall-clock measurements, not latency
distributions.

The historical Flutter widget suite (25 tests) and static analysis passed.
That gallery used a lazy grid and fetched 24 items per page by default. No
Flutter code refactor was indicated by these checks. Smooth scrolling with a large real
Vault, real-media I/O, peak memory, and frame-time profiling were not measured;
those scenarios would require an interactive target and representative media
to measure. Re-run the expanded benchmark with
`bash tools/benchmark.sh <note-count> <work-directory>`; it measures full and
unchanged scans, category lookup, and broad/narrow tag-filtered list queries.

## Android fictional SAF benchmark

Measured on 2026-10-03 on an Android 16 / API 36 RMX6688 device using
`tools/benchmark-android.sh <device-id>`. The integration test generates 1,000
fictional notes in memory, scans them through the Rust SAF indexer, measures the
private thumbnail cache and Flutter image decoder, and scrolls a 2,000-item
fictional grid. Three runs were taken. Its method channel returns fixture
metadata and image bytes; the test does not select, read, or write a user Vault.
Only the temporary index and thumbnail cache are created under a unique
app-private directory and removed after each run.

| Notes | Rust SAF scan (median; range) | RSS before scan (median) | Peak RSS during scan (median) | Scan RSS increase (median) | Warm thumbnail lookups | Image decode (median) | Scroll frames (median) | p95 frame time (median; range) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 | 144 ms (132–151) | 497.0 MiB | 506.5 MiB | 9.6 MiB | 1/1 hits (50% of cold + warm lookups) | 12 ms (7–12) | 108 | 12.46 ms (11.41–17.41) |

The RSS values included the integration-test Flutter process; the scan increase
is measured against its pre-scan baseline. The synthetic platform channel does not measure Android
`ContentResolver`/DocumentsProvider I/O or device-specific real-media decoding.
Use this result as a Rust/Flutter/device baseline, not as a claim about large
Vault throughput. The benchmark reports only aggregate metrics, never paths or
note contents.

## Rust core measurement snapshot recorded 2026-10-07

Measured on 2026-10-07 with the working-tree Rust core and release CLI at that
time, using newly generated fictional fixtures. That revision's default
gallery eligibility prefix (`source/art`) meant only one of the generator's
five tag patterns was gallery-index eligible. The scan traversed all generated notes;
the `indexed` CLI count is the eligible subset, not the number of input files.
These results therefore supersede the earlier statement that every generated
note was indexed. Query timings include CLI startup and database opening.

| Input notes | Eligible indexed | Full scan | Unchanged scan | Categories | Broad tag query | Narrow tag query | Warnings |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 7,806 | 1,561 | 1.064 s | 0.094 s | 0.027 s | 0.107 s | 0.021 s | 0 |
| 20,000 | 4,000 | 2.286 s | 0.218 s | 0.039 s | 0.164 s | 0.027 s | 0 |

Fixture generation and compilation are excluded. These are single wall-clock
measurements on this Linux environment, without memory or UI-frame profiling.
The recorded 20,000-input full and unchanged scans were within the stated
few-seconds target. The connected-device Android benchmark was not rerun then:
the retired Flutter tooling attempted to install Android Build-Tools 36 into
the read-only Nix SDK.

## Rust CLI measurement snapshot recorded 2026-10-07

Re-ran the Linux CLI benchmark after the KMP note-structure and Desktop video
thumbnail changes, using newly generated fictional fixtures. Fixture generation
and release compilation are excluded; query measurements include CLI startup and
database opening. Each value is a single wall-clock run on this Linux
development environment.

| Input notes | Eligible indexed | Full scan | Unchanged scan | Categories | Broad tag query | Narrow tag query | Warnings |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 7,806 | 1,561 | 0.685 s | 0.057 s | 0.018 s | 0.046 s | 0.015 s | 0 |
| 20,000 | 4,000 | 1.493 s | 0.080 s | 0.022 s | 0.087 s | 0.017 s | 0 |

All scans indexed the expected gallery-eligible subset and reported zero
warnings. These Rust CLI figures do not measure Compose rendering, Android SAF
provider I/O, memory use, or frame timings; the KMP Android measurements below
cover those platform-specific checks.

## Thumbnail loading implementation notes recorded 2026-10-10

At the recorded revision, the Android gallery asked the SAF provider for a
bounded thumbnail before reading and decoding the full media stream, limited
concurrent gallery-thumbnail work to four items, and kept a 32 MiB private
in-memory decoded-thumbnail LRU alongside the bounded private disk cache.
Gallery image children filled their measured 3:4 tile instead of forcing a
fixed 220dp height. Android video thumbnails tried provider previews and
multiple sync-frame timestamps for MP4 files whose first frame was not
decodable. These implementation changes were not performance measurements;
a generated fictional image/video fixture benchmark would be needed to measure
their effect on slow-media loading.
That revision memoized resolved media locations by media ID within an Android
session and cleared them on rescan to avoid repeating the Rust lookup while
scrolling back to already visited media. This change was not measured
separately. Compose gallery and viewer state holders dispatched repository/FFI
reads to an injectable background dispatcher, and rapid tag changes were
coalesced before refreshing the gallery and category counts. This prevented
synchronous Rust calls from blocking the UI and avoided redundant filter
requests; it did not reduce the underlying cold SAF read/decode cost. Cold note
and display-sized image loading were not measured in this record; the scan and grid-frame
measurements do not establish a latency comparison with the historical Flutter
application.

## KMP Android SAF and Compose measurements recorded 2026-10-07

Measured on 2026-10-07 on the connected RMX6688 (Android 16 / API 36,
1280x2800, active 120 Hz display) using a dedicated fictional SAF fixture:
2,000 Markdown notes, 246,000 bytes total, all eligible, no media. The folder
was selected through Android's system `ACTION_OPEN_DOCUMENT_TREE` picker; no
user Vault was selected or modified. The measured SAF scan used the device's
Documents provider and the app's normal bounded SAF batch/read path.

| Scenario | Result |
|---|---:|
| Initial selection and full indexing, confirm-to-2,000-note gallery | 21.5 s |
| Explicit unchanged SAF rescan, before scanner scheduling change | 12.7 s |
| Explicit unchanged SAF rescan, after scheduling change (3 runs) | 6.68-6.78 s |
| Explicit unchanged SAF rescan, with shared limit of 16 reads (3 runs) | 3.59-3.95 s |
| App restart with private index reuse, interactive UI visible | within 5.8 s (includes a fixed 3 s wait) |
| Peak sampled app PSS during refresh | 135,281 KiB (132.1 MiB) |

The original scanner awaited reads in groups of four, leaving the next group
idle until the slowest read in the current group finished. It first changed to
a bounded four-read semaphore across each 128-note batch, avoiding those group
barriers. On the same fixture, three unchanged rescans completed in 6.695 s,
6.678 s, and 6.781 s; note reads took 5.327 s, 5.327 s, and 5.419 s, and tree
enumeration took 0.950 s, 0.946 s, and 0.958 s.

A controlled local benchmark increased the shared reader cap to 16 while
retaining the per-note, per-batch, and per-scan byte limits. Three unchanged
rescans then completed in 3.736 s, 3.951 s, and 3.592 s; note reads took
2.412 s, 2.565 s, and 2.282 s, while enumeration took 0.907 s, 0.985 s, and
0.910 s. The fixture remained exactly 2,000 notes and 246,000 bytes. This
recorded scenario was within the broad few-seconds target on this device and
Documents provider, but is not a guarantee for other providers or devices.
Each explicit rescan read all note content. A metadata-only shortcut was not introduced
because providers may omit or coarsen modification times, which could silently
leave edited Vault notes stale.

Compose grid scrolling was measured in three runs of 12 fast vertical swipes
through the 2,000-note lazy gallery. The app remained paged, reaching result
offsets beyond 1,000 across the runs.

| Run | Frames | Janky frames | 95th percentile | 99th percentile | Missed VSync |
|---:|---:|---:|---:|---:|---:|
| 1 | 1,214 | 17 (1.40%) | 9 ms | 16 ms | 0 |
| 2 | 1,214 | 16 (1.32%) | 9 ms | 15 ms | 0 |
| 3 | 1,219 | 7 (0.57%) | 8 ms | 12 ms | 0 |

At 120 Hz the frame budget is 8.33 ms; p95 was 8-9 ms with 0.57-1.40%
janky frames and no missed VSync. Visual interaction checks also verified
horizontal scrolling to the trailing Vault/settings actions, unique-note
search, opening note details, and a status-bar overlap fix in the viewer.
The fixture had no media, so KMP thumbnail-cache hits were not applicable;
Android video playback and thumbnail behavior were separately verified with a
fictional media fixture.

The image-loading path described at the time let independent Rust thumbnail
decodes run concurrently while serializing private-cache filesystem
operations. Android viewer loading requested the selected image before
sequentially prefetching neighboring images; neighbor prefetches shared the
bounded decode permit used by gallery thumbnails. When no gallery preview was
cached, Android and Desktop viewers requested a viewer-sized image directly
rather than generating and decoding a gallery-sized image first. No
representative-media benchmark was recorded, so these scheduling changes did
not establish Dart parity or a measured latency improvement. Cold provider I/O
and image-decode timings were not measured on the target devices. The viewer
also resolved adjacent image locations concurrently and started bounded
Android decode / Desktop thumbnail prefetch for neighbors in the background.
This could reduce wait only when prefetch completed before an image switch,
could increase background I/O, and was not measured on-device in this record.

Gallery thumbnail requests were gated by the Lazy Grid viewport: Android and
Desktop deferred loading tiles outside the visible range and started requests
as tiles entered it. This prioritized the visible range without changing image
resolution or encoding. The viewport scheduling change was not benchmarked
on-device in this record.

Image work used a bounded priority scheduler on both platforms: the image open
in the viewer took precedence over visible gallery tiles, and neighboring
viewer prefetches ran last. Desktop image work was capped at four concurrent
loads. Identical in-flight requests for the same media and requested size
shared one provider read/decode, while decoded results used bounded memory
caches. These scheduling and request-coalescing changes had automated
regression coverage but no representative-media benchmark was recorded.

The record documents increasing Android's total note-content scan cap from
128 MiB to a bounded 512 MiB, generated for Android and Rust from
`saf-limits.json`. A fictional staged-scan regression exceeded the old limit
without reading a user Vault. The figures here do not establish how that
change performs across SAF providers or devices.

## KMP migration acceptance record (Phases 13–14)

This section was moved verbatim from `design.md`, where it recorded acceptance
and verification status during the Kotlin Multiplatform migration. It is a
historical record of the checks run at the time, not a statement of current
behavior, release availability, or platform acceptance. References to records
"below" or "above" refer to its original location in `design.md`.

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


## Desktop thumbnail cache measurement recorded 2026-11-07

Measured on a Linux x86_64 development host (btrfs on an encrypted volume)
with a temporary `gallery-core` release-mode test that was not committed. It
generated 400 fictional notes, each with a distinct 1200×900 JPEG, in a
temporary directory outside any user Vault, then loaded 360-pixel thumbnails
through `prepare_thumbnail`/`load` with four worker threads. Timings are
wall-clock values from single runs.

| Cache implementation | Cold (generate 400) | Warm (400 cache hits) |
|---|---:|---:|
| Shard preparation, cache reads, and synced writes under one process-wide mutex | 1.38–1.40 s | 14–24 ms |
| Shards prepared once per process; lock-free reads; unsynced atomic-rename writes | 0.96–1.09 s | 3.8–4.7 ms |

Per-thumbnail CPU cost on the same host was about 3.4 ms to decode the JPEG,
1.9 ms to resize, and 0.6 ms to encode PNG. Windows and real Vault media were
not measured; these figures do not establish performance on other hosts,
filesystems, or media sizes.

## Rust indexing and page-query measurements recorded 2026-12-11

Measured on Linux x86_64 with 20,000 generated fictional notes (79 MB) and a
warm page cache, comparing builds of the same working tree back to back. Times
are wall-clock medians of three runs; page queries are 50 note pages plus 50
media pages of 60 items each, measured in-process after opening the index.

| Change | Full scan | Unchanged scan | 100 page queries |
|---|---:|---:|---:|
| Before (every statement compiled per note; no `media(note_id)` index) | 0.82 s | 0.10 s | 9.0 s |
| Scan statements served from the statement cache | 0.56 s | 0.10 s | — |
| Plus `media(note_id, ord)` index | 0.48–0.58 s | 0.10 s | 2.7 s |
| Plus cached per-row read statements and one-pass sort keys | — | — | 1.15 s |

Scan time stopped improving beyond two worker threads (four workers: 0.80 s,
eleven: 0.80 s before the change) because one thread writes the SQLite
transaction; caching removed most of that thread's SQL compilation. Before the
change, the desktop bundles shipped the unoptimized dev-profile Rust library,
which scanned about 2.2 times slower than the release profile (1.2 s versus
0.55 s); desktop packaging now builds the release profile. Fat LTO measured no
difference from the configured thin LTO (0.72 s full scan for both).
