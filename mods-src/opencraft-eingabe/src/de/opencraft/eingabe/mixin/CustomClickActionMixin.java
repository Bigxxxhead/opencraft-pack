package de.opencraft.eingabe.mixin;

import de.opencraft.eingabe.Eingabe;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dialog-Aktion {@code dynamic/custom} kommt als ServerboundCustomClickActionPacket. Vanilla 26.3:
 *
 * <pre>
 * ServerCommonPacketListenerImpl.handleCustomClickAction(packet):
 *   PacketUtils.ensureRunningOnSameThread(packet, this, server.packetProcessor())  // Netty-Thread: einreihen, werfen
 *   server.handleCustomClickAction(packet.id(), packet.payload())                  // nur LOGGER.debug, ohne Spieler
 * </pre>
 *
 * Der Einstieg sitzt direkt vor dem zweiten Aufruf, also hinter der Thread-Prüfung: Er läuft nur auf dem
 * Server-Thread. Nur die Spielphase (ServerGamePacketListenerImpl) kennt den Spieler; die Konfigurationsphase bleibt
 * unberührt. Der Vanilla-Aufruf läuft danach unverändert weiter.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
abstract class CustomClickActionMixin {
	@Inject(
		method = "handleCustomClickAction(Lnet/minecraft/network/protocol/common/ServerboundCustomClickActionPacket;)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/MinecraftServer;handleCustomClickAction(Lnet/minecraft/resources/Identifier;Ljava/util/Optional;)V"
		),
		require = 1,
		allow = 1
	)
	private void opencraft$eingabe(ServerboundCustomClickActionPacket packet, CallbackInfo ci) {
		if (!((Object) this instanceof ServerGamePacketListenerImpl spiel)) {
			return;
		}
		ServerPlayer spieler = spiel.player;
		Eingabe.empfangen(
			spieler.getGameProfile().name(),
			spieler.getUUID(),
			packet.id().getNamespace(),
			packet.id().toString(),
			packet.payload().map(Object::toString).orElse(null)
		);
	}
}
