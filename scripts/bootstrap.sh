#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM="$ROOT/upstream"
REV=f669267e2547fddca04d0bc699739137085eb633
if [[ -e "$UPSTREAM" ]]; then
  echo "upstream/ already exists; preserve your work and use a clean checkout before bootstrapping again." >&2
  exit 1
fi
git init "$UPSTREAM"
git -C "$UPSTREAM" remote add origin https://github.com/schwabe/ics-openvpn.git
git -C "$UPSTREAM" fetch --depth 1 origin refs/tags/v0.7.69
git -C "$UPSTREAM" checkout --detach FETCH_HEAD
[[ "$(git -C "$UPSTREAM" rev-parse HEAD)" == "$REV" ]] || { echo "Unexpected upstream revision"; exit 1; }
git -C "$UPSTREAM" submodule update --init --recursive
python3 "$ROOT/scripts/apply_overlay.py" "$UPSTREAM"
bash "$ROOT/scripts/xray.sh"
# The universal APK includes native OpenVPN and Xray libraries for four ABIs.
if [[ "${GITHUB_ACTIONS:-}" == "true" ]]; then
  printf '\norg.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8\norg.gradle.workers.max=4\n' >> "$UPSTREAM/gradle.properties"
fi
