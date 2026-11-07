#!/usr/bin/env bash
set -euo pipefail

# Usage:
#   tools/update-gradle-dependencies.sh [x86_64-linux|aarch64-linux]
#     Adds the dependencies resolved on one system to kotlin/deps.json.
#   tools/update-gradle-dependencies.sh --prune
#     Regenerates kotlin/deps.json from the x86_64 desktop package and the AArch64
#     cross build, dropping versions those builds no longer resolve. Entries for
#     artifacts neither build resolves, such as native aarch64-linux artifacts,
#     are kept; refresh them with the aarch64-linux mode on an aarch64 host.
usage() {
  echo "usage: $0 [x86_64-linux|aarch64-linux|--prune]" >&2
  exit 2
}

prune=false
case "${1:-x86_64-linux}" in
  x86_64-linux|aarch64-linux) packages=("packages.${1:-x86_64-linux}.kmpDesktop") ;;
  --prune)
    prune=true
    packages=(
      packages.x86_64-linux.kmpDesktop
      packages.x86_64-linux.aarch64Cross
    )
    ;;
  *) usage ;;
esac

repo_root=$(git rev-parse --show-toplevel)
cd "$repo_root"

temporary_dir=$(mktemp -d "${TMPDIR:-/tmp}/kaede-gradle-deps.XXXXXXXX")
trap 'rm -rf -- "$temporary_dir"' EXIT

generate() {
  local package=$1 generated_data=$2 system update_script temporary_script
  system=${package#packages.}
  system=${system%%.*}
  update_script=$(nix build --system "$system" --no-link --print-out-paths \
    ".#$package.mitmCache.updateScript")
  temporary_script="$temporary_dir/update-${package//./-}.sh"
  python3 - "$update_script" "$temporary_script" "$generated_data" <<'PY'
import re
import sys
from pathlib import Path

source = Path(sys.argv[1]).read_text(encoding="utf-8")
match = re.search(r'^outPath="([^"]+)"$', source, re.MULTILINE)
if match is None:
    raise SystemExit("error: Nix Gradle updater has no output path")
source = source[: match.start(1)] + sys.argv[3] + source[match.end(1) :]
Path(sys.argv[2]).write_text(source, encoding="utf-8")
PY
  chmod 700 "$temporary_script"
  "$temporary_script"
}

generated_files=()
for package in "${packages[@]}"; do
  generated_files+=("$temporary_dir/deps-${package//./-}.json")
  generate "$package" "${generated_files[-1]}"
done

python3 - "$repo_root/kotlin/deps.json" "$prune" "${generated_files[@]}" <<'PY'
import json
import os
import sys
import tempfile
from pathlib import Path


def merge(existing, incoming, path="deps.json"):
    if isinstance(existing, dict) and isinstance(incoming, dict):
        result = dict(existing)
        for key, value in incoming.items():
            child_path = f"{path}.{key}"
            if key in result:
                result[key] = merge(result[key], value, child_path)
            else:
                result[key] = value
        return result
    if existing == incoming:
        return existing
    raise SystemExit(f"error: conflicting Gradle dependency lock entry at {path}")


def artifact(key):
    # "group#artifact/version" entries are grouped by artifact; other keys stand alone.
    return key.rsplit("/", 1)[0] if "#" in key else key


manifest_path = Path(sys.argv[1])
prune = sys.argv[2] == "true"
existing = json.loads(manifest_path.read_text(encoding="utf-8"))
merged = {} if prune else existing
for generated_path in map(Path, sys.argv[3:]):
    merged = merge(merged, json.loads(generated_path.read_text(encoding="utf-8")))
if prune:
    for repository, entries in existing.items():
        if not isinstance(entries, dict):
            merged.setdefault(repository, entries)
            continue
        resolved = {artifact(key) for key in merged.get(repository, {})}
        kept = {
            key: value
            for key, value in entries.items()
            if artifact(key) not in resolved
        }
        if kept:
            merged[repository] = merge(merged.get(repository, {}), kept, repository)
with tempfile.TemporaryDirectory(
    prefix=".gradle-deps-", dir=manifest_path.parent
) as temporary_dir:
    merged_path = Path(temporary_dir) / "deps.json"
    merged_path.write_text(
        json.dumps(merged, indent=1, sort_keys=True) + "\n", encoding="utf-8"
    )
    os.replace(merged_path, manifest_path)
PY
