#!/usr/bin/env bash
# Baut pack/mods/opencraft-voxy-quiet-1.0.0.jar. Braucht JDK und sponge-mixin aus PrismLauncher.
# Danach pack/index.toml und pack/pack.toml aktualisieren (packwiz refresh).
set -euo pipefail
cd "$(dirname "$0")"
prism="${PRISM:-$HOME/.local/share/PrismLauncher}"
jdk="${JDK:-$prism/java/java-runtime-epsilon/bin}"
mixin=$(find "$prism/libraries/net/fabricmc/sponge-mixin" -name '*.jar' | sort -V | tail -1)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
"$jdk/javac" --release 21 -proc:none -cp "$mixin" -d "$out" src/de/opencraft/voxyquiet/LoggerMixin.java
cp resources/* "$out/"
"$jdk/jar" --create --date=2026-12-13T00:00:00Z --file ../../pack/mods/opencraft-voxy-quiet-1.0.0.jar -C "$out" .
