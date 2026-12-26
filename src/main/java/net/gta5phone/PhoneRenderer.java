package net.gta5phone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

public final class PhoneRenderer {
    private static final Identifier TELEGRAM_IMAGE = Identifier.of(
            Gta5PhoneClient.MOD_ID, "textures/gui/telegram_image.png"
    );
    // Exact original dimensions of the embedded Telegram screenshot
    private static final int TELEGRAM_IMG_W = 367;
    private static final int TELEGRAM_IMG_H = 472;

    private static final int MAGENTA = 0xFFE03A8C;
    private static final int MAGENTA_BRIGHT = 0xFFFF4BA3;

    private PhoneRenderer() {
    }

    public static void render(DrawContext context, RenderTickCounter tickCounter) {
        PhoneState.update();
        if (!PhoneState.shouldRender()) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.currentScreen instanceof MusicPhoneScreen) {
            return;
        }
        if (client == null || client.textRenderer == null) {
            return;
        }

        TextRenderer tr = client.textRenderer;
        int winW = context.getScaledWindowWidth();
        int winH = context.getScaledWindowHeight();

        // Responsive smartphone size that fits cleanly in the bottom-right corner
        int phoneH = Math.min(238, Math.max(156, winH - 34));
        int phoneW = Math.round(phoneH * 0.525f);

        int marginX = 14;
        int marginY = 12;

        float slide = PhoneState.getSlideEased();
        int baseX = winW - phoneW - marginX;
        int baseY = winH - phoneH - marginY;
        int offsetY = Math.round((1.0f - slide) * (phoneH + marginY + 24));

        int px = baseX;
        int py = baseY + offsetY;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        // Soft drop shadow behind chassis
        fillRounded(context, px + 3, py + 4, phoneW, phoneH, 11, 0x55000000);
        fillRounded(context, px + 1, py + 2, phoneW + 1, phoneH + 1, 11, 0x44000000);

        // Side physical buttons (volume & power)
        context.fill(px - 2, py + 34, px, py + 48, 0xFF394252);
        context.fill(px - 2, py + 53, px, py + 67, 0xFF394252);
        context.fill(px + phoneW, py + 44, px + phoneW + 2, py + 64, 0xFF394252);

        // Outer metallic titanium frame
        fillRounded(context, px, py, phoneW, phoneH, 10, 0xFF2B3240);
        // Inner dark glass bezel
        fillRounded(context, px + 1, py + 1, phoneW - 2, phoneH - 2, 9, 0xFF0C0F14);
        // Subtle top rim highlight
        context.fill(px + 10, py + 1, px + phoneW - 10, py + 2, 0x33FFFFFF);

        // Inner screen bounds
        int bezelSide = 4;
        int bezelTop = 10;
        int bezelBottom = 8;
        int sx = px + bezelSide;
        int sy = py + bezelTop;
        int sw = phoneW - bezelSide * 2;
        int sh = phoneH - bezelTop - bezelBottom;

        // Speaker slit and front camera lens on top bezel
        int speakerW = Math.max(18, phoneW / 4);
        int speakerX = px + (phoneW - speakerW) / 2;
        context.fill(speakerX, py + 4, speakerX + speakerW, py + 6, 0xFF2A313D);
        int camX = speakerX + speakerW + 5;
        context.fill(camX, py + 4, camX + 2, py + 6, 0xFF1D4ED8);

        // Screen background wallpaper (GTA 5 midnight-sunset gradient)
        context.enableScissor(sx, sy, sx + sw, sy + sh);
        context.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF0B192C, 0xFF1A2942);
        context.fillGradient(sx, sy + sh / 2, sx + sw, sy + sh, 0x001E3A5F, 0x662AABEE);
        context.fillGradient(sx, sy + 20, sx + sw, sy + 64, 0x18FFFFFF, 0x00FFFFFF);

        // Status bar (time, signal bars, battery)
        int statusH = 13;
        renderStatusBar(context, tr, client, sx, sy, sw, statusH);

        // Content area below status bar
        int cx = sx;
        int cy = sy + statusH;
        int cw = sw;
        int ch = sh - statusH - 7;

        float appEase = PhoneState.getAppOpenEased();
        PhoneApp renderedApp = PhoneState.getRenderedApp();

        // Home screen (slides subtly back/left as an app opens)
        if (appEase < 0.999f) {
            int homeShiftX = -Math.round(appEase * cw * 0.22f);
            renderHomeScreen(context, tr, client, cx + homeShiftX, cy, cw, ch);
        }

        // Active / transitioning app view
        if (renderedApp != null && appEase > 0.001f) {
            int appShiftY = Math.round((1.0f - appEase) * (ch + 16));
            renderAppScreen(context, tr, renderedApp, cx, cy + appShiftY, cw, ch + 7);
        }

        // Bottom gesture indicator pill (home bar)
        int barW = Math.max(26, sw / 3);
        int barX = sx + (sw - barW) / 2;
        int barY = sy + sh - 4;
        int barColor = (renderedApp != null && appEase > 0.5f) ? 0xCCFFFFFF : 0x99FFFFFF;
        context.fill(barX, barY, barX + barW, barY + 2, barColor);

        context.disableScissor();

        // Clean up GL state
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
    }

    private static void renderStatusBar(DrawContext context, TextRenderer tr, MinecraftClient client,
                                        int x, int y, int w, int h) {
        context.fill(x, y, x + w, y + h, 0x44000000);

        String timeText = formatGameTime(client);
        drawScaledText(context, tr, timeText, x + 5, y + 3, 0.72f, 0xFFF1F5F9, false);

        // Battery icon (far right)
        int batW = 11;
        int batH = 6;
        int batX = x + w - batW - 6;
        int batY = y + 3;
        context.fill(batX, batY, batX + batW, batY + batH, 0xCCCBD5E1);
        context.fill(batX + 1, batY + 1, batX + batW - 1, batY + batH - 1, 0xFF0F172A);
        context.fill(batX + 2, batY + 2, batX + batW - 3, batY + batH - 2, 0xFF22C55E);
        context.fill(batX + batW, batY + 2, batX + batW + 1, batY + batH - 2, 0xCCCBD5E1);

        // Signal strength bars
        int sigRight = batX - 4;
        for (int i = 0; i < 4; i++) {
            int barH = 2 + i;
            int bx = sigRight - (3 - i) * 3 - 2;
            int by = y + 9 - barH;
            context.fill(bx, by, bx + 2, y + 9, 0xFFF8FAFC);
        }
    }

    private static void renderHomeScreen(DrawContext context, TextRenderer tr, MinecraftClient client,
                                         int x, int y, int w, int h) {
        String timeStr = formatGameTime(client);
        drawCenteredScaledText(context, tr, timeStr, x + w / 2.0f, y + 10, 1.55f, 0xFFFFFFFF, true);

        long day = (client.world != null) ? (client.world.getTimeOfDay() / 24000L) + 1 : 1;
        drawCenteredScaledText(context, tr, "iFruit  •  День " + day, x + w / 2.0f, y + 27, 0.65f, 0xFF94A3B8, false);

        context.fill(x + 14, y + 38, x + w - 14, y + 39, 0x22FFFFFF);

        PhoneApp[] apps = PhoneApp.values();
        int cols = 2;
        int rows = (apps.length + cols - 1) / cols;
        int iconSize = Math.min(32, Math.max(24, (w - 30) / 2));
        int gapX = Math.max(10, (w - iconSize * cols) / (cols + 1));
        int rowStride = iconSize + 20;
        int gridH = rows * rowStride - 8;
        int startRowY = y + Math.max(46, 40 + (h - 78 - gridH) / 2);

        float pulse = 0.5f + 0.5f * (float) Math.sin(PhoneState.getTimeSeconds() * 5.0f);

        for (int i = 0; i < apps.length; i++) {
            PhoneApp app = apps[i];
            boolean selected = (i == PhoneState.getSelectedIndex());
            float scale = PhoneState.getIconScale(i);

            int col = i % cols;
            int row = i / cols;
            int cellX = x + gapX + col * (iconSize + gapX);
            int rowY = startRowY + row * rowStride;
            float centerX = cellX + iconSize / 2.0f;
            float centerY = rowY + iconSize / 2.0f;

            MatrixStack matrices = context.getMatrices();
            matrices.push();
            matrices.translate(centerX, centerY, 0.0f);
            matrices.scale(scale, scale, 1.0f);

            int half = iconSize / 2;

            if (selected) {
                int glowAlpha = Math.round(90 + pulse * 85);
                int accentRgb = app.getAccentColor() & 0x00FFFFFF;
                int glowColor = (glowAlpha << 24) | accentRgb;
                fillRounded(context, -half - 3, -half - 3, iconSize + 6, iconSize + 6, 8, glowColor);
                fillRounded(context, -half - 1, -half - 1, iconSize + 2, iconSize + 2, 7, 0xFFFFFFFF);
            }

            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, selected ? 1.0f : 0.86f);
            context.drawTexture(
                    app.getIcon(),
                    -half, -half,
                    iconSize, iconSize,
                    0.0f, 0.0f,
                    256, 256,
                    256, 256
            );
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            matrices.pop();

            int labelColor = selected ? 0xFFFFFFFF : 0xFFCBD5E1;
            drawCenteredScaledText(context, tr, app.getTitle(), centerX, rowY + iconSize + 7, 0.58f, labelColor, true);
        }

        PhoneApp focused = apps[PhoneState.getSelectedIndex()];
        int pillW = w - 20;
        int pillX = x + 10;
        int pillY = y + h - 35;
        fillRounded(context, pillX, pillY, pillW, 13, 4, 0x660F172A);
        String openHint = (focused == PhoneApp.SUMMON_CAR) ? "Enter — вызвать машину" : ("Enter — открыть " + focused.getTitle());
        drawCenteredScaledText(context, tr, openHint, x + w / 2.0f, pillY + 3.5f, 0.58f, 0xFFE2E8F0, false);

        drawCenteredScaledText(context, tr, "Стрелки Выбор  •  Esc/Caps Закр.", x + w / 2.0f, y + h - 16, 0.54f, 0xFF94A3B8, false);
    }

    private static void renderAppScreen(DrawContext context, TextRenderer tr, PhoneApp app,
                                        int x, int y, int w, int h) {
        if (app == PhoneApp.TELEGRAM) {
            renderTelegramApp(context, tr, x, y, w, h);
        } else {
            renderRacesApp(context, tr, x, y, w, h);
        }
    }

    private static void renderTelegramApp(DrawContext context, TextRenderer tr,
                                          int x, int y, int w, int h) {
        context.fill(x, y, x + w, y + h, 0xFF0E1621);

        int headerH = 20;
        context.fill(x, y, x + w, y + headerH, 0xFF17212B);
        context.fill(x, y + headerH - 1, x + w, y + headerH, 0xFF2AABEE);

        fillRounded(context, x + 3, y + 4, 31, 12, 3, 0x332AABEE);
        drawScaledText(context, tr, "‹ Назад", x + 6, y + 7, 0.58f, 0xFF7DD3FC, false);

        context.drawTexture(
                PhoneApp.TELEGRAM.getIcon(),
                x + 38, y + 4,
                12, 12,
                0.0f, 0.0f,
                256, 256,
                256, 256
        );
        drawScaledText(context, tr, "Telegram", x + 53, y + 7, 0.72f, 0xFFFFFFFF, true);

        int footerH = 15;
        int bodyX = x + 3;
        int bodyY = y + headerH + 3;
        int bodyW = w - 6;
        int bodyH = h - headerH - footerH - 6;

        fillRounded(context, bodyX, bodyY, bodyW, bodyH, 4, 0xFF17212B);

        float imgAspect = (float) TELEGRAM_IMG_W / (float) TELEGRAM_IMG_H;
        float boxAspect = (float) bodyW / (float) bodyH;

        int drawW;
        int drawH;
        if (imgAspect > boxAspect) {
            drawW = bodyW - 2;
            drawH = Math.round(drawW / imgAspect);
        } else {
            drawH = bodyH - 2;
            drawW = Math.round(drawH * imgAspect);
        }
        int drawX = bodyX + (bodyW - drawW) / 2;
        int drawY = bodyY + (bodyH - drawH) / 2;

        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        context.drawTexture(
                TELEGRAM_IMAGE,
                drawX, drawY,
                drawW, drawH,
                0.0f, 0.0f,
                TELEGRAM_IMG_W, TELEGRAM_IMG_H,
                TELEGRAM_IMG_W, TELEGRAM_IMG_H
        );

        context.fill(x, y + h - footerH, x + w, y + h, 0xFF17212B);
        drawCenteredScaledText(context, tr, "Backspace / Esc — назад", x + w / 2.0f, y + h - 11, 0.56f, 0xFF94A3B8, false);
    }

    private static void renderRacesApp(DrawContext context, TextRenderer tr,
                                       int x, int y, int w, int h) {
        // Dark motorsport background with magenta GTA Online race accent
        context.fillGradient(x, y, x + w, y + h, 0xFF15121D, 0xFF0B0C12);

        // Header bar with pink accent stripe
        int headerH = 20;
        context.fill(x, y, x + w, y + headerH, 0xFF1E1926);
        context.fill(x, y + headerH - 1, x + w, y + headerH, MAGENTA);

        // Back button chip
        fillRounded(context, x + 3, y + 4, 31, 12, 3, 0x44E03A8C);
        drawScaledText(context, tr, "‹ Назад", x + 6, y + 7, 0.58f, 0xFFFBCFE8, false);

        context.drawTexture(
                PhoneApp.RACES.getIcon(),
                x + 38, y + 4,
                12, 12,
                0.0f, 0.0f,
                256, 256,
                256, 256
        );
        drawScaledText(context, tr, "Гонки", x + 53, y + 7, 0.72f, 0xFFFFFFFF, true);

        PhoneState.RaceMenuStep step = PhoneState.getRaceMenuStep();
        int subIdx = PhoneState.getRaceSubIndex();

        // Compact racing icon + sub-menu title
        int iconSize = Math.min(34, Math.max(24, w / 3));
        int iconX = x + (w - iconSize) / 2;
        int iconY = y + headerH + 12;
        context.drawTexture(
                PhoneApp.RACES.getIcon(),
                iconX, iconY,
                iconSize, iconSize,
                0.0f, 0.0f,
                256, 256,
                256, 256
        );

        boolean inRace = RaceSessionClient.isRaceActive();
        int pendingCount = RaceLobbyData.getPendingInvites().size();

        if (!inRace && step == PhoneState.RaceMenuStep.INVITES) {
            drawCenteredScaledText(context, tr, "ВХОДЯЩИЕ ПРИГЛАШЕНИЯ", x + w / 2.0f, iconY + iconSize + 7, 0.58f, MAGENTA_BRIGHT, true);
            var invites = RaceLobbyData.getPendingInvites();
            int listY = iconY + iconSize + 20;
            if (invites.isEmpty()) {
                drawCenteredScaledText(context, tr, "Нет приглашений", x + w / 2.0f, listY + 18, 0.66f, 0xFF94A3B8, false);
            } else {
                int maxShow = Math.min(3, invites.size());
                int btnW = w - 12;
                int btnH = 26;
                int btnX = x + 6;
                for (int i = 0; i < maxShow; i++) {
                    var inv = invites.get(i);
                    int by = listY + i * (btnH + 5);
                    boolean sel = (i == subIdx);
                    fillRounded(context, btnX, by, btnW, btnH, 4, sel ? MAGENTA : 0xCC1E2230);
                    drawCenteredScaledText(context, tr, inv.hostName(), x + w / 2.0f, by + 5.0f, 0.68f, 0xFFFFFFFF, true);
                    drawCenteredScaledText(context, tr, "Карта " + (inv.mapIndex() + 1) + " • Enter Принять",
                            x + w / 2.0f, by + 15.5f, 0.48f, sel ? 0xFFFDE68A : 0xFF94A3B8, false);
                }
            }
            String toast = PhoneState.getPhoneToast();
            if (toast != null) {
                int ty = y + h - 32;
                fillRounded(context, x + 6, ty, w - 12, 13, 3, 0xE6181322);
                drawCenteredScaledText(context, tr, toast, x + w / 2.0f, ty + 3.5f, 0.50f, MAGENTA_BRIGHT, false);
            }
            int footerH = 15;
            context.fill(x, y + h - footerH, x + w, y + h, 0xFF1E1926);
            drawCenteredScaledText(context, tr, "Enter Принять • Del Откл. • Esc Назад", x + w / 2.0f, y + h - 11, 0.44f, 0xFFCBD5E1, false);
            return;
        }

        String subtitle = inRace
                ? "АКТИВНАЯ ГОНКА"
                : ((step == PhoneState.RaceMenuStep.MAIN) ? "МЕНЮ ГОНОК" : "РЕЖИМ ЛОББИ");
        drawCenteredScaledText(context, tr, subtitle, x + w / 2.0f, iconY + iconSize + 7, 0.72f, MAGENTA_BRIGHT, true);

        // In active race mode show ONLY 1 button: "Выйти из гонки"
        String[] labels = inRace
                ? new String[]{"Выйти из гонки"}
                : ((step == PhoneState.RaceMenuStep.MAIN)
                    ? new String[]{"Собрать лобби", "Приглашение"}
                    : new String[]{"Тестовый режим", "Обычный режим"});
        String[] badges = inRace
                ? new String[]{"Вернуться назад"}
                : ((step == PhoneState.RaceMenuStep.MAIN)
                    ? new String[]{"", pendingCount > 0 ? ("Новых: " + pendingCount) : "Пусто"}
                    : new String[]{"15 игроков", "Сервер"});

        int btnW = w - 14;
        int btnH = 26;
        int btnX = x + 7;
        int startY = iconY + iconSize + 22;

        float pulse = 0.5f + 0.5f * (float) Math.sin(PhoneState.getTimeSeconds() * 5.0f);

        for (int i = 0; i < labels.length; i++) {
            int by = startY + i * (btnH + 7);
            boolean selected = inRace || (i == subIdx);

            if (selected) {
                int glowAlpha = Math.round(70 + pulse * 60);
                fillRounded(context, btnX - 1, by - 1, btnW + 2, btnH + 2, 5, (glowAlpha << 24) | 0xFF4BA3);
                fillRounded(context, btnX, by, btnW, btnH, 4, MAGENTA);
                context.fill(btnX + 2, by + 1, btnX + btnW - 2, by + 2, 0x55FFFFFF);
            } else {
                fillRounded(context, btnX, by, btnW, btnH, 4, 0xCC1E2230);
                context.fill(btnX + 2, by + btnH - 1, btnX + btnW - 2, by + btnH, 0x33FFFFFF);
            }

            drawCenteredScaledText(context, tr, labels[i], x + w / 2.0f, by + (badges[i].isEmpty() ? 9.5f : 5.5f),
                    0.74f, 0xFFFFFFFF, true);

            if (!badges[i].isEmpty()) {
                int tagColor = selected ? 0xFFFDE68A : 0xFF94A3B8;
                drawCenteredScaledText(context, tr, badges[i], x + w / 2.0f, by + 16.0f, 0.54f, tagColor, false);
            }
        }

        // Optional toast inside phone
        String toast = PhoneState.getPhoneToast();
        if (toast != null) {
            int ty = y + h - 32;
            fillRounded(context, x + 6, ty, w - 12, 13, 3, 0xE6181322);
            drawCenteredScaledText(context, tr, toast, x + w / 2.0f, ty + 3.5f, 0.54f, MAGENTA_BRIGHT, false);
        }

        // Footer hint
        int footerH = 15;
        context.fill(x, y + h - footerH, x + w, y + h, 0xFF1E1926);
        drawCenteredScaledText(context, tr, "↑↓ Выбор  •  Enter Ок  •  Esc Назад", x + w / 2.0f, y + h - 11, 0.50f, 0xFFCBD5E1, false);
    }

    private static String formatGameTime(MinecraftClient client) {
        if (client.world == null) {
            return "12:00";
        }
        long ticks = client.world.getTimeOfDay() % 24000L;
        if (ticks < 0) {
            ticks += 24000L;
        }
        int totalMinutes = (int) ((ticks * 1440L) / 24000L);
        int hours = (totalMinutes / 60 + 6) % 24;
        int minutes = totalMinutes % 60;
        return String.format("%02d:%02d", hours, minutes);
    }

    private static void drawScaledText(DrawContext context, TextRenderer tr, String text,
                                       float x, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(x, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        context.drawText(tr, text, 0, 0, color, shadow);
        m.pop();
    }

    private static void drawCenteredScaledText(DrawContext context, TextRenderer tr, String text,
                                               float centerX, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(centerX, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        int tw = tr.getWidth(text);
        context.drawText(tr, text, -tw / 2, 0, color, shadow);
        m.pop();
    }

    static void fillRounded(DrawContext context, int x, int y, int w, int h, int radius, int color) {
        int r = Math.min(radius, Math.min(w, h) / 2);
        if (r <= 0) {
            context.fill(x, y, x + w, y + h, color);
            return;
        }
        context.fill(x + r, y, x + w - r, y + h, color);
        context.fill(x, y + r, x + r, y + h - r, color);
        context.fill(x + w - r, y + r, x + w, y + h - r, color);

        for (int dy = 0; dy < r; dy++) {
            float ny = (r - dy - 0.5f) / r;
            int dx = (int) Math.round(r - Math.sqrt(Math.max(0.0f, 1.0f - ny * ny)) * r);
            context.fill(x + dx, y + dy, x + r, y + dy + 1, color);
            context.fill(x + w - r, y + dy, x + w - dx, y + dy + 1, color);
            context.fill(x + dx, y + h - dy - 1, x + r, y + h - dy, color);
            context.fill(x + w - r, y + h - dy - 1, x + w - dx, y + h - dy, color);
        }
    }
}
