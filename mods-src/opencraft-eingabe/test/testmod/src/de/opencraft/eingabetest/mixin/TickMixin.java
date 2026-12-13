package de.opencraft.eingabetest.mixin;

import de.opencraft.eingabetest.Testlauf;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Treibt den Testlauf je Server-Tick an (Server-Thread). Nur im lokalen Test. */
@Mixin(MinecraftServer.class)
abstract class TickMixin {
	@Inject(method = "tickServer(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"), require = 1)
	private void opencraftTest$tick(BooleanSupplier hatZeit, CallbackInfo ci) {
		Testlauf.tick((MinecraftServer) (Object) this);
	}
}
