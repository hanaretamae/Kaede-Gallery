# Contributing

> [!NOTE]
> This repository is maintained as a distribution project. Public issues and
> discussions are not used for general support, and pull requests are limited
> to collaborators. This guide describes the project development workflow.

Read [`AGENTS.md`](AGENTS.md) and [`docs/design.md`](docs/design.md) before
making changes. [`docs/README.md`](docs/README.md) lists the role of each
document, and [`docs/AI_DEVELOPMENT.md`](docs/AI_DEVELOPMENT.md) describes the
detailed AI-assisted development policy. The design
document is authoritative for architecture, behavior, privacy, security, and
phase boundaries. Report conflicts rather than silently changing those
requirements.

## Active implementation

The application is Kotlin Multiplatform / Compose Multiplatform, with Rust
providing parsing, indexing, filtering, thumbnails, and the UniFFI boundary.
Flutter/Dart and the old bridge are retired and must not be reintroduced as an
active application, build, or release path.

## Development environment

Use the pinned toolchain with `nix develop`. It provides the Rust, JDK,
Android, and native build tools used by the repository.

## Safety and implementation rules

- Never access, edit, or write to a user's Obsidian Vault. Use fictional
  fixtures only, including in tests and documentation.
- Keep Vault access read-only. Validate paths before opening them and store
  indexes and caches outside the Vault in private application data.
- Keep core/parser behavior offline and bounded. Do not include note content,
  paths, tags, or URLs in logs or errors.
- Preserve the Rust `forbid(unsafe_code)` and no-network-dependency policies.
- Do not add telemetry, advertising, remote crash reporting, or unrelated
  languages or parallel UI implementations.
- Keep English and Japanese user-facing strings and documentation in sync.
- Keep changes scoped to one development phase and the requested behavior.

## Checks

Run the narrowest checks that cover the change. Use the broader suites when
shared interfaces, dependencies, or cross-platform behavior are affected.

```sh
# Rust
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
cargo deny check advisories bans licenses sources
```

```sh
# Kotlin Multiplatform / Compose (from kotlin/)
./gradlew :core:model:allTests :core:settings:allTests :core:rust:allTests \
  :ui:app:allTests :ui:app:compileKotlinJvm :ui:app:compileAndroidMain \
  :desktopApp:test :desktopApp:compileKotlin

# Linux Compose Desktop tests and local distribution
./gradlew :desktopApp:test
./gradlew :desktopApp:createReleaseDistributable
```

The release build type packages the app: ProGuard shrinks its classes without
obfuscating them (rules in `kotlin/desktopApp/proguard-rules.pro`), and the JDK
AOT cache speeds up startup. On Linux and macOS, packaging records the cache by
starting the packaged app once with `-Dcompose.aot.training-run=true`; the app
then uses a temporary data directory and a fictional Vault, walks through its
first screens, and exits, so it needs a display. Pass
`-Pkaede.desktop.aot=false` to skip the cache, as the Nix build does: it records
the cache with its own launcher under Xvfb instead. On Windows the JVM writes a
class archive on first launch, because the ZIP release does not keep the file
times a prebuilt cache checks. `createDistributable` still builds an unshrunk
package without the cache for debugging.

Windows release packaging needs a JDK 25 with its matching `jmods` directory
so ProGuard can resolve the Java platform classes. Temurin publishes the JMODs
as a separate archive. Extract the modules from the matching release into
`%JAVA_HOME%\jmods` for local Windows x64 builds.

Desktop packaging tasks requested by their full names (`createDistributable`,
`packageDistributionForCurrentOS` and the other Compose `package*` format tasks,
`runDistributable`, and their `Release` variants) build the bundled Rust
library with Cargo's release profile; tests and `run` use the faster-compiling
dev profile. Pass `-Pkaede.rust.release=true` or `false` to choose the profile
explicitly, for example with abbreviated task names or to profile `run` with
release Rust.

Changes to the Linux bundle launcher (`packaging/`), its flake outputs, or the
release packaging need `tools/test-linux-bundle.sh` run on built Linux
artifacts (`.AppImage` or `.tar.zst`). `tools/release.sh` runs it before
publishing; `--skip-smoke` skips the Xvfb start-up and playback test.

The Android debug APK is built with the Rustup toolchain and its Android
targets, not the Nix Rust toolchain. After installing
`aarch64-linux-android` and `x86_64-linux-android` for Rustup 1.100.1, configure
the shell inside `nix develop` and build from `kotlin/`:

```sh
source tools/android-rust-env.sh
(cd kotlin && ./gradlew :androidApp:assembleDebug)
```

Without this environment, the Android Cargo tasks stop with an error that
names the missing Rust target.
See [the release guide](docs/releasing.md) for platform-specific setup and
release procedures. A debug build is not a production-signed release.

To try every feature by hand, generate a fictional Vault inside `nix develop`
with `tools/make-test-vault.sh`. It writes notes and media covering each media
format, note structure, link-resolution case, tag category, and scan warning,
plus bulk notes for paging, to `target/test-vault`. `--push` copies the Vault to
`/sdcard/Documents/KaedeTestVault` on the one connected Android device;
select that folder in the debug app, which keeps its settings apart from the
release app's.

The Android release build shrinks and optimizes the app with R8 (rules in
`kotlin/androidApp/proguard-rules.pro`) and ships the Baseline Profile in
`kotlin/androidApp/src/release/generated/baselineProfiles/`. Regenerate the
profile after changes to startup, the start screen, or the gallery, on a
connected device or emulator on which only a fictional Vault (such as
`testdata/dummy-vault`) is selected, or none:

```sh
source tools/android-rust-env.sh
(cd kotlin && ./gradlew :androidApp:generateReleaseBaselineProfile)
```

`:baselineprofile:connectedBenchmarkReleaseAndroidTest` measures cold startup
with and without the profile. Both tasks install release-type builds, so set
the `ANDROID_KEYSTORE_*` variables to a local debug keystore, never the release
keystore.

Android instrumented tests run on a disposable API 36 x86_64 emulator. They
need KVM access (`/dev/kvm`) and the Android Rust targets. The emulator shell
is separate because its system image is large:

```sh
nix develop .#android-test
tools/run-android-tests.sh
```

The script boots a headless emulator with a wiped data partition, runs
`:androidApp:connectedDebugAndroidTest`, and shuts the emulator down. Set
`KAEDE_ANDROID_EMULATOR_WINDOW=1` to show the emulator window. The tests use
only the fictional `testdata/dummy-vault` fixture. They do not cover the
Storage Access Framework folder picker.

After checks, run `git diff --check`.

## Dependency and license changes

For a dependency change, record why it is needed, its maintenance status and
license, any OS permissions and network use, and whether it introduces unsafe
code or native libraries. When Rust dependencies change, regenerate the
runtime dependency license report:

```sh
python3 tools/update-rust-license-notices.py
```

When Gradle dependencies change, update the Nix Gradle lockfile
`kotlin/deps.json` from `nix develop`. The default mode adds what the x86_64
desktop build resolves; `--prune` regenerates it from the x86_64 desktop and
AArch64 cross builds and drops versions they no longer resolve:

```sh
tools/update-gradle-dependencies.sh
tools/update-gradle-dependencies.sh --prune
```

Dependabot (`.github/dependabot.yml`) opens grouped update pull requests for
Cargo and Gradle weekly and for GitHub Actions monthly. Review them as
dependency changes. Dependabot does not update `kotlin/deps.json` or the Rust
license report, so update them on the pull request branch before merging.

## Release documentation

Keep evergreen documentation version-neutral. Do not claim unverified
behavior, tests, platform acceptance, or release assets. Release-specific
information belongs in GitHub Release metadata or versioned release notes.
Follow the [release guide](docs/releasing.md). Do not change `VERSION`, create or move tags, or
publish artifacts without explicit release-owner authorization.
