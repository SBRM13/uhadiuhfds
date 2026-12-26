package net.gta5phone.mixin;

import net.gta5phone.RaceSessionClient;
import net.minecraft.client.Keyboard;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Completely blocks the F key at the raw GLFW Keyboard.onKey level during an active race
 * so neither Benefactor-Panto nor vanilla Minecraft ever sees F pressed.
 */
@Mixin(Keyboard.class)
public class KeyboardMixin {
    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void gta5phone$blockFDuringRace(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (key == GLFW.GLFW_KEY_F && RaceSessionClient.isRaceActive()) {
            ci.cancel();
        }
    }
}
