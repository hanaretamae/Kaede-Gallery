# Third-party notices

Kaede Gallery application code is licensed under the [MIT License](LICENSE).
The application also uses third-party libraries and, for desktop
distributions, media tools under their own licenses. The in-app **Open-source
licenses** viewer and distributions include the project license, this notice,
and license texts assembled from `kotlin/shared-assets/licenses/`.

## Components

| Component or distribution | Third-party components | License information |
| --- | --- | --- |
| Android application | Kotlin and Compose, AndroidX, Media3, MaterialKolor, Skydoves Compose ColorPicker, the OxiKT runtime, and Rust UniFFI dependencies | Kotlin/Compose, AndroidX, Media3, Material Color Utilities, and Skydoves Compose ColorPicker use Apache-2.0. MaterialKolor is MIT-licensed. The OxiKT runtime uses MPL-2.0. Rust runtime dependencies are listed in `RUST-DEPENDENCY-LICENSES.txt`. Android video playback uses Media3. |
| Compose Desktop application | Compose, MaterialKolor, ComposeMediaPlayer, FileKit, Skydoves Compose ColorPicker, JNA, the OxiKT runtime, and Rust UniFFI dependencies | MaterialKolor, ComposeMediaPlayer, and FileKit use MIT. The OxiKT runtime uses MPL-2.0. Material Color Utilities and Skydoves Compose ColorPicker use Apache-2.0. JNA is dual-licensed under Apache-2.0 or LGPL-2.1-or-later; the distribution includes both license texts. Rust runtime dependencies are listed in `RUST-DEPENDENCY-LICENSES.txt`. |
| Linux desktop packages | Desktop application plus the Nix runtime closure, including GStreamer, its base, good, and libav plugin sets, and FFmpeg; release archives and AppImages add a static [bubblewrap](https://github.com/containers/bubblewrap) launcher helper linked with musl | The Nix inputs are locked in `flake.lock`. GStreamer and its plugins use LGPL-2.1-or-later. bubblewrap uses LGPL-2.1-or-later and musl uses MIT; their license texts are in the bundle's `libexec/licenses/`. FFmpeg is built with GPL support; the package includes GPL-3.0-or-later terms and the applicable LGPL and other runtime license texts. |
| Windows desktop distributions | Desktop application and the bundled `ffmpeg.exe` media tool | `ffmpeg.exe` is a GPL-licensed build published by [mpv-winbuild](https://github.com/zhongfly/mpv-winbuild) and runs as a separate process; the distribution includes GPL-3.0-or-later terms. See the upstream [FFmpeg](https://ffmpeg.org/) project for source information. |

The OxiKT runtime (`dev.oxikt:runtime`) is distributed unmodified under the
Mozilla Public License 2.0; its source code is available from
[UbiqueInnovation/oxikt](https://github.com/UbiqueInnovation/oxikt) at the
release tag matching the version in `kotlin/gradle/libs.versions.toml`.

The optional Google Sans Flex typeface is bundled under the SIL Open Font
License 1.1. Its license is in
`kotlin/shared-assets/licenses/GoogleSansFlex-OFL.txt`.

The shared license assets also contain platform and runtime notices for
components such as ANGLE, SwiftShader, Vulkan Loader, and the Windows SDK
redistributables. The exact set included with a distribution depends on its
platform runtime and is assembled by the build.

## Rust dependency report

`RUST-DEPENDENCY-LICENSES.txt` is generated from the shipped `gallery-ffi`
Cargo dependency graph. It lists runtime packages, versions, selected SPDX
license texts, and dependency `NOTICE` or copyright files for the target
triples configured in `about.toml`. Build-only and development-only
dependencies are excluded. Accepted license expressions are maintained in
`about.toml` and `deny.toml`.

After changing Rust dependencies, regenerate the report:

```sh
python3 tools/update-rust-license-notices.py
```

## License files

The shared assets under `kotlin/shared-assets/licenses/` include the license
texts and notices used by the application and its distributions, including
Apache-2.0, MIT, GPL-3.0, LGPL-2.1, LGPL-3.0, ISC, zlib, and the generated Rust
dependency report. The build assembles these into the offline license viewer
and distribution resources.
