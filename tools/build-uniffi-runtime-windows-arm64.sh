#!/usr/bin/env bash
# Builds the OxiKT (formerly uniffi-kotlin-multiplatform) runtime for Windows ARM64.
# The published runtime-jvm JAR has no win32-aarch64 library, so JNA cannot
# load it on ARM64 Windows. Run on a Windows ARM64 host with Rust installed.
set -euo pipefail

tag="v1.5.0"
commit="a98174816d5cd3b71f89c5c87b140e1887563387"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
dest="$root/kotlin/core/rust/src/jvmMain/resources/win32-aarch64"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

git clone --quiet --depth 1 --branch "$tag" \
  https://github.com/UbiqueInnovation/oxikt "$work/src"
test "$(git -C "$work/src" rev-parse HEAD)" = "$commit"

(cd "$work/src" && cargo build --release --locked -p oxikt-runtime \
  --target aarch64-pc-windows-msvc --target-dir "$work/target")

mkdir -p "$dest"
cp "$work/target/aarch64-pc-windows-msvc/release/oxikt_runtime.dll" "$dest/"
echo "Built $dest/oxikt_runtime.dll"
