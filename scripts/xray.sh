#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../upstream/main"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl --fail --location --retry 3 --proto '=https' --proto-redir '=https' \
  https://github.com/XTLS/libXray/releases/download/v26.12.22/libxray-android.zip -o "$tmp/core.zip"
echo "7625550ef0fae72b5687caf4966bb85341fd0f040c70b51d1e3aadbaac300c00  $tmp/core.zip" | sha256sum -c -
mkdir -p libs
unzip -p "$tmp/core.zip" '*libXray.aar' > libs/libXray.aar
unzip -p libs/libXray.aar classes.jar > "$tmp/core.jar"
# Use the Java namespace produced by this gomobile build.
class=$(unzip -Z1 "$tmp/core.jar" | grep -i '/libxray.class$' | sed 's/\.class$//;s|/|.|g')
[[ "$class" =~ ^[a-zA-Z.]+$ ]]
javap -classpath "$tmp/core.jar" "$class" | grep 'String invoke('
sed -i "s/import libXray.LibXray;/import $class;/" src/ui/java/de/blinkt/openvpn/javan/RayCore.java
