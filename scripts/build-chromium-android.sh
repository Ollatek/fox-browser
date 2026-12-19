#!/usr/bin/env bash
set -Eeuo pipefail

# Run on a persistent Ubuntu x86-64 self-hosted runner.
# Chromium source and output are intentionally kept outside this Git repository.
ROOT="${CHROMIUM_ROOT:-$HOME/chromium}"
DEPOT_TOOLS="${DEPOT_TOOLS:-$HOME/depot_tools}"
OUT="${CHROMIUM_OUT:-out/FoxArm64}"

fail() { echo "ERROR: $*" >&2; exit 1; }

[[ "$(uname -s)" == "Linux" ]] || fail "Chromium Android builds require Linux."
[[ "$(uname -m)" == "x86_64" ]] || fail "Use an x86-64 Linux build host."
command -v git >/dev/null || fail "Git is required."
command -v python3 >/dev/null || fail "Python 3 is required."
command -v df >/dev/null || fail "df is required."

AVAILABLE_GB="$(df -BG "$HOME" | awk 'NR==2 {gsub(/G/,"",$4); print $4}')"
[[ "${AVAILABLE_GB:-0}" -ge 100 ]] || fail "At least 100 GB free disk is required; found ${AVAILABLE_GB:-unknown} GB."

if [[ ! -d "$DEPOT_TOOLS/.git" ]]; then
  git clone https://chromium.googlesource.com/chromium/tools/depot_tools.git "$DEPOT_TOOLS"
fi
export PATH="$DEPOT_TOOLS:$PATH"
export DEPOT_TOOLS_UPDATE=0

mkdir -p "$ROOT"
if [[ ! -f "$ROOT/.gclient" ]]; then
  cd "$ROOT"
  fetch --nohooks --no-history android
fi

cd "$ROOT/src"
if [[ ! -d build ]]; then
  fail "Chromium checkout is incomplete: $ROOT/src"
fi

# Install dependencies and hooks once on the persistent machine; safe to rerun.
if [[ "${SKIP_SYSTEM_DEPS:-0}" != "1" ]]; then
  sudo build/install-build-deps.sh
fi
gclient runhooks

mkdir -p "out"
if [[ ! -f "$OUT/args.gn" ]]; then
  mkdir -p "$OUT"
  cat > "$OUT/args.gn" <<'GN'
target_os = "android"
target_cpu = "arm64"
is_debug = true
is_component_build = false
GN
fi

gn gen "$OUT"
autoninja -C "$OUT" chrome_public_apk

APK="$ROOT/src/$OUT/apks/ChromePublic.apk"
[[ -f "$APK" ]] || fail "Build finished but expected APK was not found at $APK"
mkdir -p "$GITHUB_WORKSPACE/artifacts"
cp "$APK" "$GITHUB_WORKSPACE/artifacts/fox-chromium-baseline-arm64.apk"
sha256sum "$GITHUB_WORKSPACE/artifacts/fox-chromium-baseline-arm64.apk"
echo "Chromium baseline APK created. This is an unbranded upstream baseline, not yet Fox Browser."
