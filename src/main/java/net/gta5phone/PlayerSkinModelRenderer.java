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
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.EntityModelLoader;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

/**
 * Renders a 3D player skin model directly from SkinTextures, with optional
 * glossy teal-blue GTA Online racing helmet on top of the head.
 * Convention: yawDegrees = 0 faces straight at the viewer (front face).
 */
public final class PlayerSkinModelRenderer {
    private static final Identifier WHITE_TEX = Identifier.ofVanilla("textures/misc/white.png");

    private static PlayerEntityModel<?> wideModel;
    private static PlayerEntityModel<?> slimModel;

    private PlayerSkinModelRenderer() {
    }

    private static PlayerEntityModel<?> getModel(MinecraftClient client, SkinTextures skin) {
        if (wideModel == null || slimModel == null) {
            EntityModelLoader loader = client.getEntityModelLoader();
            wideModel = new PlayerEntityModel<>(loader.getModelPart(EntityModelLayers.PLAYER), false);
            slimModel = new PlayerEntityModel<>(loader.getModelPart(EntityModelLayers.PLAYER_SLIM), true);
            wideModel.child = false;
            slimModel.child = false;
        }
        boolean slim = skin != null && skin.model() == SkinTextures.Model.SLIM;
        return slim ? slimModel : wideModel;
    }

    public static void render(DrawContext context, SkinTextures skin, int centerX, int centerY,
                              float scale, float yawDegrees, float bobOffset) {
        render(context, skin, centerX, centerY, scale, yawDegrees, bobOffset, false, -8.0f);
    }

    public static void render(DrawContext context, SkinTextures skin, int centerX, int centerY,
                              float scale, float yawDegrees, float bobOffset, boolean showHelmet) {
        render(context, skin, centerX, centerY, scale, yawDegrees, bobOffset, showHelmet, -8.0f);
    }

    public static void render(DrawContext context, SkinTextures skin, int centerX, int centerY,
                              float scale, float yawDegrees, float bobOffset, boolean showHelmet, float pitchDegrees) {
        if (skin == null || skin.texture() == null) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return;
        }

        PlayerEntityModel<?> model = getModel(client, skin);
        model.setVisible(true);
        resetPose(model, yawDegrees);

        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(centerX, centerY + bobOffset, 150.0f);
        matrices.scale(scale, scale, -scale);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchDegrees));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawDegrees));
        matrices.translate(0.0f, -0.52f, 0.0f);

        DiffuseLighting.disableGuiDepthLighting();
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        VertexConsumerProvider.Immediate consumers = client.getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer consumer = consumers.getBuffer(RenderLayer.getEntityTranslucent(skin.texture()));
        model.render(matrices, consumer, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);

        if (showHelmet) {
            renderRacingHelmet(matrices, consumers);
        }

        consumers.draw();

        RenderSystem.disableDepthTest();
        DiffuseLighting.enableGuiDepthLighting();
        matrices.pop();
    }

    private static void renderRacingHelmet(MatrixStack matrices, VertexConsumerProvider consumers) {
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityTranslucent(WHITE_TEX));
        Matrix4f mat = matrices.peek().getPositionMatrix();

        // Main outer teal shell
        drawBox(vc, mat, -0.295f, -0.555f, -0.295f, 0.295f, -0.10f, 0.295f, 0xFF1F8EA3);
        // Glossy top dome cap
        drawBox(vc, mat, -0.255f, -0.595f, -0.255f, 0.255f, -0.545f, 0.255f, 0xFF2AA9C2);
        // Back neck guard
        drawBox(vc, mat, -0.290f, -0.16f, 0.08f, 0.290f, 0.01f, 0.305f, 0xFF19778A);
        // Dark forehead visor brim strip (front face is -Z)
        drawBox(vc, mat, -0.285f, -0.355f, -0.320f, 0.285f, -0.285f, -0.265f, 0xFF1E293B);
        // Subtle glossy sheen strip
        drawBox(vc, mat, -0.16f, -0.56f, -0.302f, 0.06f, -0.44f, -0.290f, 0x66FFFFFF);
        // Side ear pads
        drawBox(vc, mat, -0.305f, -0.26f, -0.10f, -0.285f, -0.02f, 0.14f, 0xFF111827);
        drawBox(vc, mat, 0.285f, -0.26f, -0.10f, 0.305f, -0.02f, 0.14f, 0xFF111827);
    }

    private static void drawBox(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1,
                                float x2, float y2, float z2, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int ov = OverlayTexture.DEFAULT_UV;

        quad(vc, m, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1, r, g, b, a, light, ov, 0, 0, -1);
        quad(vc, m, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2, r, g, b, a, light, ov, 0, 0, 1);
        quad(vc, m, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2, r, g, b, a, light, ov, -1, 0, 0);
        quad(vc, m, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1, r, g, b, a, light, ov, 1, 0, 0);
        quad(vc, m, x1, y1, z2, x2, y1, z2, x2, y1, z1, x1, y1, z1, r, g, b, a, light, ov, 0, -1, 0);
        quad(vc, m, x1, y2, z1, x2, y2, z1, x2, y2, z2, x1, y2, z2, r, g, b, a, light, ov, 0, 1, 0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float x4, float y4, float z4,
                             int r, int g, int b, int a, int light, int ov,
                             float nx, float ny, float nz) {
        vc.vertex(m, x1, y1, z1).color(r, g, b, a).texture(0, 0).overlay(ov).light(light).normal(nx, ny, nz);
        vc.vertex(m, x2, y2, z2).color(r, g, b, a).texture(1, 0).overlay(ov).light(light).normal(nx, ny, nz);
        vc.vertex(m, x3, y3, z3).color(r, g, b, a).texture(1, 1).overlay(ov).light(light).normal(nx, ny, nz);
        vc.vertex(m, x4, y4, z4).color(r, g, b, a).texture(0, 1).overlay(ov).light(light).normal(nx, ny, nz);
    }

    private static void resetPose(PlayerEntityModel<?> model, float yawDegrees) {
        float idleRad = (float) Math.sin(Math.toRadians(yawDegrees * 2.0f)) * 0.025f;

        model.head.setAngles(0.0f, 0.0f, 0.0f);
        model.hat.setAngles(0.0f, 0.0f, 0.0f);
        model.body.setAngles(0.0f, 0.0f, 0.0f);
        model.jacket.setAngles(0.0f, 0.0f, 0.0f);

        model.leftArm.setAngles(idleRad, 0.0f, -0.05f);
        model.leftSleeve.setAngles(idleRad, 0.0f, -0.05f);
        model.rightArm.setAngles(-idleRad, 0.0f, 0.05f);
        model.rightSleeve.setAngles(-idleRad, 0.0f, 0.05f);

        model.leftLeg.setAngles(0.0f, 0.0f, 0.0f);
        model.leftPants.setAngles(0.0f, 0.0f, 0.0f);
        model.rightLeg.setAngles(0.0f, 0.0f, 0.0f);
        model.rightPants.setAngles(0.0f, 0.0f, 0.0f);
    }
}
