# Kaede Gallery design

This document records the implementation contract for the repository. The
approved Kotlin Multiplatform / Compose Multiplatform migration brief is the
source of truth for the target architecture and migration phases. Flutter was
the historical compatibility reference for Phase 13; that acceptance gate has
passed and Flutter is no longer an active application or delivery path. Report
other conflicts instead of silently overriding either contract.

## Purpose and scope

Provide an offline gallery for media and metadata in an Obsidian Vault,
targeting Linux, Android, and Windows Desktop.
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

Phases 1–14 are complete; their acceptance records are archived in
`docs/performance-history.md`.

1. Rust parser, core, CLI, fictional fixture generator, and initial benchmark.
2. Flutter/Linux gallery list with native video-frame thumbnails (historical).
3. Viewer, details, Obsidian links, and video (historical Flutter delivery).
4. Android, including Storage Access Framework support (historical Flutter
   delivery).
5. Windows x64 builds (historical Flutter delivery, retired in Phase 14; the KMP
   replacement provides Windows-host JVM tests, Compose Desktop packaging, and a
   manual release-attachment workflow).
6. Rust core readiness: the Rust API, safety, tests, limits, and performance
   baseline, with the Kotlin-facing facade contract documented. Reuse existing
   functionality instead of duplicating it.
7. Kotlin Multiplatform / Compose Multiplatform modules and build/test
   infrastructure.
8. Generated Kotlin bindings behind the read-only repository API. The separate
   `mingwX64` library is not used by the Windows Compose application.
9. Gallery, Search, Filter, and Viewer in shared Compose UI with immutable
   state, paging, and stable keys.
10. Shared settings, localization, theme, and Material 3 Expressive
    presentation using private app data, never writing into the Vault.
11. Android SAF and lifecycle integration with the Android-native video backend.
12. Linux and Windows desktop filesystem, window, and video integrations.
13. Cross-platform functional parity, security properties, build/release paths,
    and performance evidence checked against fictional fixtures and a
    target-specific acceptance plan.
14. Removal of the Flutter/Dart application, the old Cargo bridge, and retired
    build/release paths. Kotlin Multiplatform / Compose with the Rust parser,
    core, and UniFFI is the active application path; Nix defaults, Gradle
    dependency locking, Android/Linux release scripts, Windows
    packaging/workflows, license assets, and developer documentation target it.
    Linux x86_64 and AArch64 packages include the x86_64-hosted `aarch64Cross`
    path, which cross-compiles the Rust FFI and assembles a target-native
    runtime without executing target binaries.
15. **Future platform:** Keep the common architecture extensible to macOS and
    iOS. iOS external Vault access remains blocked on a separate design
    decision; do not imply it is supported.

Linux, Android, and Windows Desktop are supported runtime targets. The Windows
workflow runs tests and packaging on manual dispatch. The Android debug and
Linux AArch64 workflows provide unsigned test artifacts on manual dispatch.
Local builds remain primary. Full Actions-only
production release is not implemented: the signing flow uses the release
owner's local KeePassXC database. See `docs/releasing.md` for release
procedures. Flutter and Dart are not active application, build, or release
paths.

Acceptance and verification records for the migration phases (including the
Phase 13 parity gate and Phase 14 closure) are archived in
`docs/performance-history.md`. They describe the checks run at the time, not
current release availability; verify the public GitHub Release and its actual
assets before documenting availability. Complete and verify one development
phase before starting another, and do not claim platform acceptance without
verified evidence.

### Platform implementation

The active application is Kotlin Multiplatform / Compose with shared gallery,
search, filtering, paging, settings, note details, and viewer behavior; Rust
provides parsing, indexing, and the FFI. The common viewer delegates media
rendering to a platform capability.

Rust selected-Vault storage and the filesystem and SAF sessions (open, initial
scan, index reuse on launch, rescan, and disposal) are wrapped by typed Kotlin
repositories. Both Android and desktop offer a confirmed forget-Vault action.
Common appearance, pagination, and gallery-target-prefix settings have shared
models, state, and controls with Android and desktop private-settings adapters.
Both platforms support versioned, size-bounded settings-file import/export with
Vault-safe destination checks. Theme selection, pure-black surfaces, platform
system-locale fallback, and Android dynamic-color scheme injection are wired at
the shared app boundary.

Android and desktop share the start, loading, and example-note screens and the
steps of opening a Vault: loading settings, writing the tag settings the Rust
core reads, opening the session, and saving the selection
(`VaultSessionOpener` in `core:settings`). Code that needs the JVM file APIs
on both platforms, such as the atomic private-file writes and the bounded
settings-file reader, lives in `core:settings`'s `jvmAndAndroidMain` source
set. Each platform still finds the Vault (SAF or a directory picker), releases
what it holds for a replaced Vault, and opens its kind of session.

**Android** provides SAF selection, bounded staged scans, private-index reuse on
launch, explicit rescan, bounded image decoding, and a Media3 video player.
Gallery thumbnails first request bounded provider-generated previews on API 29+,
with bounded SAF decode fallback, four concurrent thumbnail jobs, a 32 MiB
in-memory decoded-thumbnail LRU, and the private disk cache; both caches are
invalidated on rescan or Vault removal. Video frames are extracted through the
SAF read-only file descriptor (scaled extraction on API 27+, with a bounded
`getFrameAtTime` and resize fallback); if `MediaMetadataRetriever` cannot decode
a frame, Media3 `FrameExtractor` is the final fallback, with a 10-second wait
limit and a `Presentation` effect that bounds output dimensions without
cropping. Video previews fall back across multiple sync-frame timestamps when
the first MP4 frame cannot be decoded. Unsupported codecs depend on the device's
media decoders. The player shows a message and an Open media button over the
video area when playback fails, when no decoder supports the video track, or
when playback passes 2 seconds with the video track selected but no frame
drawn, because some decoders accept a format and then fail on every frame
without reporting an error while the audio keeps playing.

**Desktop** (`desktopApp`) provides Linux and Windows/JVM entrypoints, directory
selection, private settings persistence, Rust filesystem indexing, index reuse
on launch, explicit rescan, and bounded-resolution image display. Only gallery
tiles use thumbnails; the viewer decodes the original image at a bounded display
resolution and shows the expressive loading indicator while it loads. Rust may
return Windows extended-length Vault paths (`\\?\`); the desktop layer removes
that prefix only for Java path parsing and display and passes the original
locator to the Rust repository. Linux starts AWT with the `on-the-spot` input
method style for inline IME composition.

Desktop video tiles use one bounded PNG frame extracted with FFmpeg, limited to
local file input, one frame, 512-pixel bounds, a 4 MiB output cap, a 10-second
timeout, and two concurrent extraction processes. Desktop video playback uses
ComposeMediaPlayer with the system media framework, GStreamer on Linux and
Media Foundation on Windows. The library's shared desktop factory supplies the
player state to its Compose surface, which draws the decoded frames. The players
ignore pixel aspect ratios and rotation metadata, and the Linux player fixes its
frame ratio from the first surface size, so the app composes the surface only
after the video is open and draws frames at the display ratio and rotation read
with `ffprobe` on Linux and from `ffmpeg -i`'s input description on Windows,
whose release bundles FFmpeg without ffprobe (local file input only, a 5-second
timeout, and a 4 KiB ffprobe or 64 KiB ffmpeg output cap). Player errors are
shown with a generic message and an Open media button that opens the video in
its default application, for formats the system framework cannot play; GLib's
error output is discarded because GStreamer messages can contain media paths.
On Windows, player disposal runs off the AWT event thread so the media library
can wait for its frame reader. The app waits for pending disposals before exit.
On both platforms, Compose renders the
same controls for play/pause, seeking, speed, looping, and mute. When video details are expanded,
the viewer preserves at least 240dp for the video surface and controls.

Linux release bundles are self-contained: the Nix runtime includes pinned
`ffmpeg-headless`, which the launcher prepends to `PATH`, GStreamer with the
base, good, and libav plugin sets, whose plugin directories the launcher sets
as the GStreamer system plugin path,
and a `jlink` image containing the desktop modules, charset and crypto
providers, zip filesystem support, and English/Japanese locale data. The Java
launcher and the runtime's other executables, including `jspawnhelper`, which
starts subprocesses, use the target Nix runtime loader and libc path, so the
bundle does not depend on a host ELF interpreter; the build JDK is not in the runtime closure.
The distribution retains only Material Icons Extended classes referenced by its
sources. Linux releases ship only AppImages, which contain the package's Nix closure,
a static bubblewrap, and a launcher (`packaging/linux/kaede-gallery`) that mounts
the closure at `/nix/store` in an unprivileged mount namespace. The namespace
keeps the host filesystem and the environment, so opened applications get the
host `PATH`. On hosts with a Nix store, the launcher overlays the bundled store on
the host store, so NixOS fonts, cursor themes, locales, and applications stay
reachable. Where an unprivileged overlay is unavailable (Linux before 5.11, or
a mount inside the host store, as `appimage-run` creates), it mounts a
per-launch directory of symlinks to both stores in `$XDG_RUNTIME_DIR`, and
falls back to the bundled store alone only if that fails. When neither `LOCALE_ARCHIVE` nor `LOCPATH` is set, the
launcher points the bundled glibc at `/usr/lib/locale` so the app follows the
system language. The bundles require unprivileged user namespaces. The release
script checks that FFmpeg and the GStreamer plugins are present and mpv is
absent, and the AppImages include the third-party notices and license texts.
The AppImage runtime mounts the image with FUSE; on a host without it, the
AppImage runs with `--appimage-extract-and-run` or is extracted with
`--appimage-extract`.
AppImages use the host Fontconfig configuration (defaulting to
`/etc/fonts/fonts.conf`) and preserve explicit `FONTCONFIG_FILE` or
`FONTCONFIG_PATH`, so CJK glyph availability depends on host fonts. The
launchers include the GTK GSettings schema and dconf GIO module required for the
accent fallback. Because the `jlink` image's native libraries are unpatched, the
launchers also put GTK 3 (required by AWT's Desktop API for opening media,
links, and Obsidian notes) and libXcursor (loaded by Xlib for the desktop cursor
theme) on the library path, together with the GStreamer libraries that the
player's native library links. Windows release ZIPs include a pinned GPL
`ffmpeg.exe` in `tools/` beside `Kaede-Gallery.exe`; it takes precedence over
`PATH`. The app runs it only as a separate process.

Settings transfer reads and writes the Flutter-compatible version-1 JSON
appearance and tag-settings structure, retains unexposed note-structure fields
verbatim as bounded JSON, and still reads the earlier line-oriented KMP format;
`pagination.showItemCount` maps to the loaded-range display, separate from tile
counts. Fresh exports use the default tag-color rules and system-accent default;
oversized exports are reported rather than written. Tag color and
filter-category rules are editable: the most-specific color prefix applies to
filter options and viewer tags, and category changes are written to private
Rust settings and rescan the index while preserving other note-structure
settings. Included and hidden tag-prefix rules are persisted, transferred, and
applied to filter options. The note-structure editor updates heading and
frontmatter aliases, link resolution, quoted-post-text behavior, and
note-detail block order and visibility; the viewer applies them to author, post
text, post-text end, memo, and related blocks, while fixed frontmatter fields
stay ahead of those blocks and media uses the platform viewer surface.

The viewer offers an explicit Open in Obsidian action: Android builds the URI
from the SAF Vault name and validated relative note path; desktop resolves the
note canonically inside the selected Vault before launching the absolute-path
URI. The toolbar derives filename title and author fallbacks, validates HTTP(S)
URLs without credentials, and offers author-profile, original-page, and
copy-URL actions for valid X/Twitter status links. Android media actions
distinguish typed Open, wildcard SAF Reveal, and supported image wallpaper
intents; Linux GNOME wallpaper and Windows Explorer item selection are the
desktop counterparts. Scan warning counts refresh after successful rescans, and
the Vault settings explain warnings without revealing note data. An offline
license list covers Apache-2.0, JNA's Apache/LGPL alternatives, and the
Rust/UniFFI report, grouped rather than listed per package.

## Application language

The maintained Kotlin Multiplatform UI supports Japanese and English. System
language is the default: Japanese is selected only when the system locale is
Japanese; all other system locales use English. Users can override this with
System, Japanese, or English in Appearance settings. The selection is
persisted in private app data and never changes Vault contents. Presentation
strings live with the shared Compose gallery, viewer, and settings screens;
messages shown by the Android and desktop integrations, such as error
notifications, system dialogs, and video player errors, live in shared platform
strings that follow the same language selection. Keep both locales' string sets
in sync. Rust parser/index contracts and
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
thumb icon when on, the gallery's short query and page loads use a flat linear
progress bar (the wavy shape suits longer processes and changes the bar's
height), the gallery app bar uses the title/subtitle slots and an
`AppBarRow` whose actions move into an overflow menu when they do not fit,
settings groups and filter categories use segmented list shapes separated by
the segmented gap, and single-choice settings (theme, language), the filter
sheet's sort field and direction, and video speed choices use connected
`ToggleButton` groups. Related icon actions beside a field use a standard
`ButtonGroup`, whose pressed button widens. The start screen uses medium-size
buttons: a filled one to choose a Vault and a tonal one for the example note.
Android and Desktop share one start screen, a card on the app surface.
Material 3 Expressive replaces segmented buttons, the bottom app bar, the
navigation drawer, the small FAB, and the medium and large app bars; the app
uses none of them. Dropdown menus (gallery content
switch) use the Expressive `DropdownMenuPopup`/`DropdownMenuGroup` with
segmented item shapes. Viewer media actions open the same popup menu from the
toolbar.
Single-choice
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
Desktop speed choices expand inline in the player scene. Controls wrap at narrow widths. Maximized
video controls initially appear, then animate out after inactivity during playback.
The controls' space opens and closes with the motion scheme's spatial spring and
effects specs, so the video resizes smoothly. No buttons remain over hidden
controls; one tap or click on the video reveals them, and a tap or click while
they show switches between note details and the media-only view. Seeking keeps a
stable slider state and preview while dragging, including forward and backward
movement before release. Android renders video
into a `TextureView` so returning to the gallery does not flash a black
surface.
Prefer
Material components for app bars and dropdown menus, modal bottom sheets,
selectable filter chips, grouped detail surfaces, list rows, switches, and
navigation transitions; keep selected states and
foreground/background roles accessible. Android dynamic color is supplied by
the platform; fallback colors and pure black remain legible in light and dark
modes. Dependency versions and the Android compile and minimum SDK levels are
defined in `kotlin/gradle/libs.versions.toml` and the Gradle build files, not in
this document. Fallback and desktop portal accent generation use MaterialKolor
with the Expressive palette and 2025 color spec.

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
category's tonal surface. The categories form one connected list whose first
and last items have the large corners, and a category's tags expand and
collapse with the motion scheme's spatial spring while its chevron turns.
Matching categories temporarily expand during tag
search before restoring the prior expansion state. The tag search field's
supporting text is the legend; it shows
executable note-search terms: `#tag` includes a matching tag (OR), `+#tag`
requires the tag (AND), and `-#tag` excludes it; the older `&#tag` AND spelling remains
accepted. Fuzzy matching can be disabled from Filters; prefixing a word with
`~` forces fuzzy matching for that word, while `=` requires a whole-word match.
Unprefixed words follow the fuzzy-search setting. The setting is presented as a
list row outside and directly below the sort surface. Date-field and sort-direction choices
share one tonal group. Search uses a
rounded filled field without embedded buttons; the note-search, saved-search,
and clear actions are right-aligned outside the field in a standard button group,
with 56dp actions and 28dp icons to match the field height. The saved-search menu
opens from the group, including when its button has moved into the group's
overflow menu. Text entry uses filled Material 3 `TextField` components
with expressive theme shapes. Filter actions use icons, and tag-chip rows use
tight vertical spacing. Vault change and forget
actions are available only in Settings. The app bar uses icon buttons for
filters, item jump, the notes/media switch, rescan, and settings; on narrow
windows the actions that do not fit are listed in its overflow menu, which offers
the notes and media choices directly. On both platforms the rescan button
starts a full Vault rescan and is replaced by a loading indicator until the
rescan finishes.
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
The home page contains only navigation rows, grouped as General (Appearance,
Paging and list, and Vault pages), Notes (Note, Tags, and example-note pages),
and About this app (About, Data — import/export/reset — and Help). The
Appearance page groups Theme (including system accent and pure black), Font,
and Language lists. The Paging and list page contains page size, columns, and
display switches. The Vault page shows the selected Vault with a change button, the
scan-warning summary with details and rescan, and a destructive forget row; the
home row for the Vault page has no subtitle. Back from a subpage returns to its
parent page: open-source licenses to About, and other pages to the home page.
At window widths of 840dp or more (Material's expanded width class), settings use a
list-detail layout: the home list stays in a 360dp leading pane, marks the open
top-level page as selected, and the page opens beside it with its title as a
heading. The detail pane shows Appearance until another page is chosen. Because the
list stays visible, back from a top-level page leaves settings, while back from a
subpage still returns to its parent page. Narrower windows use one pane.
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
saved appearance rather than loading inside the Vault picker. Desktop reads the
saved appearance and the host theme before opening its window and uses them for
the window background and first frame, so a dark theme does not start light.
The main window's native title bar follows the resolved appearance at startup
and when the app theme or the selected system theme changes. Windows requests
the corresponding DWM frame appearance. On Linux, window managers that honor
the X11 `_GTK_THEME_VARIANT` hint apply the requested light or dark variant.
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
built-in scheme.

Navigation between the gallery, settings, and nested viewer notes uses
Material 3 Expressive spatial/effects motion specs for its horizontal
transitions; entering the viewer fades in place so its media is centered from
the first displayed frame. Viewer controls and the details panel use the same expressive
motion scheme, including animated layout expansion so the media viewport does
not jump when the toolbar appears. Android predictive-back gestures use
`PredictiveBackHandler` to track left- and right-edge gesture progress. While the
gesture is in progress, the destination Back returns to is drawn behind, and
the surfaces follow the Material 3 Expressive full-screen predictive-back
motion: the surface that Back will leave scales to 90%, shifts away from the
swipe edge by at most `width / 20 - 8dp`, and rounds its corners to 28dp; the
destination behind starts offset by up to 96dp toward the swipe edge under a
black scrim (20% in light themes, 80% in dark themes). Navigation uses a
seekable transition, so a committed gesture continues from the gesture
position with emphasized-decelerate easing over 450ms: the leaving surface
fades out early while the destination settles into place and its scrim fades.
A cancelled gesture returns to rest with a non-bouncy spring. The surfaces do
not follow the vertical touch position. Leaving settings or a viewer note
previews the whole route over the gallery or the previous note. A single-pane
settings subpage previews the whole page, including its top app bar, over its
parent page; in two panes only the detail pane moves, over the parent detail
page. When Back is consumed inside the current route, such as exiting viewer
fullscreen, nothing moves. This is a custom route transition, not a Material 3
component-provided predictive-back transition.
The viewer starts with media only and mobile Android hides the system bars
until details are shown,
shows tags as a wrapping row of chips, and groups dates, post text, memos, and
related content into tonal surfaces. The author is shown directly below the
note title, outside the date surface; profile, source-page, and copy-URL
actions stay right-aligned in that same row. The configured author frontmatter
alias defaults to `author`; when no author key matches, existing leading-link,
URL, and filename fallbacks remain. The date surface contains dates
only. The toolbar keeps back and the title on the left and other actions on the
right. Trackpad horizontal scroll events and touch or mouse swipes both
navigate among media in a note, for videos as for images; on a video, a drag
that a player control such as the seek slider handles does not switch media. X11,
including XWayland, reports horizontal scrolling as pointer buttons 6 and 7,
which AWT passes on as mouse buttons 4 and 5; on Linux the desktop app turns
each press into a horizontal wheel event and drops the button's other events,
so two-finger trackpad swipes and tilt wheels reach the viewer. On every
platform, scrolling right (a positive horizontal delta in Compose) shows the next
media, matching a leftward swipe under natural scrolling and a rightward wheel
tilt. Its toolbar uses icons for host-window fullscreen, a media-action menu,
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
cursor-anchored Ctrl+scroll zoom. Wheel zoom steps and zoom resets glide with the
motion scheme's fast spatial spring; pinch and drag zoom follow the pointers
directly, and switching media resets zoom at once. Horizontal trackpad scrolling uses desktop
wheel units and consumes one navigation per gesture, including momentum.
The current media index/count is shown at the bottom right for multi-media notes,
or at the top right for a video, whose controls occupy the bottom edge.
Viewer loading avoids serial waits: a media entry resolves its location in
parallel with the note detail, resolved locations for the note are kept in a
bounded per-viewer cache, and the next/previous images are resolved and
decoded ahead of time. Android keeps decoded viewer images in a separate
memory LRU sized to one sixth of the heap (24–96 MB), shows the cached grid
thumbnail immediately while the full image decodes, and reports a localized
unavailable state if the source image cannot be loaded. Desktop decodes with
Skia and keeps a 128 MB in-memory bitmap LRU that is cleared on rescan and
session close; it immediately reuses the largest cached grid preview while the
viewer image loads, drawing it at the size the full image will be shown at
(read from the image header) so the viewer does not change size when the full
image arrives, and reports an unavailable state on failure.
Note details become visible without waiting for media-location resolution.
The FFI session mutex is released after preparing a validated thumbnail request,
before decoding and writing its private cache. The global decoder lock still
bounds concurrent memory use and coordinates cache clearing; each prepared
request revalidates source containment before opening. Each private cache shard
is created and validated (outside the Vault, private permissions) once per
process and again after a failed write; cache reads and writes do not take a
process-wide lock. A thumbnail is published by an atomic rename from a uniquely
named temporary file and is not synced, because the cache can be regenerated: a
cached file without a PNG signature, such as one emptied by a crash, is treated as
missing and rebuilt.
Every successful rescan, including one started from Settings or by a tag-settings
change, reloads the gallery. Gallery tiles are keyed by an index revision that
changes on each rescan, because a rebuilt index (always the case for Android SAF)
may reuse a note or media ID for different content; tiles therefore never keep a
thumbnail remembered for a previous index.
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
are retained. Quoted lines keep their `>` markers as written; lines holding only
quote markers and quoted media embeds are dropped. Related links can open any parseable indexed note inside the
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
accepts `#tag` for included tags, `-#tag` for excluded tags, and `+#tag` (or the
older `&#tag`) for tags that must all match. Unprefixed note-search terms also match tag names,
in addition to note titles and paths. These query tags affect gallery results
only; they never filter the tag options shown in the filter panel. Both search
fields support bounded typo-tolerant matching; in note search `~word` forces
fuzzy matching and `=word` matches only a complete word, regardless of the
global fuzzy-search setting. Both searches fold full-width ASCII forms and the
ideographic space to their ASCII forms in the query and in the searched text, so
input typed with a Japanese input method matches. A non-empty tag search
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

Desktop packaging starts the packaged app once to record a JDK AOT cache. In
that run (`-Dcompose.aot.training-run=true`) the app uses a temporary data
directory and a fictional Vault it writes there, never the builder's settings,
index, or selected Vault, then deletes the directory and exits.

Do not follow symlinks while walking. Canonicalize media paths and reject
anything outside the canonical Vault root. Reject an index path inside the
Vault and hard-linked database files. Unix index data is owner-only. Do not
include note paths, names, contents, tags, or URLs in logs or errors.
Desktop starts external handlers with their output discarded, so an opened
application cannot print a path into the app's log. On Linux, `gio open` opens
notes, media, and links in their default applications with the environment the
app was launched with; the portal-backed `xdg-open` is not used because it asks
for an application instead of using the default one.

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
for memo and related-list presentation without drawing bullet glyphs. Each first-level
memo line starts its own card with the lines indented below it; those sit in a
framed block inside their parent, one frame per nesting level. A frame is inset
only at its start and runs to its parent's end edge, where its corners are
small, so each level adds 12dp of indentation and every level reads from the
left. Related lines
keep an indentation offset. The viewer
shows the author directly below the note title, with profile, source-page, and
copy-link actions on that same row; the author and profile action follow the
configured author visibility. Frontmatter author values are read only from the
configured author-key aliases (default `author`); a list value shows its
text entries joined by commas. Post text appears in the
detail area without a post-text label or duplicated author. The viewer fills
the app window on entry with a black background and centered, fit-contained
media; details are initially hidden and can be shown by tapping the media.
While an image's note details, source path, or display-sized source decode is loading,
keep the viewer's black media background and show the Material 3 Expressive
loading indicator rather than the gallery thumbnail or a transient decode
error. The indicator appears only when loading takes longer than 300ms, so media
that load quickly do not flash it, and then grows and fades in. The loaded image
cross-fades over the indicator or the black background with the motion scheme's
effects spec; a preview giving way to the full image is not animated.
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
body containing only empty blockquote markers (`>` lines with nothing after the
marker) is not displayed. Otherwise a run of such lines becomes one blank line in
the post text, so quoted paragraphs keep their spacing; other blank lines are
dropped, and the text never starts or ends with a blank line. A blockquote marker
is `>` alone or `> ` before text; text such as `>>123` is not a quote. The appearance
settings independently select system/light/dark brightness, use of the OS
Material You system color, and an optional pure-black dark surface style.
Windows reads the DWM accent color from the user's registry. On Linux, dynamic
color prefers the standard XDG Desktop Portal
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
Video playback uses Media3 on Android, GStreamer on Linux, and Media Foundation
on Windows;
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
