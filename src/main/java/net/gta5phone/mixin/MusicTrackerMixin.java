package net.gta5phone.mixin;

import net.gta5phone.MusicPlayerManager;
import net.minecraft.client.sound.MusicTracker;
import net.minecraft.sound.MusicSound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses vanilla Minecraft background music whenever a custom track is playing in the phone.
 */
@Mixin(MusicTracker.class)
public class MusicTrackerMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void gta5phone$suppressVanillaMusic(MusicSound type, CallbackInfo ci) {
        if (MusicPlayerManager.isActivelyPlaying()) {
            ci.cancel();
        }
    }
}
