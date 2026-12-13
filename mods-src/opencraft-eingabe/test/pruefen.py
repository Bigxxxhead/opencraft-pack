#!/usr/bin/env python3
"""Prüft das Server-Log des lokalen Tests (test.sh) auf die Zeilen von opencraft_eingabe.

Aufruf: python3 -I pruefen.py logs/latest.log [Exit-Code des Servers] [--nur-mod]

Enthält einen kleinen SNBT-Leser (lies_snbt) als Vorlage für den Melder: Er dekodiert die Escapes, die der Server
schreibt (\\b \\t \\n \\f \\r \\xHH von Vanilla, \\uXXXX von der Maskierung, \\" \\' \\\\).
"""
import re
import sys
import unicodedata

PRAEFIX = "OpenCraft-Eingabe"
ZEILE = re.compile(r"^\[(\d\d:\d\d:\d\d)\] \[([^/\]]+)/([A-Z]+)\]: (.*)$")
A = "00000000-0000-4000-8000-00000000000a"
B = "00000000-0000-4000-8000-00000000000b"
C = "00000000-0000-4000-8000-00000000000c"
BEISPIEL_TEXT = "Kiste an der Mobfarm ist leer.\nSeit gestern."
TEXT_1 = ("Mein Haus brennt\nZeile 2\tTab \x07 Glocke \x7f DEL \x85 NEL \u2028 LS \u202e Bidi"
          " \"Zitat\" 'eins' \\ Backslash ÄÖÜß ✔ {} {0} ${java:version}")
VERBOTEN = re.compile("[\x00-\x1f\x7f-\x9f\u2028\u2029\u202a-\u202e\u2066-\u2069]")


def zerlege(nachricht):
    """Melder-Sicht: 'OpenCraft-Eingabe <name> <uuid> <id> <snbt>' -> (name, uuid, id, snbt)."""
    teile = nachricht.split(" ", 4)
    if len(teile) != 5 or teile[0] != PRAEFIX:
        return None
    return teile[1], teile[2], teile[3], teile[4]


class SnbtFehler(ValueError):
    pass


def lies_snbt(s):
    """SNBT -> Python (dict, list, str, int, float). Gekürzte Zeilen (Ende '…') sind kein SNBT."""
    wert, i = _wert(s, _leer(s, 0))
    if _leer(s, i) != len(s):
        raise SnbtFehler(f"Rest nach Position {i}")
    return wert


def _leer(s, i):
    while i < len(s) and s[i] in " \t":
        i += 1
    return i


def _wert(s, i):
    if i >= len(s):
        raise SnbtFehler("Ende")
    c = s[i]
    if c == "{":
        return _compound(s, i + 1)
    if c == "[":
        return _liste(s, i + 1)
    if c in "\"'":
        return _string(s, i)
    m = re.compile(r"[-+0-9a-zA-Z_.]+").match(s, i)
    if not m:
        raise SnbtFehler(f"unerwartet {c!r} an {i}")
    return _zahl_oder_wort(m.group(0)), m.end()


def _zahl_oder_wort(t):
    if t in ("true", "false"):
        return t == "true"
    m = re.fullmatch(r"([-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?)([bBsSlLfFdD]?)", t)
    if not m:
        return t
    zahl, typ = m.groups()
    if (typ and typ in "fFdD") or "." in zahl or "e" in zahl.lower():
        return float(zahl)
    return int(zahl)


def _compound(s, i):
    erg = {}
    i = _leer(s, i)
    if i < len(s) and s[i] == "}":
        return erg, i + 1
    while True:
        i = _leer(s, i)
        if s[i] in "\"'":
            schluessel, i = _string(s, i)
        else:
            m = re.compile(r"[-+0-9a-zA-Z_.]+").match(s, i)
            if not m:
                raise SnbtFehler(f"Schlüssel an {i}")
            schluessel, i = m.group(0), m.end()
        i = _leer(s, i)
        if s[i] != ":":
            raise SnbtFehler(f"':' erwartet an {i}")
        erg[schluessel], i = _wert(s, _leer(s, i + 1))
        i = _leer(s, i)
        if s[i] == ",":
            i += 1
        elif s[i] == "}":
            return erg, i + 1
        else:
            raise SnbtFehler(f"',' oder '}}' erwartet an {i}")


def _liste(s, i):
    if re.match(r"[BIL];", s[i:i + 2]):
        i += 2
    erg = []
    i = _leer(s, i)
    if s[i] == "]":
        return erg, i + 1
    while True:
        w, i = _wert(s, _leer(s, i))
        erg.append(w)
        i = _leer(s, i)
        if s[i] == ",":
            i += 1
        elif s[i] == "]":
            return erg, i + 1
        else:
            raise SnbtFehler(f"',' oder ']' erwartet an {i}")


ESC = {"b": "\b", "t": "\t", "n": "\n", "f": "\f", "r": "\r", "s": " ", "\\": "\\", "\"": "\"", "'": "'"}


def _string(s, i):
    q = s[i]
    i += 1
    out = []
    while True:
        if i >= len(s):
            raise SnbtFehler("String nicht beendet")
        c = s[i]
        if c == q:
            return "".join(out), i + 1
        if c != "\\":
            out.append(c)
            i += 1
            continue
        e = s[i + 1]
        if e in ESC:
            out.append(ESC[e])
            i += 2
        elif e in "xuU":
            n = {"x": 2, "u": 4, "U": 8}[e]
            out.append(chr(int(s[i + 2:i + 2 + n], 16)))
            i += 2 + n
        elif e == "N":
            ende = s.index("}", i)
            out.append(unicodedata.lookup(s[i + 3:ende]))
            i = ende + 1
        else:
            raise SnbtFehler(f"unbekanntes Escape \\{e}")


def nur_mod(text, zeilen, exit_server):
    """Start nur mit dem Mod: lädt, keine Fehler, keine Eingabe-Zeilen, regulär gestoppt."""
    ergebnisse = []

    def pruefe(name, ok, info=""):
        ergebnisse.append(bool(ok))
        print(("OK    " if ok else "FEHLER") + " " + name + (f"  [{info}]" if info else ""))

    m = re.search(r"Loading (\d+) mods:\n((?:\t.*\n)+)", text)
    liste = m.group(2).strip().replace("\t", "").replace("\n", "; ") if m else ""
    ids = re.findall(r"- (\S+) ", m.group(2)) if m else []
    pruefe("Server regulär beendet (Exit 0)", exit_server == 0, f"Exit {exit_server}")
    pruefe("Mod-Liste: nur Loader, Java, Minecraft und opencraft_eingabe",
           sorted(ids) == ["fabricloader", "java", "minecraft", "mixinextras", "opencraft_eingabe"], liste)
    pruefe("Server bereit (Done)", re.search(r"\]: Done \(", text))
    pruefe("per stop beendet", "Stopping server" in text)
    pruefe("keine ERROR-Zeilen", not [z for z in zeilen if z[1] == "ERROR"])
    pruefe("keine Exception, keine Mixin-Fehler", "Exception" not in text and not re.search(r"(?i)mixin.*(error|fail)", text))
    pruefe("keine Eingabe-Zeilen ohne Eingabe", not any(n.startswith(PRAEFIX) for _, _, n in zeilen))
    print(f"\n{sum(ergebnisse)} von {len(ergebnisse)} Prüfungen OK")
    sys.exit(0 if all(ergebnisse) else 1)


def main():
    pfad = sys.argv[1]
    exit_server = int(sys.argv[2]) if len(sys.argv) > 2 else 0
    text = open(pfad, encoding="utf-8").read()
    zeilen = []
    for roh in text.split("\n"):
        m = ZEILE.match(roh)
        if m:
            zeilen.append((m.group(2), m.group(3), m.group(4)))
    if "--nur-mod" in sys.argv:
        nur_mod(text, zeilen, exit_server)
    ergebnisse = []

    def pruefe(name, ok, info=""):
        ergebnisse.append((name, bool(ok)))
        print(("OK    " if ok else "FEHLER") + " " + name + (f"  [{info}]" if info else ""))

    pruefe("Server regulär beendet (Exit 0)", exit_server == 0, f"Exit {exit_server}")
    pruefe("Mod geladen: opencraft_eingabe 1.0.0", "- opencraft_eingabe 1.0.0" in text)
    pruefe("Gegenprobe: polytone-fix (environment client) nicht geladen",
           "opencraft_polytone_fix" not in text and "- opencraft_eingabe_test 1.0.0" in text)
    mixin_fehler = [z for z in text.split("\n")
                    if re.search(r"(?i)mixin", z) and re.search(r"(?i)error|fail|exception|invalid", z)]
    pruefe("keine Mixin-Fehler", not mixin_fehler, "; ".join(mixin_fehler[:3]))
    fehler = [z for z in zeilen if z[1] == "ERROR"]
    pruefe("keine ERROR-Zeilen", not fehler, "; ".join(z[2][:120] for z in fehler[:3]))
    pruefe("keine Exception im Log", "Exception" not in text,
           next((z for z in text.split("\n") if "Exception" in z), "")[:160])

    eigene = [z for z in zeilen if z[2].startswith(PRAEFIX + " ") or z[2].startswith(PRAEFIX + "-Drossel ")]
    print("\nZeilen des Mods:")
    for thread, stufe, nachricht in eigene:
        anzeige = nachricht if len(nachricht) < 220 else nachricht[:200] + f" … ({len(nachricht)} Zeichen)"
        print(f"  [{thread}/{stufe}]: {anzeige}")
    print()
    pruefe("alle Zeilen auf [Server thread/INFO]", eigene and all(t == "Server thread" and s == "INFO" for t, s, _ in eigene))
    pruefe("keine Steuer-, Trenn- oder Bidi-Zeichen roh in den Zeilen", not any(VERBOTEN.search(n) for _, _, n in eigene))

    eingaben = [zerlege(n) for _, _, n in eigene if n.startswith(PRAEFIX + " ")]
    drossel = [n for _, _, n in eigene if n.startswith(PRAEFIX + "-Drossel ")]
    erwartet = [("Testspieler", A, "opencraft:problem"), ("Zweiter_1", B, "opencraft:vorschlag"),
                ("B?ser?Name", C, "opencraft:problem"), ("Testspieler", A, "opencraft:fremd"),
                ("Testspieler", A, "opencraft:lang"), ("Testspieler", A, "opencraft:leer"),
                ("Zweiter_1", B, "opencraft:formular"), ("B?ser?Name", C, "opencraft:" + "p" * 89 + "…"),
                ("Testspieler", A, "opencraft:problem")]
    ist = [e[:3] if e else None for e in eingaben]
    pruefe("genau die erwarteten Eingaben in dieser Reihenfolge", ist == erwartet,
           f"{len(ist)} Zeilen" + ("" if ist == erwartet else f": {ist}"))
    pruefe("Drosselung: genau eine Drossel-Zeile, für Testspieler opencraft:vorschlag",
           drossel == [f"{PRAEFIX}-Drossel Testspieler {A} opencraft:vorschlag"], str(drossel))
    pruefe("Drosselung je Spieler: Zweiter_1 in derselben Sekunde angenommen", ("Zweiter_1", B, "opencraft:vorschlag") in ist)
    alles = "\n".join(n for _, _, n in eigene)
    pruefe("fremde Namensräume und Überschuss nicht im Log",
           not any(w in alles for w in ("fremd 1", "fremd 2", "zu schnell", "irgendwas", "andere:problem")))
    nr = {i: e for i, e in enumerate(eingaben)} if ist == erwartet else {}
    try:
        p = lies_snbt(nr[0][3])
        pruefe("SNBT verlustfrei: Steuerzeichen, Anführungszeichen, Umlaute, {} und ${…} unverändert",
               p == {"text": TEXT_1}, repr(p)[:120])
    except (SnbtFehler, KeyError, IndexError) as e:
        pruefe("SNBT verlustfrei: Steuerzeichen, Anführungszeichen, Umlaute, {} und ${…} unverändert", False, repr(e))
    try:
        f = lies_snbt(nr[6][3])
        soll = {"text": "zwei\nZeilen", "an": 1, "zahl": 3.5, "wahl": "b", "liste": ["x"]}
        pruefe("SNBT: Compound mit Text, Schalter (1b), Zahl (3.5f), Auswahl, Liste", f == soll, repr(f))
    except (SnbtFehler, KeyError, IndexError) as e:
        pruefe("SNBT: Compound mit Text, Schalter (1b), Zahl (3.5f), Auswahl, Liste", False, repr(e))
    lang = nr.get(4, (None,) * 4)[3] or ""
    pruefe("Länge begrenzt: 5000 Zeichen -> SNBT 2000 Zeichen, Ende '…'",
           len(lang) == 2000 and lang.endswith("…") and lang.startswith('{text:"xxx'), f"{len(lang)} Zeichen")
    pruefe("ohne Nutzdaten: '-'", nr.get(5, (None,) * 4)[3] == "-")
    pruefe("Netzwerk-Thread: eingereiht (RunningOnDifferentThreadException) ...",
           ("Testfremd", "INFO", "OpenCraft-Test fremd: eingereiht") in zeilen)
    pruefe("... und danach auf dem Server-Thread geschrieben", any(
        t == "Server thread" and n.startswith(f"{PRAEFIX} Testspieler {A} opencraft:fremd ") for t, _, n in eigene))
    konfig = ("Server thread", "INFO", "OpenCraft-Test konfig: gesendet") in zeilen
    pruefe("Konfigurationsphase: Paket verarbeitet, keine Zeile", konfig and "opencraft:konfig" not in alles,
           "" if konfig else "Test nicht machbar, siehe Log")
    pruefe("Beispiel-Dialog vom 26.3-Codec geladen (Datapack, keine Fehler)",
           "Found new data pack file/opencraft-eingabe-beispiel" in text
           and ("Server thread", "INFO", "OpenCraft-Test beispiel: gesendet") in zeilen)
    try:
        bsp = lies_snbt(nr[8][3])
        pruefe("Beispiel-Dialog: „Senden“ liefert {text: <Eingabe>} unter opencraft:problem",
               bsp == {"text": BEISPIEL_TEXT}, nr[8][3])
    except (SnbtFehler, KeyError, IndexError) as e:
        pruefe("Beispiel-Dialog: „Senden“ liefert {text: <Eingabe>} unter opencraft:problem", False, repr(e))
    pruefe("Beispiel-Dialog: „Zurück“ ist show_dialog melder:menue", any(
        n.startswith("OpenCraft-Test beispiel zurück: ShowDialog") and "melder:menue" in n for _, _, n in zeilen),
        next((n for _, _, n in zeilen if n.startswith("OpenCraft-Test beispiel zurück")), "")[:160])
    hand = next((n for _, _, n in zeilen if n.startswith("OpenCraft-Test handtest: ")), "")
    m = re.match(r"OpenCraft-Test handtest: gelesen, (\d+) Zeichen, MultiActionDialog$", hand)
    pruefe("Handtest-Befehl: Dialog gültig (26.3-Codec), höchstens 256 Zeichen (Chat)", m and int(m.group(1)) <= 256, hand)
    pruefe("Testtreiber fertig", ("Server thread", "INFO", "OpenCraft-Test fertig") in zeilen)

    gut = sum(1 for _, ok in ergebnisse if ok)
    print(f"\n{gut} von {len(ergebnisse)} Prüfungen OK")
    sys.exit(0 if gut == len(ergebnisse) else 1)


if __name__ == "__main__":
    main()
