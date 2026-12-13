#!/usr/bin/env bash
# Baut pack/mods/opencraft-biom-namen-1.0.0.jar (nur Sprachdateien). Braucht das JDK aus PrismLauncher.
# Danach pack/index.toml und pack/pack.toml aktualisieren (packwiz refresh).
set -euo pipefail
cd "$(dirname "$0")"
prism="${PRISM:-$HOME/.local/share/PrismLauncher}"
jdk="${JDK:-$prism/java/java-runtime-epsilon/bin}"
"$jdk/jar" --create --date=2026-12-13T00:00:00Z --file ../../pack/mods/opencraft-biom-namen-1.0.0.jar -C resources .
