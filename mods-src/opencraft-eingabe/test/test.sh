#!/usr/bin/env bash
# Lokaler Test von opencraft_eingabe: Fabric-Dedicated-Server 26.3, zusammengesetzt aus den Prism-Bibliotheken (Fabric Loader
# 0.19.5, Client-Jar 26.3 mit den Server-Klassen). Im mods-Ordner: der Mod, der Testtreiber (testmod/, schickt Pakete durch
# den echten Handler und stoppt den Server) und als Gegenprobe opencraft-polytone-fix (environment client, darf nicht laden).
# Kein Netz: online-mode=false, Port nur auf 127.0.0.1. Setzt eula=true in einem Wegwerf-Ordner.
#   test/test.sh [Arbeitsordner]             Standard: neuer Ordner unter ${TMPDIR:-/tmp}
#   NUR_MOD=1 test/test.sh [Arbeitsordner]   nur der Mod: starten, nach "Done" per "stop" beenden, Start prüfen
set -euo pipefail
hier=$(cd "$(dirname "$0")" && pwd)
mod=$(dirname "$hier")
pack=$(cd "$mod/../../pack" && pwd)
prism="${PRISM:-$HOME/.local/share/PrismLauncher}"
jdk="${JDK:-$prism/java/java-runtime-epsilon/bin}"
lib="$prism/libraries"
client="$lib/com/mojang/minecraft/26.3/minecraft-26.3-client.jar"

"$mod/build.sh"

work=${1:-$(mktemp -d "${TMPDIR:-/tmp}/opencraft-eingabe-test.XXXXXX")}
mkdir -p "$work/mods"
work=$(cd "$work" && pwd)
echo "Arbeitsordner: $work"

# Bibliotheken laut Prism-Meta: Fabric Loader (mit ASM, Mixin), Intermediary, Minecraft 26.3 (ohne natives/LWJGL)
cp=$(python3 -I -c '
import json, sys
lib = sys.argv[1]
for meta in sys.argv[2:]:
    for l in json.load(open(meta))["libraries"]:
        teile = l["name"].split(":")
        if len(teile) == 3 and "lwjgl" not in teile[0]:
            g, a, v = teile
            print("/".join([lib, *g.split("."), a, v, a + "-" + v + ".jar"]))
' "$lib" "$prism/meta/net.fabricmc.fabric-loader/0.19.5.json" "$prism/meta/net.fabricmc.intermediary/26.3.json" \
	"$prism/meta/net.minecraft/26.3.json" | while read -r f; do test -f "$f" && printf '%s:' "$f"; done)
cp="$cp$client"

# Testtreiber bauen (nur lokal, nie ausliefern)
k=$(mktemp -d)
trap 'rm -rf "$k"' EXIT
mapfile -t quellen < <(find "$hier/testmod/src" -name '*.java' | LC_ALL=C sort)
"$jdk/javac" --release 25 -proc:none -encoding UTF-8 -Xlint:all,-classfile -Werror \
	-cp "$cp:$mod/dist/opencraft-eingabe-1.0.0.jar" -d "$k" "${quellen[@]}"
cp "$hier/testmod/"*.json "$k/"
rm -f "$work/mods/"*.jar
cp "$mod/dist/opencraft-eingabe-1.0.0.jar" "$work/mods/"
if [ "${NUR_MOD:-0}" != 1 ]; then
	"$jdk/jar" --create --no-manifest --file "$work/mods/opencraft-eingabe-test.jar" -C "$k" .
	cp "$pack/mods/opencraft-polytone-fix-1.0.0.jar" "$work/mods/"
fi
ls -l "$work/mods"

rm -rf "$work/welt" "$work/logs"
echo "eula=true" > "$work/eula.txt"
cat > "$work/server.properties" <<'EOF'
online-mode=false
server-ip=127.0.0.1
server-port=25599
enable-rcon=false
enable-query=false
level-name=welt
level-type=minecraft\:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}
generate-structures=false
view-distance=3
simulation-distance=3
max-players=2
spawn-protection=0
EOF

# Beispiel-Dialog als Datapack: der Server prüft ihn beim Start mit dem 26.3-Codec; menue.json ist nur eine Attrappe
# für das Ziel von „Zurück“
dp="$work/welt/datapacks/opencraft-eingabe-beispiel"
mkdir -p "$dp/data/melder/dialog"
printf '%s\n' '{"pack": {"description": "opencraft_eingabe Beispiel (nur Test)", "min_format": 121, "max_format": 121}}' \
	> "$dp/pack.mcmeta"
cp "$mod/beispiel/problem.json" "$dp/data/melder/dialog/problem.json"
printf '%s\n' '{"type": "minecraft:notice", "title": "Menü (Attrappe)"}' > "$dp/data/melder/dialog/menue.json"
cp "$mod/beispiel/handtest.txt" "$work/handtest.txt"

cd "$work"
status=0
starten() {
	timeout 300 "$jdk/java" -Xmx2G -Dlog4j.configurationFile="$hier/log4j2.xml" -cp "$cp" \
		net.fabricmc.loader.impl.launch.knot.KnotServer nogui
}
if [ "${NUR_MOD:-0}" = 1 ]; then
	# Konsole: nach "Done (" ein "stop" schicken (danach EOF; der Server liest die Konsole nur, beendet sich nicht davon)
	{ until grep -q 'Done (' logs/latest.log 2>/dev/null; do sleep 0.5; done; echo stop; } \
		| starten > konsole.txt 2>&1 || status=$?
	echo "Server beendet, Exit $status"
	python3 -I "$hier/pruefen.py" "$work/logs/latest.log" "$status" --nur-mod
else
	starten > konsole.txt 2>&1 < /dev/null || status=$?
	echo "Server beendet, Exit $status"
	python3 -I "$hier/pruefen.py" "$work/logs/latest.log" "$status"
fi
