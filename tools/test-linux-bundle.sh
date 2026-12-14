#!/usr/bin/env bash
# Tests Linux release artifacts (kaede-gallery-*-linux-<arch>.AppImage or .tar.zst).
#
# For each artifact it checks the bundle layout, then runs the bundle's launcher with a probe in
# place of the app to check that the app gets the host PATH, Fontconfig configuration, cursor
# themes, locales, and default applications: on this host, inside a namespace with a mount in the
# Nix store (as appimage-run creates), and on a simulated host without Nix. For AppImages it then
# starts the app under Xvfb with a fictional vault and checks that the window opens, a video
# plays, no Fontconfig errors are logged, and the vault is left unchanged.
#
# Requires Nix (tools come from the flake's pinned nixpkgs), unprivileged user namespaces, and,
# for an artifact of another architecture, binfmt emulation (NixOS: boot.binfmt.emulatedSystems).
# qemu-user cannot create namespaces, so for such an artifact the bundled bwrap is only run, and
# the host's bwrap stands in while the launcher and the emulated app are tested; the appimage-run
# and simulated-host cases run for the host architecture only.
# Usage: tools/test-linux-bundle.sh [--skip-smoke] ARTIFACT...
set -euo pipefail

fail() {
  printf 'error: %s\n' "$1" >&2
  exit 1
}

smoke=true
if [[ ${1:-} == --skip-smoke ]]; then
  smoke=false
  shift
fi
(( $# > 0 )) || fail "usage: tools/test-linux-bundle.sh [--skip-smoke] ARTIFACT..."
repo_root=$(git -C "$(dirname -- "$0")" rev-parse --show-toplevel) || fail "run this from the repository"

tool() {
  nix build --no-link --print-out-paths --inputs-from "$repo_root" "nixpkgs#$1" ||
    fail "could not build $1"
}
unsquashfs="$(tool squashfsTools)/bin/unsquashfs"
zstd_bin="$(tool zstd.bin)/bin/zstd"
patchelf="$(tool patchelf)/bin/patchelf"
bwrap_host="$(tool bubblewrap)/bin/bwrap"
busybox="$(tool pkgsStatic.busybox)/bin/busybox"
dejavu=$(tool dejavu_fonts)
fontconfig_conf="$(tool fontconfig.out)/etc/fonts/conf.d"
if $smoke; then
  xvfb="$(tool xvfb)/bin/Xvfb"
  xdotool="$(tool xdotool)/bin/xdotool"
  xwd="$(tool xwd)/bin/xwd"
  magick="$(tool imagemagick)/bin/magick"
  ffmpeg="$(tool ffmpeg-headless.bin)/bin/ffmpeg"
fi

work=$(mktemp -d "${TMPDIR:-/tmp}/kaede-bundle-test.XXXXXXXX")
xvfb_pid=
app_pid=
cleanup() {
  local status=$?
  [[ -z $app_pid ]] || kill "$app_pid" 2>/dev/null || true
  [[ -z $xvfb_pid ]] || kill "$xvfb_pid" 2>/dev/null || true
  chmod -R u+w -- "$work" 2>/dev/null || true
  if ((status == 0)); then
    rm -rf -- "$work"
  else
    # Keep the logs and screenshots of a failed run; the vault in it is the fictional fixture.
    printf 'Test files kept in %s\n' "$work" >&2
  fi
}
trap cleanup EXIT

pass() { printf '  ok: %s\n' "$1"; }

elf_machine() { od -An -tu2 -j18 -N2 -- "$1" | tr -d '[:space:]'; }

# Prints the name of the first entry of directory $1 matching the glob $2.
first_entry() {
  # shellcheck disable=SC2206 # $2 is a glob to expand
  local matches=("$1"/$2)
  [[ -e ${matches[0]} ]] && printf '%s\n' "${matches[0]##*/}"
}

# Offset of the squashfs image in a type 2 AppImage: the end of the runtime's section headers.
appimage_offset() {
  local shoff shentsize shnum
  shoff=$(od -An -tu8 -j40 -N8 -- "$1" | tr -d '[:space:]')
  shentsize=$(od -An -tu2 -j58 -N2 -- "$1" | tr -d '[:space:]')
  shnum=$(od -An -tu2 -j60 -N2 -- "$1" | tr -d '[:space:]')
  echo $((shoff + shentsize * shnum))
}

host_has_japanese_locale() {
  locale -a 2>/dev/null | grep -qiE '^ja_JP\.utf-?8$'
}

# A root filesystem without /nix, standing in for another distribution.
foreign_root=$work/foreign-root
make_foreign_root() {
  [[ -d $foreign_root ]] && return
  mkdir -p "$foreign_root"/{bin,etc/fonts/conf.d,usr/share/fonts,usr/share/icons,usr/lib/locale,usr/local/bin}
  install -m 755 "$busybox" "$foreign_root/bin/busybox"
  local applet
  for applet in sh env ls sed xargs ln mkdir rm chmod id awk kill dirname readlink cat sleep od tr; do
    ln -s busybox "$foreign_root/bin/$applet"
  done
  cp -L "$dejavu"/share/fonts/truetype/*.ttf "$foreign_root/usr/share/fonts/"
  cp -L "$fontconfig_conf"/*.conf "$foreign_root/etc/fonts/conf.d/"
  cat >"$foreign_root/etc/fonts/fonts.conf" <<'EOF'
<?xml version="1.0"?>
<!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">
<fontconfig>
  <dir>/usr/share/fonts</dir>
  <include ignore_missing="yes">/etc/fonts/conf.d</include>
  <cachedir>/tmp/fontconfig</cachedir>
</fontconfig>
EOF
  local archive=${LOCALE_ARCHIVE:-/usr/lib/locale/locale-archive}
  [[ -r $archive ]] && cp -L "$archive" "$foreign_root/usr/lib/locale/locale-archive"
  return 0
}

run_foreign() {
  make_foreign_root
  "$bwrap_host" --unshare-user --tmpfs / \
    --ro-bind "$foreign_root/bin" /bin --ro-bind "$foreign_root/usr" /usr --ro-bind "$foreign_root/etc" /etc \
    --dev /dev --proc /proc --tmpfs /tmp --bind "$work" "$work" --bind-try /tmp/.X11-unix /tmp/.X11-unix \
    --setenv PATH "$work/handler-bin:/usr/local/bin:/usr/bin:/bin" \
    --unsetenv LOCALE_ARCHIVE --unsetenv LOCPATH --unsetenv FONTCONFIG_FILE --unsetenv FONTCONFIG_PATH \
    --unsetenv XCURSOR_PATH --unsetenv XDG_DATA_DIRS --unsetenv LD_LIBRARY_PATH \
    -- "$@"
}

# Runs the launcher with a probe in place of the app and checks what the app would see.
probe_launcher() {
  local bundle=$1 mode=$2
  local store probe_bash java gio launcher result
  store=$bundle/nix/store
  probe_bash=$(first_entry "$store" "*-bash-[0-9]*")
  java=$(first_entry "$store" "*-kaede-gallery-jre-*")
  gio=$(first_entry "$store" "*-glib-*-bin")
  [[ -n $probe_bash && -n $java && -n $gio ]] || fail "$mode: the bundle lacks bash, the JRE, or gio"

  mkdir -p "$work/handler-bin" "$work/xdg/data/applications" "$work/xdg/config"
  cat >"$work/handler-bin/kaede-test-handler" <<EOF
#!/bin/sh
echo "\$1" >"$work/opened"
EOF
  chmod 755 "$work/handler-bin/kaede-test-handler"
  printf '[Desktop Entry]\nType=Application\nName=Kaede test handler\nExec=kaede-test-handler %%u\nMimeType=x-scheme-handler/kaedetest;\n' \
    >"$work/xdg/data/applications/kaede-test-handler.desktop"
  printf '[Default Applications]\nx-scheme-handler/kaedetest=kaede-test-handler.desktop\n' >"$work/xdg/config/mimeapps.list"

  cat >"$work/probe" <<EOF
#!/nix/store/$probe_bash/bin/bash
out=\$1
{
  printf 'path=%s\n' "\$PATH"
  font_config=\${FONTCONFIG_FILE:-/etc/fonts/fonts.conf}
  if [[ -e \$font_config ]]; then echo fonts=resolves; else echo fonts=missing; fi
  for directory in \${XCURSOR_PATH//:/ } /usr/share/icons; do
    if [[ -e \$directory ]]; then echo icons=resolves; break; fi
  done
  /nix/store/$java/bin/java -XshowSettings:properties -version 2>&1 |
    while read -r line; do [[ \$line == user.language* ]] && echo "language=\${line##* }"; done
  XDG_DATA_DIRS=$work/xdg/data:\${XDG_DATA_DIRS:-/usr/share} XDG_CONFIG_HOME=$work/xdg/config \
    /nix/store/$gio/bin/gio open kaedetest://probe >/dev/null 2>&1
  for _ in 1 2 3 4 5 6 7 8 9 10; do [[ -s $work/opened ]] && break; sleep 0.5; done
  echo "opened=\$(cat $work/opened 2>/dev/null)"
} >"\$out"
EOF
  chmod 755 "$work/probe"
  launcher=$work/probe-launcher
  sed "s|^app=.*|app=$work/probe|" "$bundle/kaede-gallery" >"$launcher"
  chmod 755 "$launcher"
  cp "$launcher" "$bundle/kaede-gallery-probe"
  rm -f "$work/opened" "$work/probe-result" "$work/probe-stderr"

  local -a run=(env -u JDK_JAVA_OPTIONS -u JAVA_TOOL_OPTIONS LANG=ja_JP.UTF-8)
  local expected_path
  case $mode in
    host)
      expected_path="$work/handler-bin:$PATH"
      PATH=$expected_path "${run[@]}" "$bundle/kaede-gallery-probe" "$work/probe-result" 2>"$work/probe-stderr" ||
        { cat "$work/probe-stderr" >&2; fail "$mode: the launcher failed"; }
      ;;
    nix-store-mount)
      # A mount inside the host store rules out an overlay, as under appimage-run. Binding a
      # store directory onto itself adds one without changing what is visible.
      local store_dir
      store_dir=$(first_entry /nix/store "*-glibc-2*")
      expected_path="$work/handler-bin:$PATH"
      PATH=$expected_path "$bwrap_host" --unshare-user --dev-bind / / --ro-bind "/nix/store/$store_dir" "/nix/store/$store_dir" -- \
        "${run[@]}" "$bundle/kaede-gallery-probe" "$work/probe-result" 2>"$work/probe-stderr" ||
        { cat "$work/probe-stderr" >&2; fail "$mode: the launcher failed"; }
      ;;
    foreign)
      expected_path="$work/handler-bin:/usr/local/bin:/usr/bin:/bin"
      run_foreign "${run[@]}" "$bundle/kaede-gallery-probe" "$work/probe-result" 2>"$work/probe-stderr" ||
        { cat "$work/probe-stderr" >&2; fail "$mode: the launcher failed"; }
      ;;
  esac
  rm -f "$bundle/kaede-gallery-probe"

  result=$(cat "$work/probe-result")
  grep -qxF "path=$expected_path" <<<"$result" || fail "$mode: the app did not get the host PATH"
  grep -qx fonts=resolves <<<"$result" || fail "$mode: the host Fontconfig configuration is not reachable"
  grep -qx icons=resolves <<<"$result" || fail "$mode: no host cursor theme directory is reachable"
  grep -qx opened=kaedetest://probe <<<"$result" || fail "$mode: gio did not open the host's default application"
  if [[ $mode == foreign && -s $foreign_root/usr/lib/locale/locale-archive ]] ||
    { [[ $mode != foreign ]] && host_has_japanese_locale; }; then
    grep -qx language=ja <<<"$result" || fail "$mode: the app did not follow the system language"
    pass "$mode: system language followed"
  fi
  if grep -q '^kaede-gallery:' "$work/probe-stderr"; then
    fail "$mode: the launcher warned: $(grep '^kaede-gallery:' "$work/probe-stderr" | head -1)"
  fi
  pass "$mode: PATH, Fontconfig, cursor themes, and default applications reach the app"
}

# Starts the app under Xvfb with a fictional vault and checks start-up and video playback.
smoke_test() {
  local root=$1 mode=$2 display=$3 timeout=$4 image=$5
  local case_dir=$work/smoke-$display-$mode
  mkdir -p "$case_dir/data/KaedeGallery" "$case_dir/cache" "$case_dir/config" "$case_dir/vault"
  if [[ ! -f $work/demo.mp4 ]]; then
    "$ffmpeg" -nostdin -loglevel error -f lavfi -i testsrc2=size=640x360:rate=24:duration=60 \
      -c:v libx264 -pix_fmt yuv420p "$work/demo.mp4"
  fi
  cp "$work/demo.mp4" "$case_dir/vault/demo.mp4"
  printf -- '---\ntags:\n  - source/art/fictional\n---\n\n# Fictional playback test\n\n![](demo.mp4)\n' \
    >"$case_dir/vault/fictional.md"
  (cd "$case_dir/vault" && sha256sum -- * >"$case_dir/vault.sha256")
  printf '%s\n' "$case_dir/vault" >"$case_dir/data/KaedeGallery/vault-path"

  "$xvfb" ":$display" -screen 0 1280x800x24 -nolisten tcp >"$case_dir/xvfb.log" 2>&1 &
  xvfb_pid=$!
  local _
  for _ in $(seq 50); do [[ -S /tmp/.X11-unix/X$display ]] && break; sleep 0.2; done
  [[ -S /tmp/.X11-unix/X$display ]] || fail "$mode: Xvfb did not start"

  local -a launch=(env -u JDK_JAVA_OPTIONS -u JAVA_TOOL_OPTIONS DISPLAY=":$display" LANG=ja_JP.UTF-8
    SKIKO_RENDER_API=SOFTWARE XDG_DATA_HOME="$case_dir/data" XDG_CACHE_HOME="$case_dir/cache"
    XDG_CONFIG_HOME="$case_dir/config")
  case $mode in
    host) "${launch[@]}" "$root/AppRun" >"$case_dir/app.log" 2>&1 & ;;
    appimage-run) "${launch[@]}" appimage-run "$image" >"$case_dir/app.log" 2>&1 & ;;
    foreign) run_foreign "${launch[@]}" "$root/AppRun" >"$case_dir/app.log" 2>&1 & ;;
  esac
  app_pid=$!

  local window=
  for _ in $(seq "$timeout"); do
    kill -0 "$app_pid" 2>/dev/null || { tail -20 "$case_dir/app.log" >&2; fail "$mode: the app exited"; }
    window=$(DISPLAY=":$display" "$xdotool" search --onlyvisible --name '^Kaede Gallery$' 2>/dev/null | head -1 || true)
    [[ -n $window && -s $case_dir/data/KaedeGallery/gallery.sqlite ]] && break
    sleep 1
  done
  [[ -n $window ]] || { tail -20 "$case_dir/app.log" >&2; fail "$mode: no Kaede Gallery window appeared"; }
  [[ -s $case_dir/data/KaedeGallery/gallery.sqlite ]] || fail "$mode: the index was not created"
  pass "$mode: window opened and the fictional vault was indexed"

  # Prints "colors hash" for a region of the window: $1 is an ImageMagick gravity, $2 a crop.
  # The root window is captured because a capture of the app window alone can come out black.
  region() {
    local X Y WIDTH HEIGHT
    eval "$(DISPLAY=":$display" "$xdotool" getwindowgeometry --shell "$window" | grep -E '^(X|Y|WIDTH|HEIGHT)=[0-9]+$')"
    DISPLAY=":$display" "$xwd" -silent -root -out "$case_dir/frame.xwd" &&
      "$magick" "$case_dir/frame.xwd" -crop "${WIDTH}x${HEIGHT}+${X}+${Y}" +repage \
        -gravity "$1" -crop "$2" +repage -format '%k %#\n' info:
  }
  local deadline=$((SECONDS + timeout)) colors hash gallery_hash='' previous_hash='' changes=0
  local playing=false last_click
  # Open the note once its tile shows the video's thumbnail; emulated artifacts draw it late.
  while ((SECONDS < deadline)); do
    read -r colors hash < <(region northwest 150x200+20+80) || true
    ((${colors:-0} > 50)) && break
    sleep 2
  done
  gallery_hash=$(region center 320x180+0+0 | cut -d' ' -f2)
  DISPLAY=":$display" "$xdotool" mousemove --window "$window" 95 165 click 1
  last_click=$SECONDS
  # Screen transitions end within a second; three distinct frames in a row mean playback.
  sleep 6
  while ((SECONDS < deadline)); do
    read -r colors hash < <(region center 320x180+0+0) || continue
    if [[ $hash == "$gallery_hash" ]] && ((SECONDS - last_click >= 30)); then
      # The click came before the gallery accepted input; try again.
      DISPLAY=":$display" "$xdotool" mousemove --window "$window" 95 165 click 1
      last_click=$SECONDS
    fi
    if ((colors > 50)) && [[ -n $previous_hash && $hash != "$previous_hash" && $hash != "$gallery_hash" ]]; then
      changes=$((changes + 1))
    else
      changes=0
    fi
    previous_hash=$hash
    if ((changes >= 2)); then
      playing=true
      break
    fi
    sleep 2
  done
  $playing || fail "$mode: no advancing video frames within ${timeout}s"
  pass "$mode: the video plays"

  kill "$app_pid" 2>/dev/null || true
  wait "$app_pid" 2>/dev/null || true
  app_pid=
  kill "$xvfb_pid" 2>/dev/null || true
  wait "$xvfb_pid" 2>/dev/null || true
  xvfb_pid=
  if grep -qi 'fontconfig error' "$case_dir/app.log"; then
    fail "$mode: $(grep -i -m1 'fontconfig error' "$case_dir/app.log")"
  fi
  if grep -q '^kaede-gallery:' "$case_dir/app.log"; then
    fail "$mode: the launcher warned: $(grep -m1 '^kaede-gallery:' "$case_dir/app.log")"
  fi
  (cd "$case_dir/vault" && sha256sum --quiet -c "$case_dir/vault.sha256") || fail "$mode: the vault changed"
  pass "$mode: no Fontconfig errors, and the fictional vault is unchanged"
}

native_arch=$(uname -m)
display=97
for artifact in "$@"; do
  artifact=$(readlink -f -- "$artifact")
  name=${artifact##*/}
  [[ $name =~ -linux-(x86_64|aarch64)\.(AppImage|tar\.zst)$ ]] || fail "unrecognized artifact name: $name"
  arch=${BASH_REMATCH[1]} kind=${BASH_REMATCH[2]}
  machine=62
  [[ $arch == x86_64 ]] || machine=183
  printf '%s\n' "$name"

  if [[ $arch != "$native_arch" ]]; then
    emulated=false
    elf_magic=3e00
    [[ $arch == x86_64 ]] || elf_magic=b700
    for registration in /proc/sys/fs/binfmt_misc/*; do
      grep -qs "^magic 7f454c46.*$elf_magic$" "$registration" &&
        grep -qsx enabled "$registration" && emulated=true
    done
    $emulated || fail "$name: no binfmt emulation for $arch on this host"
  fi

  extract=$work/extract-$arch-$kind
  rm -rf -- "$extract"
  if [[ $kind == AppImage ]]; then
    [[ $(elf_machine "$artifact") == "$machine" ]] || fail "$name: the AppImage runtime is not $arch"
    "$unsquashfs" -q -o "$(appimage_offset "$artifact")" -d "$extract" "$artifact" >/dev/null
    root=$extract
    bundle=$root/usr/lib/kaede-gallery
    for file in AppRun com.hanaretamae.kaede.desktop usr/share/licenses/kaede-gallery/LICENSE \
      usr/share/licenses/kaede-gallery/THIRD_PARTY_NOTICES.md \
      usr/share/doc/kaede-gallery/README.md usr/share/doc/kaede-gallery/README.ja.md; do
      [[ -s $root/$file ]] || fail "$name: missing $file"
    done
    [[ $(readlink -f -- "$root/usr/bin/kaede-gallery") == "$bundle/kaede-gallery" ]] ||
      fail "$name: usr/bin/kaede-gallery does not lead to the launcher"
  else
    mkdir -p "$extract"
    "$zstd_bin" -dc -- "$artifact" | tar -C "$extract" -xf -
    bundle=$(find "$extract" -mindepth 1 -maxdepth 1 -type d | head -1)
    for file in LICENSE README.md THIRD_PARTY_NOTICES.md; do
      [[ -s $bundle/$file ]] || fail "$name: missing $file"
    done
  fi
  [[ -x $bundle/kaede-gallery && -x $bundle/libexec/bwrap ]] || fail "$name: the launcher or bwrap is missing"
  [[ $(elf_machine "$bundle/libexec/bwrap") == "$machine" ]] || fail "$name: bwrap is not $arch"
  for file in bubblewrap-COPYING musl-COPYRIGHT; do
    [[ -s $bundle/libexec/licenses/$file ]] || fail "$name: missing libexec/licenses/$file"
  done
  app=$(sed -n 's/^app=//p' "$bundle/kaede-gallery")
  [[ -x $bundle$app ]] || fail "$name: the launcher's app $app is not in the bundle"
  # The jlink runtime comes from a prebuilt JDK; Java starts subprocesses through jspawnhelper,
  # which fails on NixOS if it asks for an FHS loader such as /lib64/ld-linux-x86-64.so.2.
  jre=$(first_entry "$bundle/nix/store" "*-kaede-gallery-jre-*")
  [[ -n $jre ]] || fail "$name: the bundle has no Java runtime"
  [[ -f $bundle/nix/store/$jre/lib/jspawnhelper ]] || fail "$name: the Java runtime lacks jspawnhelper"
  for executable in "$bundle/nix/store/$jre"/bin/* "$bundle/nix/store/$jre"/lib/*; do
    [[ -f $executable ]] || continue
    interpreter=$("$patchelf" --print-interpreter "$executable" 2>/dev/null) || continue
    [[ $interpreter == /nix/store/* ]] ||
      fail "$name: ${executable##*/} in the Java runtime uses the FHS loader $interpreter"
  done
  pass "layout, $arch binaries, and license texts"

  if [[ $arch != "$native_arch" ]]; then
    # qemu-user cannot create namespaces, so the bundled bwrap only has to run here; the host's
    # bwrap creates the namespace while the launcher and the emulated app are tested.
    "$bundle/libexec/bwrap" --version >/dev/null || fail "$name: the bundled bwrap does not run"
    install -m 755 "$bwrap_host" "$bundle/libexec/bwrap"
    pass "bundled bwrap runs under emulation (namespaces use the host bwrap)"
  fi

  probe_launcher "$bundle" host
  if [[ -d /nix/store ]]; then
    probe_launcher "$bundle" nix-store-mount
  fi
  # The emulator is a host store path, so a foreign architecture cannot run without /nix.
  if [[ $arch == "$native_arch" ]]; then
    probe_launcher "$bundle" foreign
  fi

  if $smoke && [[ $kind == AppImage ]]; then
    timeout=120
    [[ $arch == "$native_arch" ]] || timeout=600
    smoke_test "$root" host "$display" "$timeout" "$artifact"
    display=$((display - 1))
    # NixOS runs AppImages through appimage-run when its binfmt handler is enabled.
    # appimage-run starts the unmodified AppImage, so its bwrap must be able to run natively.
    if [[ $arch == "$native_arch" ]] && command -v appimage-run >/dev/null; then
      smoke_test "$root" appimage-run "$display" "$timeout" "$artifact"
      display=$((display - 1))
    fi
    if [[ $arch == "$native_arch" ]]; then
      smoke_test "$root" foreign "$display" "$timeout" "$artifact"
      display=$((display - 1))
    fi
  fi
done
printf 'All Linux bundle tests passed.\n'
