package de.opencraft.voxyquiet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps one Voxy error out of the chat. It still goes to latest.log. */
@Mixin(targets = "me.cortex.voxy.common.Logger", remap = false)
abstract class LoggerMixin {
    @Inject(method = "showInHUD(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void opencraft$hideShaderPatchFallback(String message, CallbackInfo ci) {
        if (message.contains("Failed to compile shader patch, using normal pipeline")) {
            ci.cancel();
        }
    }
}
