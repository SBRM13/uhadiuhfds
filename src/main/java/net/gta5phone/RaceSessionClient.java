package net.gta5phone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.UUID;

/**
 * Active race client logic:
 * - Disables F (swapHands / Panto exit) during race
 * - Hold R for 3s to respawn (with progress bar), or auto-respawn on car destruction
 * - Strictly single-shot respawn: discards old car immediately, full opaque black screen,
 *   completely freezes player movement for 3 seconds, then spawns one fresh car at last checkpoint
 * - Minimap in bottom-right corner with track loop, yellow current CP dot, blue arrows for other cars,
 *   and green/white arrow for local player
 * - Personal 3D checkpoint (yellow ring + floating cyan arrow pointing to next CP)
 */
public final class RaceSessionClient {
    public enum Phase {
        INACTIVE,
        COUNTDOWN,
        RACING,
        RESPAWN_BLACK,
        FINISHED
    }

    private static Phase phase = Phase.INACTIVE;
    private static float countdownTimer = 3.0f;
    private static float zeroWindowTimer = 0.0f;
    private static boolean boostUsed = false;
    private static float boostBannerTimer = 0.0f;
    private static int lastCountdownShown = -1;

    private static float holdRTimer = 0.0f;
    private static float respawnTimer = 0.0f;
    private static boolean respawning = false;
    private static int mountGraceTicks = 0;
    private static int respawnCooldownTicks = 0;

    private static boolean raceTestMode = false;
    private static int finishPlace = 1;
    private static float finishTimer = 0.0f;

    private static int currentCheckpoint = 0;
    private static int lastPassedCheckpoint = 0;
    private static boolean wasRidingCar = false;
    private static long lastNanos = System.nanoTime();
    private static float animTime = 0.0f;

    private RaceSessionClient() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(RaceSessionClient::onTick);
        HudRenderCallback.EVENT.register(RaceSessionClient::onHudRender);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(RaceSessionClient::onWorldRender);
    }

    public static void beginRaceFromBetting(MinecraftClient client, int lobbyCount) {
        beginRaceFromBetting(client, lobbyCount, false);
    }

    public static void beginRaceFromBetting(MinecraftClient client, int lobbyCount, boolean testMode) {
        if (client == null) {
            return;
        }
        raceTestMode = testMode;
        finishPlace = 1;
        finishTimer = 0.0f;
        MinecraftServer server = client.getServer();
        if (server != null && client.player != null) {
            UUID uuid = client.player.getUuid();
            server.execute(() -> {
                ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uuid);
                if (sp != null) {
                    RaceTrackManager.ensureTrackAndStart(server, sp, lobbyCount);
                }
            });
        }

        phase = Phase.COUNTDOWN;
        countdownTimer = 3.6f;
        zeroWindowTimer = 0.0f;
        boostUsed = false;
        boostBannerTimer = 0.0f;
        lastCountdownShown = 4;
        currentCheckpoint = 0;
        lastPassedCheckpoint = 0;
        holdRTimer = 0.0f;
        respawnTimer = 0.0f;
        respawning = false;
        wasRidingCar = false;
        mountGraceTicks = 80;
        respawnCooldownTicks = 40;
        lastNanos = System.nanoTime();
    }

    public static void stopRace() {
        phase = Phase.INACTIVE;
        wasRidingCar = false;
        respawning = false;
        holdRTimer = 0.0f;
        finishTimer = 0.0f;
    }

    public static void beginSyncedRaceFromServer(BlockPos origin, int gridSlot, int totalCars) {
        // Guaranteed deterministic client-side initialization of all 10 checkpoints + 11th FINISH + arenaOrigin
        RaceTrackManager.ensureClientTrackReady(origin);
        raceTestMode = false;
        finishPlace = 1;
        finishTimer = 0.0f;
        phase = Phase.COUNTDOWN;
        countdownTimer = 3.6f;
        zeroWindowTimer = 0.0f;
        boostUsed = false;
        boostBannerTimer = 0.0f;
        lastCountdownShown = 4;
        currentCheckpoint = 0;
        lastPassedCheckpoint = 0;
        holdRTimer = 0.0f;
        respawnTimer = 0.0f;
        respawning = false;
        wasRidingCar = false; // Only becomes true once client actually observes player riding
        mountGraceTicks = 80;
        respawnCooldownTicks = 40;
        lastNanos = System.nanoTime();
    }

    public static void onServerFinishResult(int place) {
        finishPlace = Math.max(1, place);
        if (phase != Phase.FINISHED) {
            phase = Phase.FINISHED;
            finishTimer = 3.5f;
            PhoneSounds.play(PhoneSounds.PHONE_OPEN, 1.35f, 0.95f);
        }
    }

    public static void exitRace(MinecraftClient client) {
        if (!raceTestMode) {
            try {
                ClientPlayNetworking.send(RaceNetwork.LeaveRacePayload.INSTANCE);
            } catch (Throwable ignored) {
            }
        } else if (client != null) {
            MinecraftServer server = client.getServer();
            if (server != null && client.player != null) {
                UUID uuid = client.player.getUuid();
                server.execute(() -> {
                    ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uuid);
                    if (sp != null) {
                        RaceTrackManager.finishAndExitRace(sp);
                    }
                });
            }
        }
        stopRace();
    }

    public static boolean isRaceActive() {
        return phase != Phase.INACTIVE;
    }

    public static boolean isInputLocked() {
        return phase == Phase.RESPAWN_BLACK || phase == Phase.FINISHED;
    }

    private static void onTick(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) {
            if (phase != Phase.INACTIVE) {
                phase = Phase.INACTIVE;
                respawning = false;
            }
            return;
        }

        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1_000_000_000.0f;
        lastNanos = now;
        if (dt < 0.0f) dt = 0.0f;
        if (dt > 0.1f) dt = 0.1f;
        animTime += dt;

        if (phase == Phase.INACTIVE) {
            return;
        }

        // Completely disable F (swapHands), LMB (attack), and RMB (use) during active race
        while (client.options.swapHandsKey.wasPressed()) {
            // consume silently
        }
        client.options.swapHandsKey.setPressed(false);
        while (client.options.attackKey.wasPressed()) {
            // prevent punching/breaking own race car with LMB
        }
        client.options.attackKey.setPressed(false);
        while (client.options.useKey.wasPressed()) {
            // prevent accidental interact/dismount with RMB
        }
        client.options.useKey.setPressed(false);

        if (mountGraceTicks > 0) {
            mountGraceTicks--;
        }
        if (respawnCooldownTicks > 0) {
            respawnCooldownTicks--;
        }

        // Prevent shift-dismount while riding during race
        if (client.player.hasVehicle()) {
            wasRidingCar = true;
            client.options.sneakKey.setPressed(false);
        }

        if (phase == Phase.COUNTDOWN) {
            freezeAllNonUiKeys(client);
            countdownTimer -= dt;
            int shown = Math.max(0, (int) Math.ceil(countdownTimer));
            if (shown != lastCountdownShown && shown <= 3 && shown >= 0) {
                lastCountdownShown = shown;
                PhoneSounds.play(shown == 0 ? PhoneSounds.PHONE_SELECT : PhoneSounds.PHONE_NAV,
                        shown == 0 ? 1.25f : 0.9f, 0.8f);
            }
            if (countdownTimer <= 0.0f) {
                phase = Phase.RACING;
                zeroWindowTimer = 0.55f;
            }
            return;
        }

        if (phase == Phase.RESPAWN_BLACK) {
            // Completely freeze player movement during black respawn screen
            freezePlayerInput(client);
            client.player.setVelocity(Vec3d.ZERO);

            respawnTimer -= dt;
            if (respawnTimer <= 0.0f) {
                int cpIdx = lastPassedCheckpoint;
                if (!raceTestMode) {
                    try {
                        ClientPlayNetworking.send(new RaceNetwork.RespawnRaceCarPayload(cpIdx, false));
                    } catch (Throwable ignored) {
                    }
                } else {
                    MinecraftServer server = client.getServer();
                    if (server != null) {
                        UUID uuid = client.player.getUuid();
                        server.execute(() -> {
                            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uuid);
                            if (sp != null) {
                                RaceTrackManager.respawnPlayerAtCheckpoint(sp.getServerWorld(), sp, cpIdx);
                            }
                        });
                    }
                }
                phase = Phase.RACING;
                respawning = false;
                holdRTimer = 0.0f;
                wasRidingCar = false; // wait until mount packet arrives!
                mountGraceTicks = 60;
                respawnCooldownTicks = 40;
            }
            return;
        }

        if (phase == Phase.FINISHED) {
            freezePlayerInput(client);
            finishTimer -= dt;
            if (finishTimer <= 0.0f) {
                exitRace(client);
            }
            return;
        }

        // Phase.RACING: Hold R for 3 seconds to trigger manual respawn
        boolean holdingR = client.currentScreen == null
                && InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_R);
        if (holdingR) {
            holdRTimer += dt;
            if (holdRTimer >= 3.0f) {
                triggerRespawn(client);
                return;
            }
        } else {
            holdRTimer = 0.0f;
        }

        if (zeroWindowTimer > 0.0f) {
            zeroWindowTimer = Math.max(0.0f, zeroWindowTimer - dt);
            if (!boostUsed && client.options.forwardKey.isPressed()) {
                boostUsed = true;
                boostBannerTimer = 1.4f;
                applyTurboBoost(client);
                PhoneSounds.play(PhoneSounds.PHONE_OPEN, 1.35f, 0.9f);
            }
        }
        if (boostBannerTimer > 0.0f) {
            boostBannerTimer = Math.max(0.0f, boostBannerTimer - dt);
        }

        // Auto-respawn if the vehicle was destroyed/exploded OR marked wrecked
        // Guarded by mountGraceTicks and respawnCooldownTicks so an infinite loop can NEVER occur
        boolean currentCarWrecked = client.player.hasVehicle()
                && RaceTrackManager.isCarWrecked(client.player.getVehicle());
        boolean dismountedAfterMount = wasRidingCar && !client.player.hasVehicle() && mountGraceTicks <= 0;
        if ((dismountedAfterMount || currentCarWrecked) && !respawning && respawnCooldownTicks <= 0) {
            triggerRespawn(client);
            return;
        }

        // Advance personal checkpoint (10 regular + 11th = FINISH)
        List<RaceTrackManager.Checkpoint> cps = RaceTrackManager.getCheckpoints();
        if (!cps.isEmpty()) {
            RaceTrackManager.Checkpoint cp = cps.get(currentCheckpoint % cps.size());
            double dist = client.player.getPos().distanceTo(cp.pos());
            if (dist <= 11.5) {
                if (currentCheckpoint == cps.size() - 1) {
                    // Crossed FINISH checkpoint!
                    phase = Phase.FINISHED;
                    finishTimer = 3.5f;
                    if (raceTestMode) {
                        finishPlace = 1;
                    } else {
                        try {
                            ClientPlayNetworking.send(RaceNetwork.FinishRacePayload.INSTANCE);
                        } catch (Throwable ignored) {
                        }
                    }
                    PhoneSounds.play(PhoneSounds.PHONE_OPEN, 1.35f, 0.95f);
                } else {
                    lastPassedCheckpoint = currentCheckpoint;
                    currentCheckpoint++;
                    if (!raceTestMode) {
                        try {
                            ClientPlayNetworking.send(new RaceNetwork.CheckpointReachedPayload(lastPassedCheckpoint));
                        } catch (Throwable ignored) {
                        }
                    }
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.15f, 0.7f);
                }
            }
        }
    }

    private static void triggerRespawn(MinecraftClient client) {
        if (respawning) {
            return; // Strictly prevent double respawn
        }
        respawning = true;
        holdRTimer = 0.0f;
        respawnTimer = 3.0f;
        phase = Phase.RESPAWN_BLACK;
        wasRidingCar = false;
        freezePlayerInput(client);

        if (!raceTestMode) {
            try {
                ClientPlayNetworking.send(new RaceNetwork.RespawnRaceCarPayload(lastPassedCheckpoint, true));
            } catch (Throwable ignored) {
            }
        } else {
            MinecraftServer server = client.getServer();
            if (server != null && client.player != null) {
                UUID uuid = client.player.getUuid();
                server.execute(() -> {
                    ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uuid);
                    if (sp != null) {
                        RaceTrackManager.beginRespawnOnServer(sp);
                    }
                });
            }
        }
    }

    private static void freezePlayerInput(MinecraftClient client) {
        freezeAllNonUiKeys(client);
    }

    private static void freezeAllNonUiKeys(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
        client.options.backKey.setPressed(false);
        client.options.leftKey.setPressed(false);
        client.options.rightKey.setPressed(false);
        client.options.jumpKey.setPressed(false);
        client.options.sneakKey.setPressed(false);
        client.options.sprintKey.setPressed(false);
        client.options.inventoryKey.setPressed(false);
        client.options.dropKey.setPressed(false);
        client.options.attackKey.setPressed(false);
        client.options.useKey.setPressed(false);
        client.options.swapHandsKey.setPressed(false);
        while (client.options.inventoryKey.wasPressed()) {}
        while (client.options.dropKey.wasPressed()) {}
        while (client.options.attackKey.wasPressed()) {}
        while (client.options.useKey.wasPressed()) {}
        while (client.options.swapHandsKey.wasPressed()) {}
        if (client.player != null && client.player.input != null) {
            client.player.input.movementForward = 0.0f;
            client.player.input.movementSideways = 0.0f;
        }
    }

    private static void applyTurboBoost(MinecraftClient client) {
        Entity target = client.player.hasVehicle() ? client.player.getVehicle() : client.player;
        if (target == null) {
            return;
        }
        Vec3d look = client.player.getRotationVec(1.0f);
        Vec3d flat = new Vec3d(look.x, 0.0, look.z);
        if (flat.lengthSquared() > 1e-4) {
            flat = flat.normalize().multiply(1.35);
            target.addVelocity(flat.x, 0.05, flat.z);
            target.velocityModified = true;
        }
    }

    private static void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
        if (phase == Phase.INACTIVE) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.textRenderer == null) {
            return;
        }
        int w = context.getScaledWindowWidth();
        int h = context.getScaledWindowHeight();

        // 100% opaque pure black screen during 3-second respawn
        if (phase == Phase.RESPAWN_BLACK) {
            context.fill(0, 0, w, h, 0xFF000000);
            drawCenteredBig(context, client, "ВОЗРОЖДЕНИЕ...", w / 2.0f, h / 2.0f - 10, 1.5f, 0xFFFF4BA3);
            String sec = String.format("%.1f с", Math.max(0.0f, respawnTimer));
            drawCenteredBig(context, client, sec, w / 2.0f, h / 2.0f + 12, 1.0f, 0xFFE2E8F0);
            return;
        }

        if (phase == Phase.FINISHED) {
            context.fill(0, 0, w, h, 0x88080A12);
            drawCenteredBig(context, client, finishPlace + " МЕСТО", w / 2.0f, h / 2.0f - 28, 3.0f, 0xFFFACC15);
            String sub = String.format("ФИНИШ! Возврат через %.1f с", Math.max(0.0f, finishTimer));
            drawCenteredBig(context, client, sub, w / 2.0f, h / 2.0f + 16, 1.0f, 0xFFF8FAFC);
            return;
        }

        // Minimap in bottom-LEFT corner during countdown & racing
        renderMinimap(context, client, w, h);

        // Checkpoint counter in top-left corner
        List<RaceTrackManager.Checkpoint> cps = RaceTrackManager.getCheckpoints();
        if (!cps.isEmpty()) {
            boolean isFinishNext = (currentCheckpoint == cps.size() - 1);
            String cpLabel = isFinishNext ? "ФИНИШ" : ("Чекпоинт " + (currentCheckpoint + 1) + " / " + (cps.size() - 1));
            context.fill(10, 10, 108, 26, 0xCC0D1018);
            context.fill(10, 10, 108, 12, isFinishNext ? 0xFFFACC15 : 0xFFFF4BA3);
            drawCenteredBig(context, client, cpLabel, 59.0f, 15.0f, 0.78f, isFinishNext ? 0xFFFDE047 : 0xFFF8FAFC);
        }

        // Hold R progress indicator
        if (holdRTimer > 0.02f) {
            float prog = Math.min(1.0f, holdRTimer / 3.0f);
            int barW = 120;
            int barH = 8;
            int bx = (w - barW) / 2;
            int by = h - 54;
            context.fill(bx - 2, by - 14, bx + barW + 2, by + barH + 2, 0xCC0A0C12);
            context.fill(bx, by, bx + barW, by + barH, 0xFF1F2937);
            context.fill(bx, by, bx + Math.round(barW * prog), by + barH, 0xFFFF4BA3);
            String lbl = String.format("Возрождение... %.1f с", holdRTimer);
            drawCenteredBig(context, client, lbl, w / 2.0f, by - 11, 0.78f, 0xFFF8FAFC);
        }

        if (phase == Phase.COUNTDOWN) {
            int val = Math.max(0, (int) Math.ceil(countdownTimer));
            String text = (val > 0) ? String.valueOf(val) : "0";
            int color = (val == 0) ? 0xFF22C55E : (val == 1 ? 0xFFFACC15 : 0xFFFFFFFF);
            drawCenteredBig(context, client, text, w / 2.0f, h / 2.0f - 28, 4.2f, color);
            if (val == 0) {
                drawCenteredBig(context, client, "ЖМИ W!", w / 2.0f, h / 2.0f + 16, 1.2f, 0xFF86EFAC);
            }
            return;
        }

        if (boostBannerTimer > 0.0f) {
            drawCenteredBig(context, client, "СТАРТ!", w / 2.0f, h / 2.0f - 32, 2.4f, 0xFF38BDF8);
        }
    }

    private static void renderMinimap(DrawContext context, MinecraftClient client, int winW, int winH) {
        BlockPos origin = RaceTrackManager.getArenaOrigin();
        if (origin == null) {
            return;
        }
        int mapW = 94;
        int mapH = 82;
        int mx = 10;
        int my = winH - mapH - 10;

        // Background & border
        context.fill(mx - 1, my - 1, mx + mapW + 1, my + mapH + 1, 0x99FFFFFF);
        context.fill(mx, my, mx + mapW, my + mapH, 0xCC0D1018);

        float spanX = RaceTrackManager.MAX_X - RaceTrackManager.MIN_X;
        float spanZ = RaceTrackManager.MAX_Z - RaceTrackManager.MIN_Z;
        float scale = Math.min((mapW - 10) / spanX, (mapH - 10) / spanZ);
        float centerX = mx + mapW / 2.0f;
        float centerY = my + mapH / 2.0f;

        // Draw track loop centerline segments in crisp gray
        double[][] pts = RaceTrackManager.CENTERLINE;
        for (int i = 0; i < pts.length; i++) {
            double[] a = pts[i];
            double[] b = pts[(i + 1) % pts.length];
            drawLine(context,
                    centerX + (float) a[0] * scale, centerY + (float) a[1] * scale,
                    centerX + (float) b[0] * scale, centerY + (float) b[1] * scale,
                    3, 0xFF6B7280);
        }

        // Yellow dot for current checkpoint
        List<RaceTrackManager.Checkpoint> cps = RaceTrackManager.getCheckpoints();
        if (!cps.isEmpty()) {
            RaceTrackManager.Checkpoint cp = cps.get(currentCheckpoint % cps.size());
            int cx = Math.round(centerX + (float) (cp.x() - origin.getX()) * scale);
            int cy = Math.round(centerY + (float) (cp.z() - origin.getZ()) * scale);
            context.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFFFACC15);
            context.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFFFFF08A);
        }

        // Small blue rotated arrows for all other race cars on the track
        Entity selfVehicle = (client.player != null && client.player.hasVehicle()) ? client.player.getVehicle() : client.player;
        if (client.world != null) {
            for (Entity e : client.world.getEntities()) {
                if (e == null || e == selfVehicle || e == client.player) {
                    continue;
                }
                Identifier id = Registries.ENTITY_TYPE.getId(e.getType());
                boolean isCar = id.toString().equals("benefactor:panto") || id.toString().equals("pico:duo");
                if (!isCar) {
                    continue;
                }
                float px = centerX + (float) (e.getX() - origin.getX()) * scale;
                float py = centerY + (float) (e.getZ() - origin.getZ()) * scale;
                if (px >= mx + 2 && px <= mx + mapW - 2 && py >= my + 2 && py <= my + mapH - 2) {
                    drawArrowMarker(context, px, py, e.getYaw(), 2.6f, 0xFF3B82F6);
                }
            }
        }

        // Contrasting green/white arrow for local player / car
        if (selfVehicle != null) {
            float sx = centerX + (float) (selfVehicle.getX() - origin.getX()) * scale;
            float sy = centerY + (float) (selfVehicle.getZ() - origin.getZ()) * scale;
            sx = Math.max(mx + 3, Math.min(mx + mapW - 3, sx));
            sy = Math.max(my + 3, Math.min(my + mapH - 3, sy));
            drawArrowMarker(context, sx, sy, selfVehicle.getYaw(), 3.8f, 0xFF22C55E);
        }

        // Small hint label on top of minimap
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(mx + 3, my + 2, 0.0f);
        m.scale(0.50f, 0.50f, 1.0f);
        context.drawText(client.textRenderer, "R (3с) — респавн", 0, 0, 0xCCCBD5E1, false);
        m.pop();
    }

    private static void drawLine(DrawContext context, float x1, float y1, float x2, float y2, int halfThick, int color) {
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(x2 - x1, y2 - y1) / 1.5f));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            int px = Math.round(x1 + (x2 - x1) * t);
            int py = Math.round(y1 + (y2 - y1) * t);
            context.fill(px - halfThick, py - halfThick, px + halfThick, py + halfThick, color);
        }
    }

    private static void drawArrowMarker(DrawContext context, float x, float y, float mcYawDeg, float size, int color) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(x, y, 0.0f);
        // Convert MC yaw (0=+Z down, 90=-X left, 180=-Z up, -90=+X right) to screen angle
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(mcYawDeg));
        int s = Math.round(size);
        context.fill(-1, -s, 1, s, color);
        context.fill(-s, 0, s, 2, color);
        context.fill(-1, s - 1, 1, s + 2, 0xFFFFFFFF);
        m.pop();
    }

    private static void drawCenteredBig(DrawContext context, MinecraftClient client, String text,
                                        float cx, float y, float scale, int color) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(cx, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        int tw = client.textRenderer.getWidth(text);
        context.drawText(client.textRenderer, text, -tw / 2, 0, color, true);
        m.pop();
    }

    private static void onWorldRender(WorldRenderContext ctx) {
        if (phase != Phase.RACING && phase != Phase.COUNTDOWN) {
            return;
        }
        List<RaceTrackManager.Checkpoint> cps = RaceTrackManager.getCheckpoints();
        if (cps.isEmpty()) {
            return;
        }

        RaceTrackManager.Checkpoint cp = cps.get(currentCheckpoint % cps.size());
        RaceTrackManager.Checkpoint nextCp = cps.get((currentCheckpoint + 1) % cps.size());

        Vec3d cam = ctx.camera().getPos();
        MatrixStack matrices = ctx.matrixStack();
        if (matrices == null) {
            return;
        }

        matrices.push();
        matrices.translate(cp.x() - cam.x, cp.y() - cam.y, cp.z() - cam.z);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        Matrix4f mat = matrices.peek().getPositionMatrix();
        Tessellator tess = Tessellator.getInstance();

        float radius = 6.2f;
        int segments = 24;
        float pulse = 0.50f + 0.16f * (float) Math.sin(animTime * 4.0f);
        BufferBuilder buf = tess.begin(VertexFormat.DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            double ang = (i / (double) segments) * Math.PI * 2.0;
            float cx = (float) Math.cos(ang) * radius;
            float cz = (float) Math.sin(ang) * radius;
            buf.vertex(mat, cx, 0.08f, cz).color(1.0f, 0.88f, 0.18f, pulse);
            buf.vertex(mat, cx, 2.2f, cz).color(1.0f, 0.88f, 0.18f, 0.02f);
        }
        BufferRenderer.drawWithGlobalProgram(buf.end());

        float bob = 0.35f * (float) Math.sin(animTime * 3.2f);
        boolean isFinish = (currentCheckpoint == cps.size() - 1);

        if (isFinish) {
            // Floating checkered black-and-white finish flag (image_2c50db.png style)
            matrices.push();
            matrices.translate(0.0f, 6.0f + bob, 0.0f);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(animTime * 38.0f));
            Matrix4f flagMat = matrices.peek().getPositionMatrix();

            int cols = 6;
            int rows = 4;
            float cell = 1.15f;
            float halfW = (cols * cell) / 2.0f;
            float halfH = (rows * cell) / 2.0f;
            BufferBuilder fb = tess.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    boolean white = ((r + c) & 1) == 0;
                    float cr = white ? 0.98f : 0.08f;
                    float cg = white ? 0.98f : 0.10f;
                    float cb = white ? 0.98f : 0.14f;
                    float x0 = -halfW + c * cell;
                    float x1 = x0 + cell;
                    float y0 = -halfH + r * cell;
                    float y1 = y0 + cell;
                    fb.vertex(flagMat, x0, y0, 0.0f).color(cr, cg, cb, 0.96f);
                    fb.vertex(flagMat, x1, y0, 0.0f).color(cr, cg, cb, 0.96f);
                    fb.vertex(flagMat, x1, y1, 0.0f).color(cr, cg, cb, 0.96f);
                    fb.vertex(flagMat, x0, y1, 0.0f).color(cr, cg, cb, 0.96f);
                }
            }
            BufferRenderer.drawWithGlobalProgram(fb.end());
            matrices.pop();
        } else {
            double dx = nextCp.x() - cp.x();
            double dz = nextCp.z() - cp.z();
            float angleRad = (float) Math.atan2(dx, dz);

            matrices.push();
            matrices.translate(0.0f, 5.2f + bob, 0.0f);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation(angleRad));
            Matrix4f arrowMat = matrices.peek().getPositionMatrix();

            BufferBuilder ab = tess.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            addFlatQuad(ab, arrowMat, -0.9f, -0.55f, -2.2f, 0.9f, 0.55f, 0.6f, 0.32f, 0.78f, 0.96f, 0.92f);
            BufferRenderer.drawWithGlobalProgram(ab.end());

            BufferBuilder tip = tess.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
            tip.vertex(arrowMat, -2.1f, 0.0f, 0.5f).color(0.32f, 0.78f, 0.96f, 0.95f);
            tip.vertex(arrowMat,  2.1f, 0.0f, 0.5f).color(0.32f, 0.78f, 0.96f, 0.95f);
            tip.vertex(arrowMat,  0.0f, 0.0f, 3.0f).color(0.55f, 0.90f, 1.0f, 0.98f);
            tip.vertex(arrowMat, -1.8f, 0.75f, 0.5f).color(0.24f, 0.72f, 0.94f, 0.85f);
            tip.vertex(arrowMat, -1.8f, -0.75f, 0.5f).color(0.24f, 0.72f, 0.94f, 0.85f);
            tip.vertex(arrowMat,  0.0f, 0.0f, 3.0f).color(0.55f, 0.90f, 1.0f, 0.95f);
            tip.vertex(arrowMat,  1.8f, 0.75f, 0.5f).color(0.24f, 0.72f, 0.94f, 0.85f);
            tip.vertex(arrowMat,  1.8f, -0.75f, 0.5f).color(0.24f, 0.72f, 0.94f, 0.85f);
            tip.vertex(arrowMat,  0.0f, 0.0f, 3.0f).color(0.55f, 0.90f, 1.0f, 0.95f);
            BufferRenderer.drawWithGlobalProgram(tip.end());

            matrices.pop();
        }
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    private static void addFlatQuad(BufferBuilder b, Matrix4f m,
                                    float x1, float y1, float z1,
                                    float x2, float y2, float z2,
                                    float r, float g, float bl, float a) {
        b.vertex(m, x1, y2, z1).color(r, g, bl, a);
        b.vertex(m, x2, y2, z1).color(r, g, bl, a);
        b.vertex(m, x2, y2, z2).color(r, g, bl, a);
        b.vertex(m, x1, y2, z2).color(r, g, bl, a);
        b.vertex(m, x1, y1, z1).color(r, g, bl, a);
        b.vertex(m, x2, y1, z1).color(r, g, bl, a);
        b.vertex(m, x2, y1, z2).color(r, g, bl, a);
        b.vertex(m, x1, y1, z2).color(r, g, bl, a);
    }
}
