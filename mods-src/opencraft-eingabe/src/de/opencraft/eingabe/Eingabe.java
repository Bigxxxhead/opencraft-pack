package de.opencraft.eingabe;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Schreibt Dialog-Eingaben im Namensraum {@code opencraft} als je eine Zeile ins Server-Log. Der Melder liest sie.
 * Führt nichts aus und antwortet dem Spieler nicht. Läuft nur auf dem Server-Thread (siehe CustomClickActionMixin).
 *
 * <pre>
 * OpenCraft-Eingabe &lt;name&gt; &lt;uuid&gt; &lt;id&gt; &lt;snbt&gt;
 * OpenCraft-Eingabe-Drossel &lt;name&gt; &lt;uuid&gt; &lt;id&gt;
 * </pre>
 *
 * {@code <snbt>} ist der Rest der Zeile: die Nutzdaten als SNBT, {@code -} ohne Nutzdaten. Steuerzeichen,
 * Zeilen- und Absatztrenner und Bidi-Steuerzeichen stehen als SNBT-Escape (Backslash, u, vier Hex-Ziffern) da.
 * Länger als {@link #MAX_SNBT} Zeichen: gekürzt, letztes Zeichen ist dann {@code …} (vollständiges SNBT endet nie so).
 */
public final class Eingabe {
	public static final String NAMENSRAUM = "opencraft";
	public static final String PRAEFIX = "OpenCraft-Eingabe";
	public static final String PRAEFIX_DROSSEL = "OpenCraft-Eingabe-Drossel";
	public static final int MAX_SNBT = 2000;
	public static final int MAX_ID = 100;
	public static final long ABSTAND_NS = 1_000_000_000L;
	private static final int AUFRAEUMEN_AB = 64;
	private static final long VERGESSEN_NS = 60 * ABSTAND_NS;

	private static final Logger LOG = LoggerFactory.getLogger(PRAEFIX);
	private static final Eingabe INSTANZ = new Eingabe(System::nanoTime);

	private final LongSupplier uhr;
	private final Map<UUID, Stand> stand = new HashMap<>();

	private static final class Stand {
		long zuletzt;
		boolean gemeldet;

		Stand(long zuletzt) {
			this.zuletzt = zuletzt;
		}
	}

	Eingabe(LongSupplier uhr) {
		this.uhr = uhr;
	}

	/** Einstieg aus dem Mixin. Nutzdaten kommen schon als SNBT ({@code Tag.toString()}) oder null. */
	public static void empfangen(String name, UUID uuid, String namensraum, String id, String snbt) {
		if (!NAMENSRAUM.equals(namensraum)) {
			return;
		}
		try {
			String zeile = INSTANZ.verarbeiten(name, uuid, id, snbt);
			if (zeile != null) {
				LOG.info("{}", zeile);   // als Parameter: Spielertext ist nie Format-String
			}
		} catch (RuntimeException e) {
			LOG.warn("{}-Fehler bei {}", PRAEFIX, maskieren(id), e);
		}
	}

	/** Liefert die Logzeile, oder null, wenn die Eingabe still verworfen wird. */
	String verarbeiten(String name, UUID uuid, String id, String snbt) {
		long jetzt = uhr.getAsLong();
		aufraeumen(jetzt);
		Stand s = stand.computeIfAbsent(uuid, k -> new Stand(jetzt - ABSTAND_NS));
		String kopf = spielername(name) + " " + uuid + " " + kuerzen(maskieren(id), MAX_ID);
		if (jetzt - s.zuletzt < ABSTAND_NS) {
			if (s.gemeldet) {
				return null;
			}
			s.gemeldet = true;
			return PRAEFIX_DROSSEL + " " + kopf;
		}
		s.zuletzt = jetzt;
		s.gemeldet = false;
		String daten = snbt == null ? "-" : kuerzen(maskieren(snbt), MAX_SNBT);
		return PRAEFIX + " " + kopf + " " + daten;
	}

	private void aufraeumen(long jetzt) {
		if (stand.size() < AUFRAEUMEN_AB) {
			return;
		}
		for (Iterator<Stand> it = stand.values().iterator(); it.hasNext(); ) {
			if (jetzt - it.next().zuletzt > VERGESSEN_NS) {
				it.remove();
			}
		}
	}

	/** Spielernamen sind [A-Za-z0-9_]; alles andere wird zu '?', damit die Felder vor dem SNBT keine Leerzeichen haben. */
	static String spielername(String name) {
		if (name == null || name.isEmpty()) {
			return "?";
		}
		StringBuilder b = new StringBuilder(Math.min(name.length(), 16));
		for (int i = 0; i < name.length() && i < 16; i++) {
			char c = name.charAt(i);
			boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
			b.append(ok ? c : '?');
		}
		return b.toString();
	}

	static boolean maskieren(char c) {
		return Character.isISOControl(c)
			|| c == ' ' || c == ' '
			|| (c >= '‪' && c <= '‮')
			|| (c >= '⁦' && c <= '⁩');
	}

	static String maskieren(String s) {
		StringBuilder b = null;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (maskieren(c)) {
				if (b == null) {
					b = new StringBuilder(s.length() + 16).append(s, 0, i);
				}
				b.append(String.format("\\u%04x", (int) c));
			} else if (b != null) {
				b.append(c);
			}
		}
		return b == null ? s : b.toString();
	}

	/** Kürzt auf höchstens max Zeichen; gekürzt endet der Text mit '…'. Trennt kein Surrogat-Paar. */
	static String kuerzen(String s, int max) {
		if (s.length() <= max) {
			return s;
		}
		int ende = max - 1;
		if (Character.isHighSurrogate(s.charAt(ende - 1))) {
			ende--;
		}
		return s.substring(0, ende) + "…";
	}
}
