#!/usr/bin/env bash
# Runs the Android instrumented tests on a disposable API 36 x86_64 emulator.
# Use inside `nix develop .#android-test`. Extra arguments are passed to Gradle.
set -euo pipefail

fail() {
  echo "error: $*" >&2
  exit 1
}

[[ -n ${KAEDE_ANDROID_EMULATOR_SDK:-} ]] ||
  fail "KAEDE_ANDROID_EMULATOR_SDK is not set; run inside 'nix develop .#android-test'"
[[ -n ${ANDROID_HOME:-} && -n ${ANDROID_NDK_HOME:-} ]] || fail "the Android SDK/NDK environment is not set"
[[ -r /dev/kvm && -w /dev/kvm ]] || fail "/dev/kvm is not accessible; enable KVM and add the user to the kvm group"

repo_root=$(git rev-parse --show-toplevel)
emulator_sdk=$KAEDE_ANDROID_EMULATOR_SDK
emulator_bin=$emulator_sdk/emulator/emulator
adb=$ANDROID_HOME/platform-tools/adb
[[ -x $emulator_bin ]] || fail "the Android emulator was not found"
[[ -x $adb ]] || fail "adb was not found"

# Android Rust targets are built with Rustup, as in tools/release.sh.
rust_toolchain=1.98.1
rustup run "$rust_toolchain" rustc --version >/dev/null 2>&1 ||
  fail "Rustup toolchain $rust_toolchain is not installed"
for target in aarch64-linux-android x86_64-linux-android; do
  rustup target list --installed --toolchain "$rust_toolchain" | grep -Fxq "$target" ||
    fail "Rust target $target is missing; run: rustup target add $target --toolchain $rust_toolchain"
done
export RUSTUP_TOOLCHAIN=$rust_toolchain
RUSTC=$(rustup which rustc --toolchain "$rust_toolchain")
RUSTDOC=$(rustup which rustdoc --toolchain "$rust_toolchain")
export RUSTC RUSTDOC
rust_bin=$(dirname "$RUSTC")
export PATH="$rust_bin:$PATH"
ndk_bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
[[ -x $ndk_bin/aarch64-linux-android23-clang && -x $ndk_bin/x86_64-linux-android23-clang ]] ||
  fail "Android NDK compiler was not found"
for triple in aarch64 x86_64; do
  upper=${triple^^}
  export "CC_${triple}_linux_android=$ndk_bin/${triple}-linux-android23-clang"
  export "CXX_${triple}_linux_android=$ndk_bin/${triple}-linux-android23-clang++"
  export "AR_${triple}_linux_android=$ndk_bin/llvm-ar"
  export "RANLIB_${triple}_linux_android=$ndk_bin/llvm-ranlib"
  export "CARGO_TARGET_${upper}_LINUX_ANDROID_LINKER=$ndk_bin/${triple}-linux-android23-clang"
done

# The AVD lives outside the repository and is wiped on every boot.
avd_name=kaede-api36
avd_home=${KAEDE_ANDROID_AVD_HOME:-${XDG_CACHE_HOME:-$HOME/.cache}/kaede-gallery/android-avd}
mkdir -p "$avd_home/$avd_name.avd"
cat >"$avd_home/$avd_name.ini" <<EOF
avd.ini.encoding=UTF-8
path=$avd_home/$avd_name.avd
target=android-36
EOF
cat >"$avd_home/$avd_name.avd/config.ini" <<'EOF'
PlayStore.enabled=false
abi.type=x86_64
disk.dataPartition.size=4G
hw.cpu.arch=x86_64
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
hw.keyboard=yes
hw.lcd.density=420
hw.lcd.height=2400
hw.lcd.width=1080
hw.ramSize=2048
image.sysdir.1=system-images/android-36/default/x86_64/
tag.id=default
EOF

port=${KAEDE_ANDROID_EMULATOR_PORT:-5584}
serial=emulator-$port
window_args=(-no-window)
[[ ${KAEDE_ANDROID_EMULATOR_WINDOW:-0} == 1 ]] && window_args=()

if "$adb" devices | grep -q "^${serial}[[:space:]]"; then
  fail "$serial is already running; stop it or set KAEDE_ANDROID_EMULATOR_PORT"
fi

emulator_log=$(mktemp "${TMPDIR:-/tmp}/kaede-android-emulator.XXXXXXXX.log")
ANDROID_HOME=$emulator_sdk ANDROID_SDK_ROOT=$emulator_sdk ANDROID_AVD_HOME=$avd_home \
  "$emulator_bin" -avd "$avd_name" -port "$port" "${window_args[@]}" \
  -no-audio -no-boot-anim -no-snapshot -wipe-data -no-metrics -gpu swiftshader_indirect \
  >"$emulator_log" 2>&1 &
emulator_pid=$!

cleanup() {
  "$adb" -s "$serial" emu kill >/dev/null 2>&1 || true
  for _ in $(seq 1 30); do
    kill -0 "$emulator_pid" 2>/dev/null || break
    sleep 1
  done
  kill "$emulator_pid" 2>/dev/null || true
  rm -f -- "$emulator_log"
}
trap cleanup EXIT

echo "Waiting for $serial to boot..."
boot_deadline=$((SECONDS + ${KAEDE_ANDROID_BOOT_TIMEOUT:-300}))
until [[ $("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]; do
  if ! kill -0 "$emulator_pid" 2>/dev/null; then
    cat "$emulator_log" >&2
    fail "the emulator exited before booting"
  fi
  if ((SECONDS >= boot_deadline)); then
    tail -n 50 "$emulator_log" >&2
    fail "the emulator did not boot in time"
  fi
  sleep 2
done

for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$adb" -s "$serial" shell settings put global "$setting" 0
done

cd "$repo_root/kotlin"
ANDROID_SERIAL=$serial ./gradlew :androidApp:connectedDebugAndroidTest "$@"
