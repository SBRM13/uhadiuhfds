package net.gta5phone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.world.World;
import org.joml.Matrix4f;

import java.util.Optional;

/**
 * Renders the car behind the player on RaceBettingScreen at a COMPLETELY STATIC
 * 3/4 top-down isometric angle (zero rotation or sway):
 * - If Benefactor-Panto (benefactor:panto / pico:duo) is installed, renders the
 *   REAL entity model via EntityRenderDispatcher with exact PantoPaint & PantoEmblem.
 * - Otherwise cleanly falls back to a volumetric 3D procedural Panto model.
 */
public final class Car3DPreviewRenderer {
    private static final Identifier WHITE_TEX = Identifier.ofVanilla("textures/misc/white.png");

    // Static 3/4 top-down isometric orientation (never rotates or sways)
    private static final float ISO_YAW_DEG = -38.0f;
    private static final float ISO_PITCH_DEG = 26.0f;

    private static Entity cachedPreviewEntity = null;
    private static World cachedWorld = null;
    private static int cachedPrimary = -1;
    private static int cachedSecondary = -1;
    private static int cachedEmblem = -1;
    private static boolean realRenderFailed = false;

    private Car3DPreviewRenderer() {
    }

    public static void clearCache() {
        cachedPreviewEntity = null;
        cachedWorld = null;
        cachedPrimary = -1;
        cachedSecondary = -1;
        cachedEmblem = -1;
    }

    public static void renderRealOrFallback(DrawContext context, int centerX, int groundY, float scale,
                                            int primaryIdx, int secondaryIdx, int emblemId) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return;
        }
        int pIdx = Math.floorMod(primaryIdx, RaceTrackManager.CAR_COLORS.length);
        int sIdx = Math.floorMod(secondaryIdx, RaceTrackManager.CAR_COLORS.length);
        int eId = Math.max(0, Math.min(15, emblemId));

        if (!realRenderFailed && client.world != null) {
            Entity realCar = getOrCreatePreviewEntity(client.world, pIdx, sIdx, eId);
            if (realCar != null) {
                try {
                    renderRealEntity(client, context, realCar, centerX, groundY, scale);
                    return;
                } catch (Throwable ignored) {
                    realRenderFailed = true;
                }
            }
        }

        int pRgb = RaceTrackManager.CAR_COLORS[pIdx];
        int sRgb = RaceTrackManager.CAR_COLORS[sIdx];
        renderProcedural(context, centerX, groundY, scale, pRgb, sRgb, eId);
    }

    private static Entity getOrCreatePreviewEntity(World world, int pIdx, int sIdx, int eId) {
        if (cachedWorld != world || cachedPreviewEntity == null || cachedPreviewEntity.isRemoved()) {
            cachedPreviewEntity = null;
            cachedWorld = world;
            cachedPrimary = -1;
            cachedSecondary = -1;
            cachedEmblem = -1;
            for (String idStr : new String[]{"benefactor:panto", "pico:duo"}) {
                Optional<EntityType<?>> opt = Registries.ENTITY_TYPE.getOrEmpty(Identifier.of(idStr));
                if (opt.isPresent()) {
                    try {
                        Entity e = opt.get().create(world);
                        if (e != null) {
                            cachedPreviewEntity = e;
                            break;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        if (cachedPreviewEntity != null) {
            if (cachedPrimary != pIdx || cachedSecondary != sIdx || cachedEmblem != eId) {
                RaceTrackManager.applyCarConfigSafely(
                        cachedPreviewEntity,
                        new RaceTrackManager.CarConfig(pIdx, sIdx, eId)
                );
                cachedPrimary = pIdx;
                cachedSecondary = sIdx;
                cachedEmblem = eId;
            }
        }
        return cachedPreviewEntity;
    }

    private static void renderRealEntity(MinecraftClient client, DrawContext context, Entity entity,
                                         int centerX, int groundY, float scale) {
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        // Behind player model (player is at z=150)
        matrices.translate(centerX, groundY, 75.0f);
        // Flip Y for GUI coordinate system so entity sits upright
        matrices.scale(scale, -scale, scale);
        // Static 3/4 top-down isometric view (NO rotation/sway)
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(ISO_PITCH_DEG));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(ISO_YAW_DEG));

        entity.setYaw(0.0f);
        entity.prevYaw = 0.0f;
        entity.setPitch(0.0f);
        entity.prevPitch = 0.0f;

        DiffuseLighting.disableGuiDepthLighting();
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
        dispatcher.setRenderShadows(false);
        VertexConsumerProvider.Immediate consumers = client.getBufferBuilders().getEntityVertexConsumers();
        try {
            dispatcher.render(entity, 0.0, 0.0, 0.0, 0.0f, 1.0f, matrices, consumers, LightmapTextureManager.MAX_LIGHT_COORDINATE);
            consumers.draw();
        } finally {
            dispatcher.setRenderShadows(true);
            RenderSystem.disableDepthTest();
            DiffuseLighting.enableGuiDepthLighting();
            matrices.pop();
        }
    }

    /**
     * Fallback volumetric 3D Benefactor-Panto hatchback at the exact same
     * static 3/4 top-down isometric angle when Benefactor-Panto isn't installed.
     */
    public static void renderProcedural(DrawContext context, int centerX, int groundY, float scale,
                                        int primaryRgb, int secondaryRgb, int emblemId) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return;
        }

        int primary = 0xFF000000 | (primaryRgb & 0xFFFFFF);
        int primaryDark = shade(primary, 0.72f);
        int secondary = 0xFF000000 | (secondaryRgb & 0xFFFFFF);
        int secondaryHi = brighten(secondary, 1.15f);

        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(centerX, groundY, 75.0f);
        matrices.scale(scale, scale, -scale);
        // Static 3/4 top-down isometric angle (matching real entity orientation, NO rotation/sway)
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-ISO_PITCH_DEG));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(ISO_YAW_DEG));

        DiffuseLighting.disableGuiDepthLighting();
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        VertexConsumerProvider.Immediate consumers = client.getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityTranslucent(WHITE_TEX));
        Matrix4f m = matrices.peek().getPositionMatrix();

        // Ground shadow pad under the car
        drawBox(vc, m, -0.68f, -0.02f, -1.00f, 0.68f, 0.00f, 0.96f, 0x55000000);

        // Lower chassis skirt & bumpers (primary darker)
        drawBox(vc, m, -0.56f, -0.22f, -0.90f, 0.56f, -0.10f, 0.84f, primaryDark);
        drawBox(vc, m, -0.54f, -0.20f, -0.95f, 0.54f, -0.11f, -0.88f, 0xFF1F2937);
        drawBox(vc, m, -0.54f, -0.20f, 0.82f, 0.54f, -0.11f, 0.89f, 0xFF1F2937);

        // Main lower body (PRIMARY color)
        drawBox(vc, m, -0.55f, -0.58f, -0.86f, 0.55f, -0.21f, 0.82f, primary);
        drawBox(vc, m, -0.51f, -0.66f, -0.84f, 0.51f, -0.56f, -0.34f, primary);

        // Secondary racing accent trim stripe along lower sides & hood
        drawBox(vc, m, -0.565f, -0.54f, -0.78f, 0.565f, -0.47f, 0.74f, secondary);
        drawBox(vc, m, -0.14f, -0.675f, -0.83f, 0.14f, -0.655f, -0.34f, secondaryHi);

        // Cabin greenhouse upper body (SECONDARY color)
        drawBox(vc, m, -0.49f, -1.08f, -0.36f, 0.49f, -0.58f, 0.74f, secondary);
        drawBox(vc, m, -0.45f, -1.14f, -0.30f, 0.45f, -1.07f, 0.68f, secondaryHi);
        drawBox(vc, m, -0.46f, -1.15f, 0.64f, 0.46f, -1.09f, 0.80f, primaryDark);

        // Windows
        drawBox(vc, m, -0.42f, -1.01f, -0.385f, 0.42f, -0.64f, -0.34f, 0xDD1E3A5F);
        drawBox(vc, m, -0.30f, -0.96f, -0.392f, -0.06f, -0.76f, -0.375f, 0x55BAE6FD);
        drawBox(vc, m, -0.40f, -1.00f, 0.72f, 0.40f, -0.66f, 0.765f, 0xDD1E3A5F);
        drawBox(vc, m, -0.505f, -1.00f, -0.26f, -0.475f, -0.64f, 0.20f, 0xDD1E3A5F);
        drawBox(vc, m, -0.505f, -1.00f, 0.28f, -0.475f, -0.64f, 0.64f, 0xDD1E3A5F);
        drawBox(vc, m, 0.475f, -1.00f, -0.26f, 0.505f, -0.64f, 0.20f, 0xDD1E3A5F);
        drawBox(vc, m, 0.475f, -1.00f, 0.28f, 0.505f, -0.64f, 0.64f, 0xDD1E3A5F);

        // Side mirrors (SECONDARY)
        drawBox(vc, m, -0.62f, -0.69f, -0.30f, -0.49f, -0.60f, -0.18f, secondary);
        drawBox(vc, m, 0.49f, -0.69f, -0.30f, 0.62f, -0.60f, -0.18f, secondary);

        // Headlights, grille, taillights & plates
        drawBox(vc, m, -0.26f, -0.44f, -0.89f, 0.26f, -0.26f, -0.84f, 0xFF0F172A);
        drawBox(vc, m, -0.48f, -0.52f, -0.89f, -0.30f, -0.36f, -0.84f, 0xFFFEF08A);
        drawBox(vc, m, 0.30f, -0.52f, -0.89f, 0.48f, -0.36f, -0.84f, 0xFFFEF08A);
        drawBox(vc, m, -0.16f, -0.22f, -0.962f, 0.16f, -0.12f, -0.935f, 0xFFF1F5F9);
        drawBox(vc, m, -0.48f, -0.54f, 0.80f, -0.28f, -0.36f, 0.85f, 0xFFEF4444);
        drawBox(vc, m, 0.28f, -0.54f, 0.80f, 0.48f, -0.36f, 0.85f, 0xFFEF4444);
        drawBox(vc, m, -0.16f, -0.22f, 0.875f, 0.16f, -0.12f, 0.902f, 0xFFF1F5F9);

        // 4 real 3D wheels
        float[] wheelX = new float[]{-0.56f, 0.56f};
        float[] wheelZ = new float[]{-0.56f, 0.52f};
        for (float wx : wheelX) {
            float sign = wx < 0 ? -1.0f : 1.0f;
            float tx1 = sign < 0 ? -0.63f : 0.47f;
            float tx2 = sign < 0 ? -0.47f : 0.63f;
            float rx1 = sign < 0 ? -0.648f : 0.612f;
            float rx2 = sign < 0 ? -0.612f : 0.648f;
            for (float wz : wheelZ) {
                drawBox(vc, m, tx1, -0.32f, wz - 0.17f, tx2, 0.00f, wz + 0.17f, 0xFF111827);
                drawBox(vc, m, rx1, -0.24f, wz - 0.09f, rx2, -0.08f, wz + 0.09f, 0xFFCBD5E1);
            }
        }

        // 3D Crew Emblem badge on both doors and hood when emblemId > 0
        if (emblemId > 0 && emblemId < RaceTrackManager.EMBLEM_COLORS.length) {
            int eColor = 0xFF000000 | RaceTrackManager.EMBLEM_COLORS[emblemId];
            drawDoorEmblem(vc, m, -0.578f, -0.558f, -0.36f, 0.04f, eColor, emblemId);
            drawDoorEmblem(vc, m, 0.558f, 0.578f, -0.36f, 0.04f, eColor, emblemId);
            drawBox(vc, m, -0.11f, -0.688f, -0.72f, 0.11f, -0.668f, -0.50f, 0xFF0F172A);
            drawBox(vc, m, -0.08f, -0.695f, -0.69f, 0.08f, -0.674f, -0.53f, eColor);
        }

        consumers.draw();

        RenderSystem.disableDepthTest();
        DiffuseLighting.enableGuiDepthLighting();
        matrices.pop();
    }

    private static void drawDoorEmblem(VertexConsumer vc, Matrix4f m,
                                       float x1, float x2, float cy, float cz,
                                       int eColor, int emblemId) {
        drawBox(vc, m, x1, cy - 0.11f, cz - 0.13f, x2, cy + 0.11f, cz + 0.13f, 0xFF0F172A);
        drawBox(vc, m, x1 - 0.004f, cy - 0.09f, cz - 0.11f, x2 + 0.004f, cy + 0.09f, cz + 0.11f, eColor);
        drawBox(vc, m, x1 - 0.008f, cy - 0.07f, cz - 0.09f, x2 + 0.008f, cy + 0.07f, cz + 0.09f, 0xFF111827);

        float ox1 = x1 - 0.012f;
        float ox2 = x2 + 0.012f;
        int variant = emblemId % 5;
        if (variant == 1) {
            drawBox(vc, m, ox1, cy - 0.05f, cz - 0.02f, ox2, cy + 0.05f, cz + 0.02f, eColor);
            drawBox(vc, m, ox1, cy - 0.02f, cz - 0.06f, ox2, cy + 0.02f, cz + 0.06f, eColor);
        } else if (variant == 2) {
            drawBox(vc, m, ox1, cy - 0.05f, cz - 0.06f, ox2, cy + 0.05f, cz - 0.02f, eColor);
            drawBox(vc, m, ox1, cy - 0.03f, cz + 0.01f, ox2, cy + 0.05f, cz + 0.06f, eColor);
        } else if (variant == 3) {
            drawBox(vc, m, ox1, cy - 0.05f, cz - 0.05f, ox2, cy - 0.005f, cz + 0.01f, eColor);
            drawBox(vc, m, ox1, cy - 0.005f, cz - 0.01f, ox2, cy + 0.05f, cz + 0.05f, eColor);
        } else if (variant == 4) {
            drawBox(vc, m, ox1, cy - 0.045f, cz - 0.045f, ox2, cy + 0.045f, cz + 0.045f, eColor);
            drawBox(vc, m, ox1, cy - 0.018f, cz - 0.075f, ox2, cy + 0.018f, cz + 0.075f, eColor);
        } else {
            drawBox(vc, m, ox1, cy - 0.055f, cz - 0.06f, ox2, cy + 0.055f, cz - 0.02f, eColor);
            drawBox(vc, m, ox1, cy - 0.055f, cz + 0.02f, ox2, cy + 0.055f, cz + 0.06f, eColor);
        }
    }

    private static int shade(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, Math.max(0, Math.round(((argb >>> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(((argb >>> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, Math.round((argb & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int brighten(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, Math.round(((argb >>> 16) & 0xFF) * factor + 16));
        int g = Math.min(255, Math.round(((argb >>> 8) & 0xFF) * factor + 16));
        int b = Math.min(255, Math.round((argb & 0xFF) * factor + 16));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void drawBox(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1,
                                float x2, float y2, float z2, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        quad(vc, m, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1, mul(r, 0.92f), mul(g, 0.92f), mul(b, 0.92f), a, 0, 0, -1);
        quad(vc, m, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2, mul(r, 0.80f), mul(g, 0.80f), mul(b, 0.80f), a, 0, 0, 1);
        quad(vc, m, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2, mul(r, 0.84f), mul(g, 0.84f), mul(b, 0.84f), a, -1, 0, 0);
        quad(vc, m, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1, mul(r, 0.76f), mul(g, 0.76f), mul(b, 0.76f), a, 1, 0, 0);
        quad(vc, m, x1, y1, z2, x2, y1, z2, x2, y1, z1, x1, y1, z1, mul(r, 1.00f), mul(g, 1.00f), mul(b, 1.00f), a, 0, -1, 0);
        quad(vc, m, x1, y2, z1, x2, y2, z1, x2, y2, z2, x1, y2, z2, mul(r, 0.62f), mul(g, 0.62f), mul(b, 0.62f), a, 0, 1, 0);
    }

    private static int mul(int c, float f) {
        return Math.min(255, Math.max(0, Math.round(c * f)));
    }

    private static void quad(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float x4, float y4, float z4,
                             int r, int g, int b, int a,
                             float nx, float ny, float nz) {
        int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int ov = OverlayTexture.DEFAULT_UV;
        vc.vertex(m, x1, y1, z1).color(r, g, b, a).texture(0, 0).overlay(ov).light(light).normal(nx, ny, nz);
        vc.vertex(m, x2, y2, z2).color(r, g, b, a).texture(1, 0).overlay(ov).light(light).normal(nx, ny, nz);
        vc.vertex(m, x3, y3, z3).color(r, g, b, a).texture(1, 1).overlay(ov).light(light).normal(nx, ny, nz);
        vc.vertex(m, x4, y4, z4).color(r, g, b, a).texture(0, 1).overlay(ov).light(light).normal(nx, ny, nz);
    }
}
