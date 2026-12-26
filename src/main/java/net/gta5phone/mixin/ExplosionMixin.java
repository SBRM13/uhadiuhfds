package net.gta5phone.mixin;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.gta5phone.RaceTrackManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
public class ExplosionMixin {
    @Shadow
    @Final
    private ObjectArrayList<BlockPos> affectedBlocks;

    @Inject(method = "affectWorld(Z)V", at = @At("HEAD"))
    private void gta5phone$protectTrackBlocks(boolean particles, CallbackInfo ci) {
        if (this.affectedBlocks != null && !this.affectedBlocks.isEmpty()) {
            this.affectedBlocks.removeIf(RaceTrackManager::isProtected);
        }
    }
}
