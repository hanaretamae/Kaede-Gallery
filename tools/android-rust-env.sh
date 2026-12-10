# Configures the current shell to build the Android Rust library.
# Source it inside `nix develop` before Android Gradle tasks:
#   source tools/android-rust-env.sh
# Android Rust targets are built with Rustup, as in tools/release.sh; the Nix
# Rust toolchain does not include the Android standard libraries.

kaede_android_rust_env() {
  local rust_toolchain=1.100.1
  local target triple upper ndk_bin rustc_path rustdoc_path

  if [[ -z ${ANDROID_NDK_HOME:-} ]]; then
    echo "error: ANDROID_NDK_HOME is not set; enter nix develop first" >&2
    return 1
  fi
  if ! command -v rustup >/dev/null; then
    echo "error: Rustup is required; enter nix develop first" >&2
    return 1
  fi
  if ! rustup run "$rust_toolchain" rustc --version >/dev/null 2>&1; then
    echo "error: Rustup toolchain $rust_toolchain is not installed; run: rustup toolchain install $rust_toolchain" >&2
    return 1
  fi
  for target in aarch64-linux-android x86_64-linux-android; do
    if ! rustup target list --installed --toolchain "$rust_toolchain" | grep -Fxq "$target"; then
      echo "error: Rust target $target is missing; run: rustup target add $target --toolchain $rust_toolchain" >&2
      return 1
    fi
  done
  rustc_path=$(rustup which rustc --toolchain "$rust_toolchain") || return 1
  rustdoc_path=$(rustup which rustdoc --toolchain "$rust_toolchain") || return 1
  ndk_bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
  if [[ ! -x $ndk_bin/aarch64-linux-android23-clang || ! -x $ndk_bin/x86_64-linux-android23-clang ]]; then
    echo "error: Android NDK compiler was not found" >&2
    return 1
  fi

  export RUSTUP_TOOLCHAIN=$rust_toolchain
  export RUSTC=$rustc_path
  export RUSTDOC=$rustdoc_path
  export PATH="$(dirname "$rustc_path"):$PATH"
  for triple in aarch64 x86_64; do
    upper=${triple^^}
    export "CC_${triple}_linux_android=$ndk_bin/${triple}-linux-android23-clang"
    export "CXX_${triple}_linux_android=$ndk_bin/${triple}-linux-android23-clang++"
    export "AR_${triple}_linux_android=$ndk_bin/llvm-ar"
    export "RANLIB_${triple}_linux_android=$ndk_bin/llvm-ranlib"
    export "CARGO_TARGET_${upper}_LINUX_ANDROID_LINKER=$ndk_bin/${triple}-linux-android23-clang"
  done
}

kaede_android_rust_env
