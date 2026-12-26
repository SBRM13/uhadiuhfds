package net.gta5phone.mixin;

import net.gta5phone.RaceTrackManager;
import net.gta5phone.ServerRaceManager;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blocks unauthorized dismounting (stopRiding) on the server while a player is in an active race,
 * unless the car is removed/wrecked or the mod explicitly allows dismount (respawn/finish/leave).
 */
@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "stopRiding", at = @At("HEAD"), cancellable = true)
    private void gta5phone$preventRaceDismount(CallbackInfo ci) {
        if (!((Object) this instanceof ServerPlayerEntity sp)) {
            return;
        }
        if (RaceTrackManager.isDismountAllowed(sp.getUuid())) {
            return;
        }
        if (!RaceTrackManager.isRaceActive() && !ServerRaceManager.isInActiveRace(sp.getUuid())) {
            return;
        }
        Entity vehicle = sp.getVehicle();
        if (vehicle != null && !vehicle.isRemoved() && !RaceTrackManager.isCarWrecked(vehicle)) {
            ci.cancel();
        }
    }
}
