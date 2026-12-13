package de.opencraft.eingabetest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Nur für den lokalen Test, nie auf den Server. Schickt ServerboundCustomClickActionPacket durch den echten
 * Vanilla-Handler (packet.handle(listener)), mit Testspielern ohne Client (Connection an einer EmbeddedChannel).
 * Erwartete Logzeilen prüft test/pruefen.py.
 */
public final class Testlauf {
	private static final Logger LOG = LoggerFactory.getLogger("OpenCraft-Test");
	static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
	static final UUID B = UUID.fromString("00000000-0000-4000-8000-00000000000b");
	static final UUID C = UUID.fromString("00000000-0000-4000-8000-00000000000c");
	private static final long PAUSE_NS = 1_300_000_000L;
	static final String TEXT_1 = "Mein Haus brennt\nZeile 2\tTab \u0007 Glocke \u007f DEL \u0085 NEL   LS ‮ Bidi"
		+ " \"Zitat\" 'eins' \\ Backslash ÄÖÜß ✔ {} {0} ${java:version}";
	static final String BEISPIEL_TEXT = "Kiste an der Mobfarm ist leer.\nSeit gestern.";

	private static int schritt;
	private static long naechster;
	private static ServerGamePacketListenerImpl a;
	private static ServerGamePacketListenerImpl b;
	private static ServerGamePacketListenerImpl c;

	private Testlauf() {
	}

	public static void tick(MinecraftServer server) {
		long jetzt = System.nanoTime();
		if (schritt > 0 && jetzt < naechster) {
			return;
		}
		naechster = jetzt + PAUSE_NS;
		switch (schritt++) {
			case 0 -> {
				a = spiel(server, "Testspieler", A);
				b = spiel(server, "Zweiter_1", B);
				c = spiel(server, "Böser Name", C);
				LOG.info("OpenCraft-Test bereit");
			}
			case 1 -> {
				senden(a, "opencraft:problem", text(TEXT_1));
				senden(a, "minecraft:irgendwas", text("fremd 1"));
				senden(a, "andere:problem", text("fremd 2"));
				senden(a, "opencraft:vorschlag", text("zu schnell 1"));
				senden(a, "opencraft:vorschlag", text("zu schnell 2"));
				senden(b, "opencraft:vorschlag", text("anderer Spieler, gleiche Sekunde"));
				senden(c, "opencraft:problem", text("Name mit Leerzeichen"));
				konfigurationsphase(server);
			}
			case 2 -> {
				Thread t = new Thread(() -> {
					try {
						paket("opencraft:fremd", text("vom Netzwerk-Thread")).handle(a);
						LOG.info("OpenCraft-Test fremd: kein Wurf");
					} catch (RunningOnDifferentThreadException e) {
						LOG.info("OpenCraft-Test fremd: eingereiht");
					}
				}, "Testfremd");
				t.start();
				try {
					t.join();
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
			case 3 -> senden(a, "opencraft:lang", text("x".repeat(5000)));
			case 4 -> {
				senden(a, "opencraft:leer", null);
				CompoundTag formular = new CompoundTag();
				formular.put("text", StringTag.valueOf("zwei\nZeilen"));
				formular.put("an", ByteTag.valueOf(true));
				formular.put("zahl", FloatTag.valueOf(3.5f));
				formular.put("wahl", StringTag.valueOf("b"));
				ListTag liste = new ListTag();
				liste.add(StringTag.valueOf("x"));
				formular.put("liste", liste);
				senden(b, "opencraft:formular", formular);
				senden(c, "opencraft:" + "p".repeat(150), text("lange ID"));
			}
			case 5 -> {
				beispielDialog(server);
				handtestBefehl(server);
			}
			default -> {
				LOG.info("OpenCraft-Test fertig");
				server.halt(false);
			}
		}
	}

	/**
	 * Beispiel-Dialog melder:problem aus dem Datapack (beispiel/problem.json, vom 26.3-Codec geladen). Der Knopf
	 * „Senden“ baut seine Nutzdaten wie der Client: DialogControlSet gibt Action.createAction eine Map Input-Key ->
	 * ValueGetter; das Textfeld liefert einen StringTag.
	 */
	private static void beispielDialog(MinecraftServer server) {
		Dialog dialog = server.registryAccess().lookupOrThrow(Registries.DIALOG).getValue(Identifier.parse("melder:problem"));
		if (!(dialog instanceof MultiActionDialog fenster)) {
			LOG.info("OpenCraft-Test beispiel: Dialog fehlt ({})", dialog);
			return;
		}
		LOG.info("OpenCraft-Test beispiel inputs: {}", fenster.common().inputs());
		Map<String, Action.ValueGetter> eingaben = Map.of("text", Action.ValueGetter.of(() -> BEISPIEL_TEXT));
		ClickEvent senden = fenster.actions().get(0).action().orElseThrow().createAction(eingaben).orElseThrow();
		ClickEvent zurueck = fenster.actions().get(1).action().orElseThrow().createAction(Map.of()).orElseThrow();
		LOG.info("OpenCraft-Test beispiel zurück: {}", zurueck);
		if (senden instanceof ClickEvent.Custom eigen) {
			new ServerboundCustomClickActionPacket(eigen.id(), eigen.payload()).handle(a);
			LOG.info("OpenCraft-Test beispiel: gesendet");
		} else {
			LOG.info("OpenCraft-Test beispiel: kein Custom-Ereignis ({})", senden);
		}
	}

	/**
	 * Befehl für den Handtest (beispiel/handtest.txt, im Arbeitsordner): Das Dialog-Argument von /dialog show wird mit
	 * Dialog.CODEC gelesen; hier derselbe Codec mit den Registern des Servers.
	 */
	private static void handtestBefehl(MinecraftServer server) {
		try {
			String befehl = Files.readString(Path.of("handtest.txt"), StandardCharsets.UTF_8).strip();
			String praefix = "/dialog show @s ";
			if (!befehl.startsWith(praefix)) {
				LOG.info("OpenCraft-Test handtest: falscher Anfang");
				return;
			}
			CompoundTag tag = TagParser.parseCompoundFully(befehl.substring(praefix.length()));
			Dialog dialog = Dialog.CODEC.parse(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag)
				.getOrThrow().value();
			LOG.info("OpenCraft-Test handtest: gelesen, {} Zeichen, {}", befehl.length(), dialog.getClass().getSimpleName());
		} catch (IOException | com.mojang.brigadier.exceptions.CommandSyntaxException | IllegalStateException e) {
			LOG.info("OpenCraft-Test handtest: Fehler {}", e.toString());
		}
	}

	private static ServerGamePacketListenerImpl spiel(MinecraftServer server, String name, UUID uuid) {
		GameProfile profil = new GameProfile(uuid, name);
		ServerPlayer spieler = new ServerPlayer(server, server.overworld(), profil, ClientInformation.createDefault());
		return new ServerGamePacketListenerImpl(server, verbindung(), spieler, CommonListenerCookie.createInitial(profil, false));
	}

	/** Connection ohne Client: EmbeddedChannel ruft channelActive auf, danach ist isConnected() wahr. */
	private static Connection verbindung() {
		Connection verbindung = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(verbindung);
		return verbindung;
	}

	/** Gleiche Aktion in der Konfigurationsphase: dort gibt es keinen Spieler, es darf keine Zeile kommen. */
	private static void konfigurationsphase(MinecraftServer server) {
		try {
			GameProfile profil = new GameProfile(UUID.fromString("00000000-0000-4000-8000-00000000000d"), "Konfig");
			ServerCommonPacketListenerImpl konfig = new ServerConfigurationPacketListenerImpl(
				server, verbindung(), CommonListenerCookie.createInitial(profil, false));
			paket("opencraft:konfig", text("in der Konfigurationsphase")).handle(konfig);
			LOG.info("OpenCraft-Test konfig: gesendet");
		} catch (RuntimeException e) {
			LOG.info("OpenCraft-Test konfig: nicht machbar ({})", e.toString());
		}
	}

	private static CompoundTag text(String s) {
		CompoundTag t = new CompoundTag();
		t.put("text", StringTag.valueOf(s));
		return t;
	}

	private static ServerboundCustomClickActionPacket paket(String id, Tag nutzdaten) {
		return new ServerboundCustomClickActionPacket(Identifier.parse(id), Optional.ofNullable(nutzdaten));
	}

	private static void senden(ServerCommonPacketListenerImpl l, String id, Tag nutzdaten) {
		paket(id, nutzdaten).handle(l);
	}
}
