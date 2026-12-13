#!/usr/bin/env bash
# Baut dist/opencraft-eingabe-1.0.0.jar (Nur-Server-Mod, nicht im Pack). Braucht aus PrismLauncher: JDK, sponge-mixin,
# das 26.3-Client-Jar (enthält auch die Server-Klassen; 26.x ist nicht obfuskiert) und dessen Bibliotheken laut Prism-Meta.
# Reproduzierbar: feste Zeit, sortierte Einträge, kein Manifest. Prüfsumme steht am Ende und im Pack-README.
set -euo pipefail
cd "$(dirname "$0")"
prism="${PRISM:-$HOME/.local/share/PrismLauncher}"
jdk="${JDK:-$prism/java/java-runtime-epsilon/bin}"
lib="$prism/libraries"
neueste() { find "$lib/$1" -name '*.jar' | sort -V | tail -1; }
mixin=$(neueste net/fabricmc/sponge-mixin)
client="$lib/com/mojang/minecraft/26.3/minecraft-26.3-client.jar"
test -f "$mixin" && test -f "$client" || { echo "sponge-mixin oder Client-Jar 26.3 fehlt" >&2; exit 1; }
# Bibliotheken von Minecraft 26.3 (ohne natives/LWJGL), Pfade nach Maven-Schema
mclibs=$(python3 -I -c '
import json, sys
for l in json.load(open(sys.argv[1]))["libraries"]:
    teile = l["name"].split(":")
    if len(teile) == 3 and "lwjgl" not in teile[0]:
        g, a, v = teile
        print("/".join([sys.argv[2], *g.split("."), a, v, a + "-" + v + ".jar"]))
' "$prism/meta/net.minecraft/26.3.json" "$lib" | while read -r f; do test -f "$f" && printf '%s:' "$f"; done)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir -p "$out/k" dist
mapfile -t quellen < <(find src -name '*.java' | LC_ALL=C sort)
"$jdk/javac" --release 25 -proc:none -encoding UTF-8 -Xlint:all,-classfile -Werror \
	-cp "$mixin:$mclibs$client" -d "$out/k" "${quellen[@]}"
cp resources/* "$out/k/"
ziel=dist/opencraft-eingabe-1.0.0.jar
rm -f "$ziel"
mapfile -t dateien < <(cd "$out/k" && find . -type f | sed 's|^\./||' | LC_ALL=C sort)
args=()
for d in "${dateien[@]}"; do args+=(-C "$out/k" "$d"); done
"$jdk/jar" --create --no-manifest --date=2026-12-13T00:00:00Z --file "$ziel" "${args[@]}"
sha256sum "$ziel"
