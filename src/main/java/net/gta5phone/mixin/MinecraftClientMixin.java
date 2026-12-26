package net.gta5phone.mixin;

import net.gta5phone.PhoneState;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    /**
     * Intercepts Escape while the phone HUD is open so Esc returns from an app
     * to the home screen, or closes the phone, instead of pausing the game.
     */
    @Inject(method = "openGameMenu(Z)V", at = @At("HEAD"), cancellable = true)
    private void gta5phone$interceptEsc(boolean pauseOnly, CallbackInfo ci) {
        if (PhoneState.isOpen()) {
            PhoneState.back();
            ci.cancel();
        }
    }
}
