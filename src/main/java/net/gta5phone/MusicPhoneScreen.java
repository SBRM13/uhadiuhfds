package net.gta5phone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/**
 * Lightweight transparent overlay screen opened when the user enters the "Музыка" app
 * inside the phone. Unlocks the mouse cursor so the user can click Prev / Play-Pause / Next,
 * drag the volume slider, refresh the folder, and return without stopping playback.
 */
public class MusicPhoneScreen extends Screen {
    private static final int ACCENT = 0xFFA855F7;
    private static final int ACCENT_BRIGHT = 0xFFD946EF;

    private boolean draggingVolume = false;

    // Cached hitboxes (relative to current screen size)
    private int backBtnX, backBtnY, backBtnW, backBtnH;
    private int refreshBtnX, refreshBtnY, refreshBtnW, refreshBtnH;
    private int prevBtnX, prevBtnY, prevBtnW, prevBtnH;
    private int playBtnX, playBtnY, playBtnW, playBtnH;
    private int nextBtnX, nextBtnY, nextBtnW, nextBtnH;
    private int volBarX, volBarY, volBarW, volBarH;
    private int folderBtnX, folderBtnY, folderBtnW, folderBtnH;

    public MusicPhoneScreen() {
        super(Text.literal("Музыка"));
    }

    @Override
    protected void init() {
        super.init();
        MusicPlayerManager.scanTracks();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Completely transparent — keep the game world crisp and visible
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
        if (client == null || client.textRenderer == null) {
            return;
        }

        // Exact same phone position & size as PhoneRenderer
        int phoneH = Math.min(238, Math.max(156, this.height - 34));
        int phoneW = Math.round(phoneH * 0.525f);
        int marginX = 14;
        int marginY = 12;
        int px = this.width - phoneW - marginX;
        int py = this.height - phoneH - marginY;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        // Phone drop shadow & titanium frame
        PhoneRenderer.fillRounded(context, px + 3, py + 4, phoneW, phoneH, 11, 0x55000000);
        PhoneRenderer.fillRounded(context, px, py, phoneW, phoneH, 10, 0xFF2B3240);
        PhoneRenderer.fillRounded(context, px + 1, py + 1, phoneW - 2, phoneH - 2, 9, 0xFF0C0F14);

        // Speaker & camera
        int speakerW = Math.max(18, phoneW / 4);
        int speakerX = px + (phoneW - speakerW) / 2;
        context.fill(speakerX, py + 4, speakerX + speakerW, py + 6, 0xFF2A313D);
        context.fill(speakerX + speakerW + 5, py + 4, speakerX + speakerW + 7, py + 6, 0xFF1D4ED8);

        int sx = px + 4;
        int sy = py + 10;
        int sw = phoneW - 8;
        int sh = phoneH - 18;

        context.enableScissor(sx, sy, sx + sw, sy + sh);
        context.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF1B1028, 0xFF0B0E17);

        // Header bar
        int headerH = 20;
        context.fill(sx, sy, sx + sw, sy + headerH, 0xEE181124);
        context.fill(sx, sy + headerH - 1, sx + sw, sy + headerH, ACCENT);

        backBtnX = sx + 3;
        backBtnY = sy + 4;
        backBtnW = 31;
        backBtnH = 12;
        boolean hovBack = isInside(mouseX, mouseY, backBtnX, backBtnY, backBtnW, backBtnH);
        PhoneRenderer.fillRounded(context, backBtnX, backBtnY, backBtnW, backBtnH, 3, hovBack ? 0x88A855F7 : 0x44A855F7);
        drawScaled(context, "‹ Назад", backBtnX + 3, backBtnY + 3, 0.56f, 0xFFF3E8FF, false);

        context.drawTexture(PhoneApp.MUSIC.getIcon(), sx + 38, sy + 4, 12, 12, 0.0f, 0.0f, 256, 256, 256, 256);
        drawScaled(context, "Музыка", sx + 53, sy + 7, 0.72f, 0xFFFFFFFF, true);

        // Refresh button
        refreshBtnW = 14;
        refreshBtnH = 12;
        refreshBtnX = sx + sw - refreshBtnW - 3;
        refreshBtnY = sy + 4;
        boolean hovRef = isInside(mouseX, mouseY, refreshBtnX, refreshBtnY, refreshBtnW, refreshBtnH);
        PhoneRenderer.fillRounded(context, refreshBtnX, refreshBtnY, refreshBtnW, refreshBtnH, 3, hovRef ? ACCENT : 0x33FFFFFF);
        drawCentered(context, "↻", refreshBtnX + refreshBtnW / 2.0f, refreshBtnY + 2.5f, 0.68f, 0xFFFFFFFF, false);

        // Album cover art
        int coverSize = Math.min(sw - 22, Math.max(58, (sh - 122)));
        int coverX = sx + (sw - coverSize) / 2;
        int coverY = sy + headerH + 8;
        context.fill(coverX - 1, coverY - 1, coverX + coverSize + 1, coverY + coverSize + 1, 0x55FFFFFF);

        Identifier coverId = MusicPlayerManager.getCurrentCoverId();
        if (coverId != null) {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            context.drawTexture(coverId, coverX, coverY, coverSize, coverSize, 0.0f, 0.0f, 1, 1, 1, 1);
        } else {
            context.fillGradient(coverX, coverY, coverX + coverSize, coverY + coverSize, 0xFF7E22CE, 0xFFEC4899);
            drawCentered(context, "♪", coverX + coverSize / 2.0f, coverY + coverSize / 2.0f - 12, 3.0f, 0xFFFFFFFF, true);
        }

        // Track title & index
        MusicPlayerManager.Track track = MusicPlayerManager.getCurrentTrack();
        String title = (track != null) ? track.displayName() : "Нет треков";
        if (title.length() > 18) {
            title = title.substring(0, 17) + "…";
        }
        int titleY = coverY + coverSize + 7;
        drawCentered(context, title, sx + sw / 2.0f, titleY, 0.72f, 0xFFFFFFFF, true);

        String sub = (MusicPlayerManager.getStatusText() != null)
                ? MusicPlayerManager.getStatusText()
                : (track != null
                    ? (MusicPlayerManager.getCurrentIndex() + 1) + " / " + MusicPlayerManager.getTrackCount()
                    : "Нажми M — папка");
        drawCentered(context, sub, sx + sw / 2.0f, titleY + 10, 0.56f, 0xFFD8B4FE, false);

        // Transport controls (Prev / Play-Pause / Next)
        int ctrlY = titleY + 23;
        int sideW = 24;
        int sideH = 20;
        playBtnW = 30;
        playBtnH = 22;
        playBtnX = sx + (sw - playBtnW) / 2;
        playBtnY = ctrlY;

        prevBtnX = playBtnX - sideW - 6;
        prevBtnY = ctrlY + 1;
        prevBtnW = sideW;
        prevBtnH = sideH;

        nextBtnX = playBtnX + playBtnW + 6;
        nextBtnY = ctrlY + 1;
        nextBtnW = sideW;
        nextBtnH = sideH;

        boolean hovPrev = isInside(mouseX, mouseY, prevBtnX, prevBtnY, prevBtnW, prevBtnH);
        boolean hovPlay = isInside(mouseX, mouseY, playBtnX, playBtnY, playBtnW, playBtnH);
        boolean hovNext = isInside(mouseX, mouseY, nextBtnX, nextBtnY, nextBtnW, nextBtnH);

        PhoneRenderer.fillRounded(context, prevBtnX, prevBtnY, prevBtnW, prevBtnH, 4, hovPrev ? 0xFF4C1D95 : 0xCC1F2433);
        PhoneRenderer.fillRounded(context, playBtnX, playBtnY, playBtnW, playBtnH, 5, hovPlay ? ACCENT_BRIGHT : ACCENT);
        PhoneRenderer.fillRounded(context, nextBtnX, nextBtnY, nextBtnW, nextBtnH, 4, hovNext ? 0xFF4C1D95 : 0xCC1F2433);

        drawCentered(context, "|◄", prevBtnX + prevBtnW / 2.0f, prevBtnY + 6.5f, 0.72f, 0xFFFFFFFF, true);
        String playGlyph = MusicPlayerManager.isActivelyPlaying() ? "||" : "▶";
        drawCentered(context, playGlyph, playBtnX + playBtnW / 2.0f, playBtnY + 7.0f, 0.85f, 0xFFFFFFFF, true);
        drawCentered(context, "►|", nextBtnX + nextBtnW / 2.0f, nextBtnY + 6.5f, 0.72f, 0xFFFFFFFF, true);

        // Volume slider
        int volLabelY = ctrlY + playBtnH + 9;
        int volPct = Math.round(MusicPlayerManager.getVolume() * 100.0f);
        drawScaled(context, "Громкость", sx + 10, volLabelY, 0.56f, 0xFFCBD5E1, false);
        String pctStr = volPct + "%";
        int pw = Math.round(this.textRenderer.getWidth(pctStr) * 0.56f);
        drawScaled(context, pctStr, sx + sw - pw - 10, volLabelY, 0.56f, 0xFFE9D5FF, false);

        volBarX = sx + 10;
        volBarY = volLabelY + 9;
        volBarW = sw - 20;
        volBarH = 6;
        context.fill(volBarX, volBarY, volBarX + volBarW, volBarY + volBarH, 0xFF1F2937);
        int fillW = Math.round(volBarW * MusicPlayerManager.getVolume());
        context.fill(volBarX, volBarY, volBarX + fillW, volBarY + volBarH, ACCENT_BRIGHT);
        int knobX = volBarX + fillW;
        context.fill(knobX - 2, volBarY - 2, knobX + 2, volBarY + volBarH + 2, 0xFFFFFFFF);

        // Button to open music folder
        folderBtnW = sw - 20;
        folderBtnH = 14;
        folderBtnX = sx + 10;
        folderBtnY = sy + sh - 22;
        boolean hovFolder = isInside(mouseX, mouseY, folderBtnX, folderBtnY, folderBtnW, folderBtnH);
        PhoneRenderer.fillRounded(context, folderBtnX, folderBtnY, folderBtnW, folderBtnH, 3, hovFolder ? 0xFF334155 : 0xAA1E2230);
        drawCentered(context, "Папка музыки (M)", folderBtnX + folderBtnW / 2.0f, folderBtnY + 4.0f, 0.56f, 0xFFE2E8F0, false);

        // Bottom gesture pill
        int barW = Math.max(26, sw / 3);
        context.fill(sx + (sw - barW) / 2, sy + sh - 4, sx + (sw + barW) / 2, sy + sh - 2, 0xCCFFFFFF);

        context.disableScissor();
        RenderSystem.disableBlend();
    }

    private void updateVolumeFromMouse(double mouseX) {
        if (volBarW <= 0) return;
        float t = (float) ((mouseX - volBarX) / (double) volBarW);
        MusicPlayerManager.setVolume(MathHelper.clamp(t, 0.0f, 1.0f));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (isInside(mouseX, mouseY, backBtnX, backBtnY, backBtnW, backBtnH)) {
            this.close();
            return true;
        }
        if (isInside(mouseX, mouseY, refreshBtnX, refreshBtnY, refreshBtnW, refreshBtnH)) {
            MusicPlayerManager.scanTracks();
            PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.1f, 0.6f);
            return true;
        }
        if (isInside(mouseX, mouseY, prevBtnX, prevBtnY, prevBtnW, prevBtnH)) {
            MusicPlayerManager.prevTrack();
            PhoneSounds.play(PhoneSounds.PHONE_NAV, 0.9f, 0.55f);
            return true;
        }
        if (isInside(mouseX, mouseY, playBtnX, playBtnY, playBtnW, playBtnH)) {
            MusicPlayerManager.togglePlayPause();
            PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.6f);
            return true;
        }
        if (isInside(mouseX, mouseY, nextBtnX, nextBtnY, nextBtnW, nextBtnH)) {
            MusicPlayerManager.nextTrack();
            PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.1f, 0.55f);
            return true;
        }
        if (isInside(mouseX, mouseY, volBarX - 4, volBarY - 5, volBarW + 8, volBarH + 10)) {
            draggingVolume = true;
            updateVolumeFromMouse(mouseX);
            return true;
        }
        if (isInside(mouseX, mouseY, folderBtnX, folderBtnY, folderBtnW, folderBtnH)) {
            MusicPlayerManager.openMusicFolder();
            PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.6f);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingVolume && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            updateVolumeFromMouse(mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            draggingVolume = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            this.close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_M) {
            MusicPlayerManager.openMusicFolder();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE) {
            MusicPlayerManager.togglePlayPause();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            MusicPlayerManager.prevTrack();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            MusicPlayerManager.nextTrack();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void close() {
        PhoneSounds.play(PhoneSounds.PHONE_BACK, 1.0f, 0.65f);
        // Music keeps playing in the background!
        PhoneState.returnHomeFromMusic();
        super.close();
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawScaled(DrawContext context, String text, float x, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(x, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        context.drawText(this.textRenderer, text, 0, 0, color, shadow);
        m.pop();
    }

    private void drawCentered(DrawContext context, String text, float cx, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(cx, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        int tw = this.textRenderer.getWidth(text);
        context.drawText(this.textRenderer, text, -tw / 2, 0, color, shadow);
        m.pop();
    }
}
