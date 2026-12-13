# OpenCraft Eingabe 1.0.0 (Nur-Server-Mod)

Freitext aus Vanilla-Dialogen für den Melder. Ein Dialog-Knopf mit `minecraft:dynamic/custom` schickt
`ServerboundCustomClickActionPacket(id, nutzdaten)`. Vanilla 26.3 schreibt das nur auf `debug` und ohne Spieler. Dieser
Mod schreibt jede Aktion im Namensraum `opencraft` als **eine** INFO-Zeile ins Server-Log. Er führt nichts aus und
antwortet dem Spieler nicht; das macht der Melder. Alle anderen Aktionen laufen unverändert weiter (der Mod bricht
nichts ab). Spieler brauchen den Mod nicht (`environment: server`).

Plan: system-docs `audits/claude_2026-12-13-plan-opencraft-menue-raenge-erfolge.md`, Recherche
`audits/claude_2026-12-13-recherche-opencraft-server-mods.md`.

## Logzeile (Vertrag mit dem Melder)

```
[20:20:29] [Server thread/INFO]: OpenCraft-Eingabe <name> <uuid> <id> <snbt>
[20:15:03] [Server thread/INFO]: OpenCraft-Eingabe-Drossel <name> <uuid> <id>
```

- Lesen: Nachricht nach `]: ` mit `split(" ", 4)`. Nur Zeilen mit `[Server thread/INFO]: OpenCraft-Eingabe ` gelten.
  Chat kann diese Stelle nicht erzeugen (Chat steht als `<Name> …` oder `[Not Secure] <Name> …` dort).
- `<name>`: Spielername, nur `[A-Za-z0-9_]`, höchstens 16 Zeichen; andere Zeichen werden `?`.
- `<uuid>`: UUID des Spielers. `<id>`: z. B. `opencraft:problem`, länger als 100 Zeichen gekürzt mit `…`.
- `<snbt>`: Rest der Zeile, die Nutzdaten als SNBT (`Tag.toString()`); `-` ohne Nutzdaten.
  - Aus einem Dialog kommt ein Compound mit den `key`s der Inputs: Text und Auswahl als String, Schalter als `1b`/`0b`,
    Zahlenregler als Float (`3.5f`). Beispiel: `{text:"Kiste an der Mobfarm ist leer.\nSeit gestern."}`.
  - Escapes: Vanilla schreibt `\b \t \n \f \r`, andere Zeichen unter 0x20 als `\xHH`, `\\`, `\"` oder `\'` (je
    nach Anführungszeichen). Der Mod maskiert zusätzlich, was Vanilla roh lässt: DEL, C1-Steuerzeichen, U+2028/2029,
    Bidi-Steuerzeichen (U+202A–202E, U+2066–2069) als `\uXXXX`. Die Zeile enthält damit kein Steuerzeichen.
  - Länger als 2000 Zeichen: gekürzt, letztes Zeichen `…`. Vollständiges SNBT endet nie so; gekürzt heißt: nicht
    lesbar, als verworfen behandeln. Ein Dialog-Textfeld mit `max_length` 256 bleibt weit darunter.
  - Lesehilfe für Python: `lies_snbt()` in `test/pruefen.py` (verlustfrei geprüft, siehe Test).
- Drosselung je Spieler (UUID): höchstens eine Eingabe je Sekunde. Der Überschuss wird verworfen; einmal je Serie
  kommt eine `OpenCraft-Eingabe-Drossel`-Zeile (Präfix mit Bindestrich, passt nicht auf `OpenCraft-Eingabe `).
- Nur die Spielphase. In der Konfigurationsphase gibt es keinen Spieler; dort schreibt der Mod nichts.

## Belege (javap, Client-Jar 26.3)

- `ServerCommonPacketListenerImpl.handleCustomClickAction`: erst
  `PacketUtils.ensureRunningOnSameThread(packet, this, server.packetProcessor())`, dann
  `server.handleCustomClickAction(id, payload)` (nur `LOGGER.debug("Received custom click action {} with payload {}")`).
  Weder die Spiel- noch die Konfigurationsphase überschreiben die Methode.
- `ensureRunningOnSameThread`: Ist `PacketProcessor.isSameThread()` falsch, reiht `scheduleIfPossible` das Paket ein und
  wirft `RunningOnDifferentThreadException`. Der `PacketProcessor` gehört zum Thread aus dem Konstruktor von
  `MinecraftServer`; abgearbeitet wird er in `processPacketsAndTick` (`processQueuedPackets`). Der Mixin sitzt direkt vor
  `server.handleCustomClickAction`, läuft also nur auf dem Server-Thread (`@At INVOKE`, `require = 1`).
- Nutzdaten: `CustomAll.createAction(Map)` nimmt `additions` (sonst leeres Compound) und legt je Input
  `key → ValueGetter.asTag()` hinein, dann `ClickEvent.Custom(id, Optional.of(compound))`. Der Client
  (`DialogControlSet`) füllt die Map mit `Input.key()`; Textfeld und Auswahl liefern `StringTag`, Schalter `ByteTag`,
  Regler `FloatTag`. `ClientCommonPacketListenerImpl$CommonDialogAccess.sendCustomAction` schickt das Paket.
- Grenzen von Vanilla: Nutzdaten höchstens 65536 Byte, NBT 32768 Byte, Tiefe 16. Textfeld: `max_length` Standard 32,
  `multiline.height` 1–512.
- `DialogScreen.runAction`: Folgebildschirm aus `after_action` (none → bleibt, close → vorheriger,
  wait_for_response → Wartebildschirm), danach das Klick-Ereignis. Mit `wait_for_response` hätte „Zurück“
  (`show_dialog`) den Wartebildschirm als Vorgänger; das Beispiel nutzt darum `close` (Standard).
- Fabric Loader 0.19.5, `ModDiscoverer`: nur Kandidaten mit `loadsInEnvironment(envType)` werden geladen.

## Beispiel-Dialog

`beispiel/problem.json` (für `data/melder/dialog/problem.json`): mehrzeiliges Textfeld `text` (höchstens 256 Zeichen,
6 Zeilen), „Senden“ = `dynamic/custom` `opencraft:problem`, „Zurück“ = `show_dialog` `melder:menue`. Der Test lädt ihn
als Datapack (26.3-Codec) und löst „Senden“ wie der Client aus. „Vorschlag“ geht genauso mit `opencraft:vorschlag`.

## Bauen und testen

```bash
mods-src/opencraft-eingabe/build.sh
```

Braucht nur PrismLauncher (JDK 25, sponge-mixin, Client-Jar 26.3 und dessen Bibliotheken). Reproduzierbar (feste Zeit,
sortierte Einträge, kein Manifest): `dist/opencraft-eingabe-1.0.0.jar`, SHA-256
`cd8de263c6a94bb92120742df5f01d821372a156c0725b361555d472784937f5`.

```bash
mods-src/opencraft-eingabe/test/test.sh
```

Startet einen lokalen Fabric-Dedicated-Server 26.3 aus den Prism-Bibliotheken (offline, nur 127.0.0.1, Wegwerf-Ordner,
`eula=true`). Der Testtreiber (`test/testmod/`, nie ausliefern) schickt Pakete durch den echten Vanilla-Handler,
auch von einem fremden Thread, lädt den Beispiel-Dialog, liest den Handtest-Befehl mit dem Dialog-Codec und stoppt den
Server; `test/pruefen.py` prüft das Log (24 Prüfungen, etwa 17 s). `NUR_MOD=1 test/test.sh` startet nur den Mod und beendet per `stop` (7 Prüfungen).
Polytone Fix liegt als Gegenprobe im Testordner und darf nicht laden.

## Deploy-Vorschlag (nicht ausgeführt)

Wie `diorama-pflicht` über den Mount `./mods:/mods:ro` in infra-vps `configs/minecraft/compose.yaml`; das Image
kopiert `/mods` bei jedem Start nach `/data/mods`. Nicht über das Pack: im Pack bekämen ihn alle Spieler, und die
Server-`.mrpack` müsste neu gebaut werden.

1. Am PC `build.sh`; die Prüfsumme muss der oben entsprechen.
2. `scp dist/opencraft-eingabe-1.0.0.jar vps:/root/docker/minecraft/mods/`, am VPS `chown 1000:1000` und `sha256sum`.
3. Bei leerem Server `docker compose restart mc`. Im Log steht in der Mod-Liste `opencraft_eingabe 1.0.0`.
4. Handtest mit dem Prism-Client (OP), noch ohne Melder-Änderung: den Befehl aus `beispiel/handtest.txt` in den Chat
   (214 Zeichen, vom Test gegen den Codec geprüft), Text eingeben, „Senden“. Erwartet: eine Zeile
   `OpenCraft-Eingabe <name> <uuid> opencraft:problem {text:"…"}` in `logs/latest.log`. Zweimal schnell „Senden“:
   eine `OpenCraft-Eingabe-Drossel`-Zeile. Liefert der Melder `melder:problem`, geht auch `/dialog show @s melder:problem`.

Rückweg: `mods/opencraft-eingabe-1.0.0.jar` **und** `data/mods/opencraft-eingabe-1.0.0.jar` löschen, `docker compose
restart mc`. Der Mod speichert nichts; die Logzeilen bleiben in den Logs.

Hinweis: `"required": true` und `require = 1`. Ändert ein Minecraft-Update die Zielmethode, startet der Server mit
dem Mod nicht. Vor jedem Versionssprung neu bauen und `test/test.sh` laufen lassen.
