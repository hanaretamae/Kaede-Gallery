{
  description = "Kaede Gallery packages and development environment";

  inputs.nixpkgs.url = "https://channels.nixos.org/nixpkgs-unstable/nixexprs.tar.zst";

  outputs =
    { self, nixpkgs }:
    let
      systems = [
        "x86_64-linux"
        "aarch64-linux"
      ];
      forAllSystems = nixpkgs.lib.genAttrs systems;

      # nixpkgs does not ship appimagetool, so pin the upstream release and run it in an FHS env.
      appimagetool =
        pkgs:
        pkgs.appimageTools.wrapType2 {
          pname = "appimagetool";
          version = "1.9.1";
          extraPkgs = p: [
            p.file
            p.squashfs-tools
            p.desktop-file-utils
          ];
          src = pkgs.fetchurl {
            url = "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-x86_64.AppImage";
            hash = "sha256-7UzoTw2cr/ZvULzKb/bzWq5UzoE1QIs/ozq/w8s4TrA=";
          };
        };
      # Pinned type2-runtime files passed to appimagetool so it never downloads one.
      appimageRuntimes = {
        x86_64 =
          pkgs:
          pkgs.fetchurl {
            url = "https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-x86_64";
            hash = "sha256-L8qLRDySUQ8Ug6iD9gBhrQm0a5eLJjHIB82HOkfsJg0=";
          };
        aarch64 =
          pkgs:
          pkgs.fetchurl {
            url = "https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-aarch64";
            hash = "sha256-AMvfz5F8xsD/bTNH1Z4Moff0Wm3xpCig1tinhmTYdEQ=";
          };
      };
      # Self-contained Linux bundle: the app's Nix closure, a static bubblewrap, and a launcher
      # that mounts the closure at /nix/store (see packaging/linux/kaede-gallery).
      linuxBundle =
        {
          pkgs,
          app,
          bubblewrap,
        }:
        pkgs.runCommand "kaede-gallery-linux-bundle-${app.version}"
          {
            closure = pkgs.closureInfo { rootPaths = [ app ]; };
          }
          ''
            mkdir -p "$out/nix/store" "$out/libexec"
            while IFS= read -r path; do
              cp -a "$path" "$out/nix/store/"
            done < "$closure/store-paths"
            install -m 755 ${bubblewrap}/bin/bwrap "$out/libexec/bwrap"
            # bwrap is statically linked with musl; ship both license texts beside it.
            mkdir -p "$out/libexec/licenses" "$NIX_BUILD_TOP/license-sources"
            install -m 644 ${bubblewrap.src}/COPYING "$out/libexec/licenses/bubblewrap-COPYING"
            tar -xf ${bubblewrap.stdenv.cc.libc.src} -C "$NIX_BUILD_TOP/license-sources" \
              --wildcards '*/COPYRIGHT'
            install -m 644 "$NIX_BUILD_TOP"/license-sources/musl-*/COPYRIGHT \
              "$out/libexec/licenses/musl-COPYRIGHT"
            substitute ${./packaging/linux/kaede-gallery} "$out/kaede-gallery" \
              --subst-var-by app ${app}/bin/kaede-gallery
            chmod 755 "$out/kaede-gallery"
          '';
      version = nixpkgs.lib.removeSuffix "\n" (builtins.readFile ./VERSION);
      mkPkgs =
        system:
        import nixpkgs {
          inherit system;
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };
      desktopRuntimeBinPath =
        packages:
        packages.lib.makeBinPath [
          packages.coreutils
          packages.ffmpeg-headless
          packages.glib
        ];
      # Linux video plays through GStreamer; the player library links GStreamer itself, and
      # playbin loads demuxers, decoders, and audio sinks from these plugin sets.
      gstreamerLibraries = packages: [
        packages.gst_all_1.gstreamer.out
        packages.gst_all_1.gst-plugins-base
      ];
      gstreamerPluginPath =
        packages:
        packages.lib.makeSearchPathOutput "lib" "lib/gstreamer-1.0" [
          packages.gst_all_1.gstreamer
          packages.gst_all_1.gst-plugins-base
          packages.gst_all_1.gst-plugins-good
          packages.gst_all_1.gst-libav
        ];
    in
    {
      packages = forAllSystems (
        system:
        let
          pkgs = mkPkgs system;
          mkJlinkRuntime =
            {
              name,
              targetJdk,
              targetDynamicLinker ? pkgs.stdenv.cc.bintools.dynamicLinker,
              targetObjcopyCommand ? null,
            }:
            let
              objcopyTool =
                if targetObjcopyCommand == null then
                  pkgs.binutils
                else
                  pkgs.writeShellScriptBin "objcopy" ''
                    exec ${targetObjcopyCommand} "$@"
                  '';
            in
            pkgs.runCommand name
              {
                nativeBuildInputs = [
                  objcopyTool
                  pkgs.patchelf
                  pkgs.temurin-bin-25
                ];
                dontPatchELF = true;
                dontStrip = true;
              }
              ''
                ${pkgs.temurin-bin-25}/bin/jlink \
                  --module-path "${targetJdk}/jmods" \
                  --add-modules java.desktop,java.instrument,java.logging,jdk.charsets,jdk.crypto.ec,jdk.localedata,jdk.unsupported,jdk.zipfs \
                  --include-locales en,ja \
                  --strip-debug \
                  --no-man-pages \
                  --no-header-files \
                  --compress=zip-6 \
                  --output "$out"
                # Java starts subprocesses through lib/jspawnhelper, so every dynamically linked
                # executable, not only bin/java, must use the Nix loader; FHS loader paths are
                # missing on NixOS.
                executable_count=0
                for executable in "$out"/bin/* "$out"/lib/jspawnhelper "$out"/lib/jexec; do
                  [ -f "$executable" ] || continue
                  ${pkgs.patchelf}/bin/patchelf --print-interpreter "$executable" >/dev/null 2>&1 || continue
                  ${pkgs.patchelf}/bin/patchelf \
                    --set-interpreter "${targetDynamicLinker}" \
                    --add-rpath "${builtins.dirOf targetDynamicLinker}" \
                    "$executable"
                  test "$(${pkgs.patchelf}/bin/patchelf --print-interpreter "$executable")" = \
                    "${targetDynamicLinker}"
                  executable_count=$((executable_count + 1))
                done
                test -f "$out/lib/jspawnhelper"
                test "$executable_count" -ge 2
              '';
          linuxJlinkRuntime = mkJlinkRuntime {
            name = "kaede-gallery-jre-${system}";
            targetJdk = pkgs.temurin-bin-25;
          };
          cargoVendor = pkgs.rustPlatform.fetchCargoVendor {
            src = self;
            cargoLock.lockFile = ./Cargo.lock;
            hash = "sha256-AHUxzPETTYeV4uIA+WHurItg4bP0FhBX5n04Y/z3Ogo=";
          };
          bindgenSource = pkgs.fetchFromGitHub {
            owner = "UbiqueInnovation";
            repo = "oxikt";
            rev = "v1.5.0";
            hash = "sha256-AYfpHXK8VQeChOhembFy9uHlzveS0eOoGK5woGKCFG0=";
          };
          bindgenVendor = pkgs.rustPlatform.fetchCargoVendor {
            src = bindgenSource;
            cargoLock.lockFile = "${bindgenSource}/Cargo.lock";
            hash = "sha256-0ENBbmdXvyvfjWcDd+KSQNUSqeRDYarBzDnyg5+wU/4=";
          };
          rustupShim = pkgs.writeShellScriptBin "rustup" ''
            if [ "$#" -eq 2 ] && [ "$1" = "show" ] && [ "$2" = "active-toolchain" ]; then
              printf '%s\n' '${pkgs.rustc.version} (Nix package)'
            elif [ "$#" -ge 3 ] && [ "$1" = "run" ] && [ "$2" = "${pkgs.rustc.version}" ]; then
              shift 2
              exec "$@"
            else
              echo "Unsupported rustup command in the Nix build." >&2
              exit 1
            fi
          '';

          gradle = pkgs.gradle_9.override { java = pkgs.jdk25; };
          kmpDesktopItem = pkgs.makeDesktopItem {
            name = "com.hanaretamae.kaede";
            desktopName = "Kaede Gallery";
            comment = "Offline, read-only gallery for Obsidian Vaults";
            exec = "kaede-gallery";
            icon = "kaede-gallery";
            categories = [
              "Graphics"
              "Viewer"
            ];
            startupWMClass = "com.hanaretamae.kaede";
          };
          kmpDesktopBase = pkgs.stdenv.mkDerivation (finalAttrs: {
            pname = "kaede-gallery-kmp";
            inherit version;
            src = self.outPath;
            sourceRoot = "source/kotlin";

            nativeBuildInputs = with pkgs; [
              gradle
              rustupShim
              jdk25
              cargo
              rustc
              makeWrapper
              xvfb
            ];
            buildInputs = with pkgs; [
              fontconfig
              glib
              libGL
              libx11
              libxext
              libxi
              libxrender
              libxtst
              libjpeg
              libxkbcommon
              stdenv.cc.cc.lib
            ];

            JAVA_HOME = "${pkgs.jdk25}";
            RUSTC = "${pkgs.rustc}/bin/rustc";
            RUSTDOC = "${pkgs.rustc}/bin/rustdoc";
            gradleFlags = [
              "-Dorg.gradle.java.home=${pkgs.jdk25}"
              "-Porg.gradle.java.installations.auto-download=false"
              "-Porg.gradle.java.installations.auto-detect=false"
              "-Pkaede.uniffi.bindgenSource=../uniffi-bindgen-source"
              "--no-configuration-cache"
              # The launcher below runs a different Java runtime than the one Gradle packages, so
              # installPhase records the AOT cache with the final launcher instead.
              "-Pkaede.desktop.aot=false"
            ];
            gradleBuildTask = ":desktopApp:createReleaseDistributable";
            gradleUpdateTask = finalAttrs.gradleBuildTask;
            enableParallelUpdating = false;

            preBuild = ''
              chmod -R u+w ..
              export HOME="$NIX_BUILD_TOP/home"
              mkdir -p "$HOME" ../.cargo ../uniffi-bindgen-source
              cp -a ${bindgenSource}/. ../uniffi-bindgen-source/
              chmod -R u+w ../uniffi-bindgen-source
              mkdir -p ../uniffi-bindgen-source/.cargo
              cat > ../uniffi-bindgen-source/.cargo/config.toml <<'EOF'
              [source.crates-io]
              replace-with = "vendored-sources"

              [source.vendored-sources]
              directory = "${bindgenVendor}/source-registry-0"

              [net]
              offline = true
              EOF
              cat > ../.cargo/config.toml <<'EOF'
              [source.crates-io]
              replace-with = "vendored-sources"

              [source.vendored-sources]
              directory = "${cargoVendor}/source-registry-0"

              [net]
              offline = true
              EOF
            '';

            installPhase = ''
              runHook preInstall
              app_dir="$out/share/kaede-gallery"
              mkdir -p "$app_dir"
              cp -a desktopApp/build/compose/binaries/main-release/app/desktopApp/. "$app_dir/"
              rm -rf "$app_dir/lib/runtime"
              rm -f "$app_dir/lib/libapplauncher.so" "$app_dir/lib/app/.jpackage.xml"

              cat > "$app_dir/bin/desktopApp" <<'EOF'
              #!${pkgs.bash}/bin/bash
              set -euo pipefail
              # Applications the app opens get back the environment it was started with.
              export KAEDE_HOST_PATH="''${PATH-}" KAEDE_HOST_LD_LIBRARY_PATH="''${LD_LIBRARY_PATH-}"
              export KAEDE_HOST_GST_PLUGIN_SYSTEM_PATH_1_0="''${GST_PLUGIN_SYSTEM_PATH_1_0-}"
              export PATH="${desktopRuntimeBinPath pkgs}''${PATH:+:$PATH}"
              launcher_path="$(readlink -f -- "$0")"
              app_dir="$(cd -- "$(dirname -- "$launcher_path")/../lib/app" && pwd -P)"
              # The jlink runtime's libraries are unpatched, so every library AWT loads,
              # including the ones Xlib opens at runtime, must be listed here.
              export LD_LIBRARY_PATH="${pkgs.lib.makeLibraryPath ([
                    pkgs.fontconfig
                    pkgs.glib.out
                    # AWT's Desktop API (open media, links, Obsidian notes) needs GTK.
                    pkgs.gtk3
                    pkgs.libGL
                    pkgs.libx11
                    # Xlib loads libXcursor at runtime to use the desktop cursor theme.
                    pkgs.libxcursor
                    pkgs.libxext
                    pkgs.libxi
                    pkgs.libxrender
                    pkgs.libxtst
                    pkgs.libxkbcommon
                    pkgs.stdenv.cc.cc.lib
                ] ++ gstreamerLibraries pkgs)}''${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
              export GST_PLUGIN_SYSTEM_PATH_1_0="${gstreamerPluginPath pkgs}"
              export GSETTINGS_SCHEMA_DIR="''${GSETTINGS_SCHEMA_DIR:-${pkgs.gsettings-desktop-schemas}/share/gsettings-schemas/gsettings-desktop-schemas-${pkgs.gsettings-desktop-schemas.version}/glib-2.0/schemas}"
              export GIO_EXTRA_MODULES="${pkgs.dconf}/lib/gio/modules''${GIO_EXTRA_MODULES:+:$GIO_EXTRA_MODULES}"
              aot_args=()
              [[ ! -f $app_dir/app.aot ]] || aot_args=("-XX:AOTCache=$app_dir/app.aot")
              exec ${linuxJlinkRuntime}/bin/java \
                --enable-native-access=ALL-UNNAMED \
                -Djpackage.app-version=${version} \
                -Djava.awt.im.style=on-the-spot \
                -Dcompose.application.resources.dir="$app_dir/resources" \
                -Dcompose.application.configure.swing.globals=true \
                -Dskiko.library.path="$app_dir" \
                "''${aot_args[@]}" \
                -cp "$app_dir/*" \
                com.hanaretamae.kaede.desktop.MainKt "$@"
              EOF
              chmod 755 "$app_dir/bin/desktopApp"
              mkdir -p "$out/bin"
              ln -s "$app_dir/bin/desktopApp" "$out/bin/kaede-gallery"

              # Record the JDK AOT cache: the app opens a fictional Vault in a temporary
              # directory, walks through its first screens, and exits.
              Xvfb :97 -screen 0 1280x800x24 -nolisten tcp &
              xvfb_pid=$!
              for _ in $(seq 50); do [[ -S /tmp/.X11-unix/X97 ]] && break; sleep 0.2; done
              # The cache records each JAR's modification time; match the time the store sets.
              find "$app_dir/lib/app" -name "*.jar" -exec touch -d @1 {} +
              mkdir -p "$NIX_BUILD_TOP/aot-tmp"
              DISPLAY=:97 SKIKO_RENDER_API=SOFTWARE \
                JAVA_TOOL_OPTIONS="-XX:AOTCacheOutput=$app_dir/lib/app/app.aot -Dcompose.aot.training-run=true -Djava.io.tmpdir=$NIX_BUILD_TOP/aot-tmp" \
                timeout 300 "$app_dir/bin/desktopApp" >"$NIX_BUILD_TOP/aot-training.log" 2>&1 ||
                { tail -40 "$NIX_BUILD_TOP/aot-training.log"; kill "$xvfb_pid"; exit 1; }
              kill "$xvfb_pid"
              test -s "$app_dir/lib/app/app.aot"

              install -Dm644 \
                ${self}/kotlin/shared-assets/branding/kaede-gallery-icon.png \
                "$out/share/icons/hicolor/512x512/apps/kaede-gallery.png"
              install -Dm644 \
                ${kmpDesktopItem}/share/applications/com.hanaretamae.kaede.desktop \
                "$out/share/applications/com.hanaretamae.kaede.desktop"
              install -Dm644 ${self}/LICENSE \
                "$out/share/licenses/kaede-gallery/LICENSE"
              install -Dm644 ${self}/THIRD_PARTY_NOTICES.md \
                "$out/share/licenses/kaede-gallery/THIRD_PARTY_NOTICES.md"
              mkdir -p "$out/share/licenses/kaede-gallery/dependencies"
              cp -R ${self}/kotlin/shared-assets/licenses/. \
                "$out/share/licenses/kaede-gallery/dependencies/"
              runHook postInstall
            '';

            meta = {
              description = "Offline, read-only gallery for Obsidian Vaults";
              homepage = "https://github.com/hanaretamae/Kaede-Gallery";
              license = pkgs.lib.licenses.gpl3Plus;
              mainProgram = "kaede-gallery";
              platforms = [
                "x86_64-linux"
                "aarch64-linux"
              ];
            };
          });
          kmpDesktop = kmpDesktopBase.overrideAttrs (old: {
            mitmCache = gradle.fetchDeps {
              pkg = kmpDesktopBase;
              pname = old.pname;
              attrPath = null;
              data = "kotlin/deps.json";
              silent = false;
            };
          });
          aarch64CrossDesktop =
            if system == "x86_64-linux" then
              let
                targetPkgs = mkPkgs "aarch64-linux";
                crossPkgs = pkgs.pkgsCross.aarch64-multiplatform;
                crossRustc = crossPkgs.pkgsBuildHost.rustc;
                aarch64JlinkRuntime = mkJlinkRuntime {
                  name = "kaede-gallery-jre-aarch64";
                  targetJdk = targetPkgs.temurin-bin-25;
                  targetDynamicLinker = targetPkgs.stdenv.cc.bintools.dynamicLinker;
                  targetObjcopyCommand =
                    "${crossPkgs.stdenv.cc}/bin/aarch64-unknown-linux-gnu-objcopy";
                };
                crossDesktopBase = kmpDesktopBase.overrideAttrs (old: {
                  pname = "kaede-gallery-kmp-aarch64-cross";
                  nativeBuildInputs = old.nativeBuildInputs ++ [
                    pkgs.cargo
                    crossRustc
                    crossPkgs.stdenv.cc
                    pkgs.python3
                    pkgs.zip
                  ];
                  gradleFlags = old.gradleFlags ++ [
                    "-Pkaede.desktop.linuxArchitecture=aarch64"
                  ];
                  postBuild = (old.postBuild or "") + ''
                    target_dir="$NIX_BUILD_TOP/kaede-gallery-aarch64-target"
                    RUSTC=${crossRustc}/bin/rustc \
                      CC_aarch64_unknown_linux_gnu=${crossPkgs.stdenv.cc}/bin/aarch64-unknown-linux-gnu-gcc \
                      AR_aarch64_unknown_linux_gnu=${crossPkgs.stdenv.cc}/bin/aarch64-unknown-linux-gnu-ar \
                      CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER=${crossPkgs.stdenv.cc}/bin/aarch64-unknown-linux-gnu-gcc \
                      CARGO_TARGET_DIR="$target_dir" \
                      ${pkgs.cargo}/bin/cargo build \
                        --manifest-path ../crates/gallery-ffi/Cargo.toml \
                        --package gallery-ffi \
                        --release \
                        --locked \
                        --target aarch64-unknown-linux-gnu

                    native_library="$target_dir/aarch64-unknown-linux-gnu/release/libgallery_ffi.so"
                    test -f "$native_library"
                    machine=$(od -An -tu2 -j18 -N2 "$native_library" | tr -d '[:space:]')
                    test "$machine" = 183

                    app_lib="$PWD/desktopApp/build/compose/binaries/main-release/app/desktopApp/lib/app"
                    mapfile -t rust_jars < <(find "$app_lib" -maxdepth 1 -type f -name 'rust-jvm-*.jar' -print)
                    test "''${#rust_jars[@]}" -eq 1
                    rust_jar="''${rust_jars[0]}"
                    ${pkgs.zip}/bin/zip -q -d "$rust_jar" linux-x86-64/libgallery_ffi.so
                    mkdir -p "$NIX_BUILD_TOP/kaede-gallery-native/linux-aarch64"
                    cp "$native_library" "$NIX_BUILD_TOP/kaede-gallery-native/linux-aarch64/libgallery_ffi.so"
                    ${pkgs.jdk25}/bin/jar --update --file "$rust_jar" \
                      -C "$NIX_BUILD_TOP/kaede-gallery-native" linux-aarch64/libgallery_ffi.so
                    ${pkgs.jdk25}/bin/jar --list --file "$rust_jar" |
                      grep -Fx linux-aarch64/libgallery_ffi.so

                    skiko_machine=$(od -An -tu2 -j18 -N2 "$app_lib/libskiko-linux-arm64.so" |
                      tr -d '[:space:]')
                    test "$skiko_machine" = 183
                  '';
                  installPhase = ''
                    runHook preInstall
                    app_dir="$out/share/kaede-gallery"
                    app_image="$PWD/desktopApp/build/compose/binaries/main-release/app/desktopApp"
                    mkdir -p "$app_dir"
                    cp -a "$app_image/." "$app_dir/"

                    rm -rf "$app_dir/lib/runtime"
                    rm -f "$app_dir/lib/libapplauncher.so" "$app_dir/lib/app/.jpackage.xml"

                    cat > "$app_dir/bin/desktopApp" <<'EOF'
                    #!${targetPkgs.bash}/bin/bash
                    set -euo pipefail
                    # Applications the app opens get back the environment it was started with.
                    export KAEDE_HOST_PATH="''${PATH-}" KAEDE_HOST_LD_LIBRARY_PATH="''${LD_LIBRARY_PATH-}"
                    export KAEDE_HOST_GST_PLUGIN_SYSTEM_PATH_1_0="''${GST_PLUGIN_SYSTEM_PATH_1_0-}"
                    export PATH="${desktopRuntimeBinPath targetPkgs}''${PATH:+:$PATH}"
                    launcher_path="$(readlink -f -- "$0")"
                    app_dir="$(cd -- "$(dirname -- "$launcher_path")/../lib/app" && pwd -P)"
                    export LD_LIBRARY_PATH="${targetPkgs.lib.makeLibraryPath ([
                      targetPkgs.fontconfig
                      targetPkgs.glib.out
                      targetPkgs.gtk3
                      targetPkgs.libGL
                      targetPkgs.libx11
                      targetPkgs.libxcursor
                      targetPkgs.libxext
                      targetPkgs.libxi
                      targetPkgs.libxrender
                      targetPkgs.libxtst
                      targetPkgs.libxkbcommon
                      targetPkgs.stdenv.cc.cc.lib
                    ] ++ gstreamerLibraries targetPkgs)}''${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
                    export GST_PLUGIN_SYSTEM_PATH_1_0="${gstreamerPluginPath targetPkgs}"
                    export GSETTINGS_SCHEMA_DIR="''${GSETTINGS_SCHEMA_DIR:-${targetPkgs.gsettings-desktop-schemas}/share/gsettings-schemas/gsettings-desktop-schemas-${targetPkgs.gsettings-desktop-schemas.version}/glib-2.0/schemas}"
                    export GIO_EXTRA_MODULES="${targetPkgs.dconf}/lib/gio/modules''${GIO_EXTRA_MODULES:+:$GIO_EXTRA_MODULES}"
                    aot_args=()
                    [[ ! -f $app_dir/app.aot ]] || aot_args=("-XX:AOTCache=$app_dir/app.aot")
                    exec ${aarch64JlinkRuntime}/bin/java \
                      --enable-native-access=ALL-UNNAMED \
                      -Djpackage.app-version=${version} \
                      -Djava.awt.im.style=on-the-spot \
                      -Dcompose.application.resources.dir="$app_dir/resources" \
                      -Dcompose.application.configure.swing.globals=true \
                      -Dskiko.library.path="$app_dir" \
                      "''${aot_args[@]}" \
                      -cp "$app_dir/*" \
                      com.hanaretamae.kaede.desktop.MainKt "$@"
                    EOF
                    chmod 755 "$app_dir/bin/desktopApp"
                    mkdir -p "$out/bin"
                    ln -s "$app_dir/bin/desktopApp" "$out/bin/kaede-gallery"

                    install -Dm644 \
                      ${self}/kotlin/shared-assets/branding/kaede-gallery-icon.png \
                      "$out/share/icons/hicolor/512x512/apps/kaede-gallery.png"
                    install -Dm644 \
                      ${kmpDesktopItem}/share/applications/com.hanaretamae.kaede.desktop \
                      "$out/share/applications/com.hanaretamae.kaede.desktop"
                    install -Dm644 ${self}/LICENSE \
                      "$out/share/licenses/kaede-gallery/LICENSE"
                    install -Dm644 ${self}/THIRD_PARTY_NOTICES.md \
                      "$out/share/licenses/kaede-gallery/THIRD_PARTY_NOTICES.md"
                    mkdir -p "$out/share/licenses/kaede-gallery/dependencies"
                    cp -R ${self}/kotlin/shared-assets/licenses/. \
                      "$out/share/licenses/kaede-gallery/dependencies/"

                    so_count=0
                    while IFS= read -r elf; do
                      machine=$(od -An -tu2 -j18 -N2 "$elf" | tr -d '[:space:]')
                      test "$machine" = 183
                      so_count=$((so_count + 1))
                    done < <(find -L "$app_dir" -type f -name '*.so' -print)
                    test "$so_count" -gt 0
                    runHook postInstall
                  '';
                  meta = old.meta // {
                    description = "AArch64 Linux Kaede Gallery cross-built on x86_64";
                    platforms = [ "x86_64-linux" ];
                  };
                });
              in
              crossDesktopBase.overrideAttrs (old: {
                mitmCache = gradle.fetchDeps {
                  pkg = crossDesktopBase;
                  pname = old.pname;
                  attrPath = null;
                  data = "kotlin/deps.json";
                  silent = false;
                };
              })
            else
              null;
        in
        {
          kmpDesktop = kmpDesktop;
          default = kmpDesktop;
          linuxBundle = linuxBundle {
            inherit pkgs;
            app = kmpDesktop;
            bubblewrap = pkgs.pkgsStatic.bubblewrap;
          };
        }
        // pkgs.lib.optionalAttrs (system == "x86_64-linux") {
          aarch64Cross = aarch64CrossDesktop;
          linuxBundleAarch64Cross = linuxBundle {
            inherit pkgs;
            app = aarch64CrossDesktop;
            bubblewrap = pkgs.pkgsCross.aarch64-multiplatform.pkgsStatic.bubblewrap;
          };
          appimagetool = appimagetool pkgs;
          appimageRuntimeX86_64 = appimageRuntimes.x86_64 pkgs;
          appimageRuntimeAarch64 = appimageRuntimes.aarch64 pkgs;
        }
      );

      nixosModules.default = { pkgs, ... }: {
        environment.systemPackages = [ self.packages.${pkgs.stdenv.hostPlatform.system}.default ];
      };

      homeManagerModules.default = { pkgs, ... }: {
        home.packages = [ self.packages.${pkgs.stdenv.hostPlatform.system}.default ];
      };

      devShells = forAllSystems (
        system:
        let
          pkgs = mkPkgs system;
          androidSdk = pkgs.androidenv.composeAndroidPackages {
            platformVersions = [
              "35"
              "36"
              "37"
              "37.1"
            ];
            buildToolsVersions = [ "37.0.0" ];
            includeCmake = true;
            cmakeVersions = [ "3.22.1" ];
            includeNDK = true;
            ndkVersion = "28.2.13676358";
            includeEmulator = false;
            includeSystemImages = false;
            includeSources = false;
            includeExtras = [ ];
            abiVersions = [
              "arm64-v8a"
              "x86_64"
            ];
          };
          # Emulator runtime for instrumented tests only; Gradle keeps using androidSdk.
          androidEmulatorSdk = pkgs.androidenv.composeAndroidPackages {
            platformVersions = [ "36" ];
            includeEmulator = true;
            includeSystemImages = true;
            systemImageTypes = [ "default" ];
            abiVersions = [ "x86_64" ];
            includeNDK = false;
            includeCmake = false;
            includeSources = false;
            includeExtras = [ ];
          };
          default = pkgs.mkShell {
            packages =
              (with pkgs; [
                rustc
                cargo
                cargo-about
                rustfmt
                clippy
                rustup
                cargo-deny
                python3
                git
                github-cli
                keepassxc
                xdotool
                wtype
                xwd

                ffmpeg
                gst_all_1.gstreamer
                libjpeg
                pkg-config
                stdenv.cc
                cmake
                ninja
                clang
                gtk3
                glib
                libGL
                jdk25
              ])
              ++ [ androidSdk.androidsdk ]
              ++ pkgs.lib.optionals (system == "x86_64-linux") [
                (appimagetool pkgs)
                pkgs.zstd
              ];
            JAVA_HOME = "${pkgs.jdk25}";
            RUSTC = "${pkgs.rustc}/bin/rustc";
            RUSTDOC = "${pkgs.rustc}/bin/rustdoc";
            ANDROID_HOME = "${androidSdk.androidsdk}/libexec/android-sdk";
            ANDROID_SDK_ROOT = "${androidSdk.androidsdk}/libexec/android-sdk";
            ANDROID_NDK_HOME = "${androidSdk.androidsdk}/libexec/android-sdk/ndk/28.2.13676358";

            GSETTINGS_SCHEMA_DIR = "${pkgs.gtk3}/share/gsettings-schemas/gtk+3-${pkgs.gtk3.version}/glib-2.0/schemas";
            shellHook = ''
              export LD_LIBRARY_PATH="${
                pkgs.lib.makeLibraryPath (
                [
                  pkgs.libGL
                  pkgs.glib.out
                  pkgs.libx11
                  pkgs.fontconfig
                  pkgs.stdenv.cc.cc.lib
                ]
                ++ gstreamerLibraries pkgs
              )}''${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
              export GST_PLUGIN_SYSTEM_PATH_1_0="${gstreamerPluginPath pkgs}"
            '';
          };
        in
        {
          inherit default;
        }
        // pkgs.lib.optionalAttrs (system == "x86_64-linux") {
          # Adds the API 36 x86_64 emulator used by tools/run-android-tests.sh.
          android-test = default.overrideAttrs (_: {
            KAEDE_ANDROID_EMULATOR_SDK = "${androidEmulatorSdk.androidsdk}/libexec/android-sdk";
          });
        }
      );
    };
}
