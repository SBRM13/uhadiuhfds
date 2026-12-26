package net.gta5phone;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.util.ActionResult;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

public class Gta5PhoneMod implements ModInitializer {
    public static final String MOD_ID = "gta5phone";

    @Override
    public void onInitialize() {
        // Register multiplayer race C2S & S2C payloads
        RaceNetwork.registerPayloads();
        ServerRaceManager.registerServerReceivers();

        // Register C2S packet for summoning a car behind the player
        PayloadTypeRegistry.playC2S().register(SpawnCarPayload.ID, SpawnCarPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SpawnCarPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> handleSpawnCar(player));
        });

        // Protect all blocks inside the generated race arena from breaking
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            return !RaceTrackManager.isProtected(pos);
        });

        // Prevent punching/damaging race cars with LMB during races
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (entity != null && RaceTrackManager.isRaceActive()) {
                String id = Registries.ENTITY_TYPE.getId(entity.getType()).toString();
                if (id.equals("benefactor:panto") || id.equals("pico:duo")) {
                    return ActionResult.FAIL;
                }
            }
            return ActionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(ServerRaceManager::tickServer);
    }

    private static void handleSpawnCar(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        ServerWorld world = player.getServerWorld();
        float yaw = player.getYaw();
        double rad = Math.toRadians(yaw);
        // Forward is (-sin(rad), cos(rad)), so ~3.5 blocks behind is (+sin(rad) * 3.5, -cos(rad) * 3.5)
        double dist = 3.5;
        double tx = player.getX() + Math.sin(rad) * dist;
        double tz = player.getZ() - Math.cos(rad) * dist;
        double ty = findSafeSpawnY(world, (int) Math.floor(tx), player.getBlockY(), (int) Math.floor(tz), player.getY());

        String[] candidates = new String[]{"benefactor:panto", "pico:duo"};
        Entity spawned = null;
        for (String idStr : candidates) {
            Optional<EntityType<?>> opt = Registries.ENTITY_TYPE.getOrEmpty(Identifier.of(idStr));
            if (opt.isPresent()) {
                Entity car = opt.get().create(world);
                if (car != null) {
                    car.refreshPositionAndAngles(tx, ty, tz, yaw, 0.0f);
                    world.spawnEntity(car);
                    spawned = car;
                    break;
                }
            }
        }

        if (spawned == null) {
            player.sendMessage(Text.literal("§cМод на машину (Panto / Duo) не установлен"), true);
        } else {
            player.sendMessage(Text.literal("§aМашина доставлена позади вас"), true);
        }
    }

    private static double findSafeSpawnY(ServerWorld world, int bx, int baseY, int bz, double fallbackY) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dy = 2; dy >= -3; dy--) {
            int y = baseY + dy;
            m.set(bx, y - 1, bz);
            boolean hasGround = !world.getBlockState(m).getCollisionShape(world, m).isEmpty();
            m.set(bx, y, bz);
            boolean free0 = world.getBlockState(m).getCollisionShape(world, m).isEmpty();
            m.set(bx, y + 1, bz);
            boolean free1 = world.getBlockState(m).getCollisionShape(world, m).isEmpty();
            if (hasGround && free0 && free1) {
                return y + 0.05;
            }
        }
        return fallbackY + 0.1;
    }
}
