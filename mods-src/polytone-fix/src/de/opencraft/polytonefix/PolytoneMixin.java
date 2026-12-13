package de.opencraft.polytonefix;

import com.mojang.blaze3d.systems.RenderSystem;
import net.mehvahdjukaar.polytone.Polytone;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Polytone 6.9.1 hangs onLogOut() on Fabric's DISCONNECT event, which fires on the Netty thread. onLogOut() frees GPU
 * buffers, so it throws "Rendersystem called from wrong thread" and the rest of the cleanup never runs. This moves the
 * call to the render thread; there the original runs unchanged.
 */
@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.Polytone", remap = false)
abstract class PolytoneMixin {
    @Inject(method = "onLogOut()V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void opencraft$onRenderThread(CallbackInfo ci) {
        if (!RenderSystem.isOnRenderThread()) {
            Minecraft.getInstance().execute(Polytone::onLogOut);
            ci.cancel();
        }
    }
}
