#!/usr/bin/env bash
# Baut pack/mods/opencraft-polytone-fix-1.0.0.jar. Braucht JDK, sponge-mixin, das 26.3-Client-Jar aus PrismLauncher und
# das Polytone-Jar der Instanz (nur zum Übersetzen). Danach pack/index.toml und pack/pack.toml aktualisieren (packwiz refresh).
set -euo pipefail
cd "$(dirname "$0")"
prism="${PRISM:-$HOME/.local/share/PrismLauncher}"
jdk="${JDK:-$prism/java/java-runtime-epsilon/bin}"
mixin=$(find "$prism/libraries/net/fabricmc/sponge-mixin" -name '*.jar' | sort -V | tail -1)
client="$prism/libraries/com/mojang/minecraft/26.3/minecraft-26.3-client.jar"
polytone="${POLYTONE:-$(find "$prism/instances" -path '*/mods/polytone-26.3-6.9.1-fabric.jar' | head -1)}"
test -f "$client" && test -f "$polytone" || { echo "Client-Jar oder Polytone-Jar fehlt"; exit 1; }
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
"$jdk/javac" --release 25 -proc:none -cp "$mixin:$client:$polytone" -d "$out" src/de/opencraft/polytonefix/PolytoneMixin.java
cp resources/* "$out/"
"$jdk/jar" --create --date=2026-12-13T00:00:00Z --file ../../pack/mods/opencraft-polytone-fix-1.0.0.jar -C "$out" .
