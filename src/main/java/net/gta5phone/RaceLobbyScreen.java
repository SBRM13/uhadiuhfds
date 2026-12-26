package net.gta5phone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.gta5phone.RaceLobbyData.LobbyPlayer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class RaceLobbyScreen extends Screen {
    private static final Identifier[] RACE_MAP_PREVIEWS = new Identifier[]{
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/race_map_1.png"),
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/race_map_2.png"),
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/race_map_3.png"),
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/race_map_4.png")
    };

    // GTA Online Race Lobby palette (inspired by image_c3399e.jpg)
    private static final int MAGENTA = 0xFFE03A8C;
    private static final int MAGENTA_BRIGHT = 0xFFFF4BA3;
    private static final int MAGENTA_DARK = 0xFF8C1D56;
    private static final int MAGENTA_ROW = 0x885C163B;
    private static final int PANEL_BG = 0xD00B0D14;
    private static final int PANEL_ALT = 0xB8111520;
    private static final int BORDER_SUBTLE = 0x44FFFFFF;
    private static final int DIVIDER = 0x26FFFFFF;
    private static final int TEXT_WHITE = 0xFFF8FAFC;
    private static final int TEXT_MUTED = 0xFFCBD5E1;
    private static final int TEXT_DIM = 0xFF64748B;
    private static final int TEST_BADGE = 0xFFF59E0B;
    private static final int KICK_RED = 0xFFB91C1C;
    private static final int KICK_RED_HOVER = 0xFFEF4444;
    private static final int START_GREEN = 0xFF16A34A;
    private static final int START_GREEN_HOVER = 0xFF22C55E;

    private final boolean testMode;

    private List<LobbyPlayer> lobbyPlayers = new ArrayList<>();
    private int selectedLobbyIndex = 0;
    private int selectedMapIndex = 0;
    private double lobbyScroll = 0.0;
    private double maxLobbyScroll = 0.0;

    // Invite overlay state
    private boolean inviteOpen = false;
    private List<LobbyPlayer> serverPlayers = new ArrayList<>();
    private int selectedInviteIndex = 0;
    private double inviteScroll = 0.0;
    private double maxInviteScroll = 0.0;

    // Transition animation to RaceBettingScreen
    private boolean transitioningToBetting = false;
    private float transitionAlpha = 0.0f;

    // Animation & feedback
    private long lastNanos = System.nanoTime();
    private float modelYaw = 18.0f;
    private float timeSec = 0.0f;
    private String toastMessage = null;
    private float toastTimer = 0.0f;

    // Cached layout rectangles for accurate mouse hit-testing
    private int leftX, leftY, leftW, leftH;
    private int centerX, centerY, centerW, centerH;
    private int rightX, rightY, rightW, rightH;
    private int mapX, mapY, mapW, mapH;
    private int mapPrevX, mapPrevY, mapPrevW, mapPrevH;
    private int mapNextX, mapNextY, mapNextW, mapNextH;
    private int inviteBtnX, inviteBtnY, inviteBtnW, inviteBtnH;
    private int backBtnX, backBtnY, backBtnW, backBtnH;
    private int startBtnX, startBtnY, startBtnW, startBtnH;
    private int lobbyListY, lobbyListH;
    private static final int LOBBY_ROW_H = 20;
    private static final int KICK_BTN_W = 58;
    private static final int KICK_BTN_H = 12;

    // Invite overlay cached layout
    private int modalX, modalY, modalW, modalH;
    private int modalListX, modalListY, modalListW, modalListH;
    private int modalBackX, modalBackY, modalBackW, modalBackH;
    private static final int INVITE_ROW_H = 26;

    public RaceLobbyScreen() {
        this(false);
    }

    public RaceLobbyScreen(boolean testMode) {
        super(Text.literal(testMode ? "Гонка — Лобби [ТЕСТ]" : "Гонка — Лобби"));
        this.testMode = testMode;
    }

    @Override
    protected void init() {
        super.init();
        MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
        RaceLobbyData.ensureHost(client, testMode);
        this.lobbyPlayers = RaceLobbyData.getLobbyPlayers(testMode);
        if (this.selectedLobbyIndex >= this.lobbyPlayers.size()) {
            this.selectedLobbyIndex = Math.max(0, this.lobbyPlayers.size() - 1);
        }
        computeLayout();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void computeLayout() {
        int marginX = Math.max(16, Math.min(44, this.width / 16));
        int topBannerH = 56;
        int bottomPad = 18;
        int gap = 4;

        int totalW = this.width - marginX * 2;
        int bodyY = topBannerH + 8;
        int bodyH = Math.max(150, this.height - bodyY - bottomPad);

        leftW = Math.max(128, Math.round(totalW * 0.30f));
        rightW = Math.max(118, Math.round(totalW * 0.27f));
        centerW = Math.max(148, totalW - leftW - rightW - gap * 2);

        leftX = marginX;
        leftY = bodyY;
        leftH = bodyH;

        centerX = leftX + leftW + gap;
        centerY = bodyY;
        centerH = bodyH;

        rightX = centerX + centerW + gap;
        rightY = bodyY;
        rightH = bodyH;

        // Strict 16:9 map preview inside the left column
        int pad = 8;
        mapW = leftW - pad * 2;
        mapH = Math.round(mapW * 9.0f / 16.0f);
        int maxMapH = Math.max(48, bodyH - 110);
        if (mapH > maxMapH) {
            mapH = maxMapH;
            mapW = Math.round(mapH * 16.0f / 9.0f);
        }
        mapX = leftX + (leftW - mapW) / 2;
        mapY = leftY + 24;

        // Compact < and > arrows on the left/right edges of the 16:9 map preview
        mapPrevW = 14;
        mapPrevH = 22;
        mapPrevX = mapX + 2;
        mapPrevY = mapY + (mapH - mapPrevH) / 2;

        mapNextW = 14;
        mapNextH = 22;
        mapNextX = mapX + mapW - mapNextW - 2;
        mapNextY = mapY + (mapH - mapNextH) / 2;

        // Prominent "Пригласить смартов" button directly under the 16:9 map
        inviteBtnX = leftX + pad;
        inviteBtnY = mapY + mapH + 8;
        inviteBtnW = leftW - pad * 2;
        inviteBtnH = 22;

        // Back button at bottom of left panel
        backBtnX = leftX + pad;
        backBtnW = leftW - pad * 2;
        backBtnH = 20;
        backBtnY = leftY + leftH - backBtnH - 8;

        // START button in bottom-right corner of the right column
        startBtnW = rightW - pad * 2;
        startBtnH = 22;
        startBtnX = rightX + pad;
        startBtnY = rightY + rightH - startBtnH - 8;

        lobbyListY = centerY + 18;
        lobbyListH = Math.max(20, centerH - 22);
        updateLobbyScrollBounds();

        // Invite overlay modal
        modalW = Math.min(340, Math.max(220, this.width - 60));
        modalH = Math.min(260, Math.max(150, this.height - 54));
        modalX = (this.width - modalW) / 2;
        modalY = (this.height - modalH) / 2;

        modalBackW = 68;
        modalBackH = 18;
        modalBackX = modalX + modalW - modalBackW - 10;
        modalBackY = modalY + 7;

        modalListX = modalX + 10;
        modalListY = modalY + 34;
        modalListW = modalW - 20;
        modalListH = modalH - 58;
    }

    private void updateTimers() {
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1_000_000_000.0f;
        lastNanos = now;
        if (dt < 0.0f) dt = 0.0f;
        if (dt > 0.05f) dt = 0.05f;
        timeSec += dt;
        modelYaw = (modelYaw + dt * 36.0f) % 360.0f;

        if (toastTimer > 0.0f) {
            toastTimer = Math.max(0.0f, toastTimer - dt);
            if (toastTimer <= 0.0f) {
                toastMessage = null;
            }
        }

        if (transitioningToBetting) {
            transitionAlpha = Math.min(1.0f, transitionAlpha + dt * 3.2f);
            if (transitionAlpha >= 1.0f) {
                MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
                if (client != null) {
                    client.setScreen(new RaceBettingScreen(testMode));
                }
            }
        }
    }

    private void showToast(String message) {
        this.toastMessage = message;
        this.toastTimer = 2.4f;
    }

    private void openInviteOverlay() {
        MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
        this.serverPlayers = RaceLobbyData.getServerPlayers(client, testMode);
        this.selectedInviteIndex = 0;
        this.inviteScroll = 0.0;
        updateInviteScrollBounds();
        this.inviteOpen = true;
        PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.7f);
    }

    private void closeInviteOverlay() {
        this.inviteOpen = false;
        PhoneSounds.play(PhoneSounds.PHONE_BACK, 1.0f, 0.65f);
    }

    private void updateLobbyScrollBounds() {
        int contentH = Math.max(RaceLobbyData.MAX_PLAYERS, lobbyPlayers.size()) * LOBBY_ROW_H;
        maxLobbyScroll = Math.max(0.0, contentH - lobbyListH);
        lobbyScroll = MathHelper.clamp(lobbyScroll, 0.0, maxLobbyScroll);
    }

    private void ensureLobbySelectedVisible() {
        int rowTop = selectedLobbyIndex * LOBBY_ROW_H;
        int rowBot = rowTop + LOBBY_ROW_H;
        if (rowTop < lobbyScroll) {
            lobbyScroll = rowTop;
        } else if (rowBot > lobbyScroll + lobbyListH) {
            lobbyScroll = rowBot - lobbyListH;
        }
        lobbyScroll = MathHelper.clamp(lobbyScroll, 0.0, maxLobbyScroll);
    }

    private void updateInviteScrollBounds() {
        int contentH = serverPlayers.size() * (INVITE_ROW_H + 3);
        maxInviteScroll = Math.max(0.0, contentH - modalListH);
        inviteScroll = MathHelper.clamp(inviteScroll, 0.0, maxInviteScroll);
    }

    private void ensureInviteSelectedVisible() {
        int rowTop = selectedInviteIndex * (INVITE_ROW_H + 3);
        int rowBot = rowTop + INVITE_ROW_H;
        if (rowTop < inviteScroll) {
            inviteScroll = rowTop;
        } else if (rowBot > inviteScroll + modalListH) {
            inviteScroll = rowBot - modalListH;
        }
        inviteScroll = MathHelper.clamp(inviteScroll, 0.0, maxInviteScroll);
    }

    private void sendInvite(LobbyPlayer target) {
        if (target == null) {
            return;
        }
        if (RaceLobbyData.isInvited(target.uuid(), testMode)) {
            showToast(target.name() + " уже приглашён");
            PhoneSounds.play(PhoneSounds.PHONE_NAV, 0.85f, 0.55f);
            return;
        }
        RaceLobbyData.invitePlayer(target.uuid(), testMode);
        if (testMode) {
            RaceLobbyData.addLobbyPlayer(target, true);
            this.lobbyPlayers = RaceLobbyData.getLobbyPlayers(true);
            updateLobbyScrollBounds();
            showToast(target.name() + " присоединился к лобби");
        } else {
            try {
                ClientPlayNetworking.send(new RaceNetwork.InvitePlayerPayload(target.uuid(), selectedMapIndex));
            } catch (Throwable ignored) {
            }
            showToast("Приглашение отправлено: " + target.name());
        }
        PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.1f, 0.7f);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Override without super.renderBackground / applyBlur so UI stays crisp
        context.fill(0, 0, this.width, this.height, 0xA80B0910);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        updateTimers();
        if (!testMode && RaceLobbyData.isInSyncedLobby()) {
            this.lobbyPlayers = RaceLobbyData.getLobbyPlayers(false);
            if (!RaceLobbyData.isLocalLobbyHost(this.client, false)) {
                this.selectedMapIndex = RaceLobbyData.getSyncedMapIndex();
            }
            if (this.selectedLobbyIndex >= this.lobbyPlayers.size()) {
                this.selectedLobbyIndex = Math.max(0, this.lobbyPlayers.size() - 1);
            }
        }
        computeLayout();

        // Draw dark backdrop FIRST without blur
        this.renderBackground(context, mouseX, mouseY, delta);

        // Top checkered racing banner (inspired by image_c3399e.jpg)
        renderTopBanner(context);

        // Main 3-column lobby panels
        renderLeftColumn(context, mouseX, mouseY);
        renderCenterColumn(context, mouseX, mouseY);
        renderRightColumn(context, mouseX, mouseY);

        if (toastMessage != null && !inviteOpen) {
            renderToast(context, this.width / 2, this.height - 16);
        }

        if (inviteOpen) {
            renderInviteOverlay(context, mouseX, mouseY);
        }

        if (transitionAlpha > 0.001f) {
            int alpha = Math.round(transitionAlpha * 255.0f);
            context.fill(0, 0, this.width, this.height, (alpha << 24) | 0x05070C);
        }
    }

    private void renderTopBanner(DrawContext context) {
        int bannerH = 56;
        int tile = 18;
        int cols = (this.width / tile) + 2;
        for (int r = 0; r < 4; r++) {
            for (int c = -1; c < cols; c++) {
                int x = c * tile + (r * 6);
                int y = r * (tile - 3);
                if (y >= bannerH) continue;
                boolean white = ((r + c) & 1) == 0;
                int alpha = Math.max(0, 72 - r * 18);
                int color = white ? ((alpha << 24) | 0xFFFFFF) : ((alpha << 24) | 0x181822);
                context.fill(x, y, x + tile, Math.min(bannerH, y + tile - 3), color);
            }
        }
        context.fillGradient(0, 0, this.width, bannerH, 0x55000000, 0xE60A0C12);
        context.fill(0, bannerH - 1, this.width, bannerH, MAGENTA);

        int titleX = Math.max(16, Math.min(44, this.width / 16));
        String title = "Гонка — Лобби";
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(titleX, 13, 0);
        m.scale(1.55f, 1.55f, 1.0f);
        context.drawText(this.textRenderer, title, 0, 0, TEXT_WHITE, true);
        m.pop();

        if (testMode) {
            int badgeX = titleX + Math.round(this.textRenderer.getWidth(title) * 1.55f) + 10;
            int badgeY = 14;
            int badgeW = 38;
            int badgeH = 13;
            context.fill(badgeX, badgeY, badgeX + badgeW, badgeY + badgeH, TEST_BADGE);
            drawCenteredScaledText(context, "ТЕСТ", badgeX + badgeW / 2.0f, badgeY + 3.5f, 0.72f, 0xFF111827, false);
        }

        String subtitle = testMode
                ? "Тестовый режим  •  15 игроков со скинами и автоматическим входом"
                : "Обычный режим  •  Подготовка к заезду и приглашение игроков";
        drawScaledText(context, subtitle, titleX, 34, 0.80f, TEXT_MUTED, true);
    }

    private void renderLeftColumn(DrawContext context, int mouseX, int mouseY) {
        context.fill(leftX, leftY, leftX + leftW, leftY + leftH, PANEL_BG);
        context.fill(leftX, leftY, leftX + leftW, leftY + 16, MAGENTA);
        drawCenteredScaledText(context, "ДЕЙСТВИЯ", leftX + leftW / 2.0f, leftY + 4.5f, 0.78f, TEXT_WHITE, true);

        // Real 16:9 Map Preview (circular carousel across 4 images)
        context.fill(mapX - 1, mapY - 1, mapX + mapW + 1, mapY + mapH + 1, BORDER_SUBTLE);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        Identifier currentMap = RACE_MAP_PREVIEWS[Math.floorMod(selectedMapIndex, RACE_MAP_PREVIEWS.length)];
        context.drawTexture(currentMap, mapX, mapY, mapW, mapH, 0.0f, 0.0f, 640, 360, 640, 360);

        // Subtle 16:9 corner label
        context.fill(mapX + 2, mapY + 2, mapX + 24, mapY + 11, 0x99000000);
        drawScaledText(context, "16:9", mapX + 5, mapY + 3.5f, 0.54f, TEXT_WHITE, false);

        // Map counter badge ("1 / 4") in top-right corner
        String mapCounter = (selectedMapIndex + 1) + " / " + RACE_MAP_PREVIEWS.length;
        int counterW = Math.round(this.textRenderer.getWidth(mapCounter) * 0.58f) + 8;
        context.fill(mapX + mapW - counterW - 2, mapY + 2, mapX + mapW - 2, mapY + 11, 0xBB000000);
        drawCenteredScaledText(context, mapCounter, mapX + mapW - counterW / 2.0f - 2, mapY + 3.5f, 0.58f, TEXT_WHITE, false);

        // Left (<) and Right (>) circular carousel buttons
        boolean hoverPrev = !inviteOpen && isInside(mouseX, mouseY, mapPrevX, mapPrevY, mapPrevW, mapPrevH);
        boolean hoverNext = !inviteOpen && isInside(mouseX, mouseY, mapNextX, mapNextY, mapNextW, mapNextH);
        context.fill(mapPrevX, mapPrevY, mapPrevX + mapPrevW, mapPrevY + mapPrevH, hoverPrev ? MAGENTA : 0xAA0B0D14);
        context.fill(mapNextX, mapNextY, mapNextX + mapNextW, mapNextY + mapNextH, hoverNext ? MAGENTA : 0xAA0B0D14);
        drawCenteredScaledText(context, "<", mapPrevX + mapPrevW / 2.0f, mapPrevY + 7.0f, 0.85f, TEXT_WHITE, true);
        drawCenteredScaledText(context, ">", mapNextX + mapNextW / 2.0f, mapNextY + 7.0f, 0.85f, TEXT_WHITE, true);

        // Button: "Пригласить смартов"
        boolean hoverInvite = !inviteOpen && isInside(mouseX, mouseY, inviteBtnX, inviteBtnY, inviteBtnW, inviteBtnH);
        int btnBg = hoverInvite ? MAGENTA_BRIGHT : MAGENTA;
        context.fill(inviteBtnX, inviteBtnY, inviteBtnX + inviteBtnW, inviteBtnY + inviteBtnH, btnBg);
        context.fill(inviteBtnX, inviteBtnY, inviteBtnX + inviteBtnW, inviteBtnY + 1, 0x66FFFFFF);
        drawCenteredScaledText(context, "Пригласить смартов",
                inviteBtnX + inviteBtnW / 2.0f, inviteBtnY + 7.0f, 0.78f, TEXT_WHITE, true);

        // Info rows below button
        int rowY = inviteBtnY + inviteBtnH + 8;
        int rowH = 16;
        if (rowY + rowH * 2 < backBtnY - 4) {
            drawInfoRow(context, leftX + 6, rowY, leftW - 12, rowH, "Режим", testMode ? "Тестовый" : "Обычный");
            drawInfoRow(context, leftX + 6, rowY + rowH, leftW - 12, rowH, "Приглашено",
                    String.valueOf(RaceLobbyData.getInvitedPlayers(testMode).size()));
        }

        // Bottom "Назад" button
        boolean hoverBack = !inviteOpen && isInside(mouseX, mouseY, backBtnX, backBtnY, backBtnW, backBtnH);
        context.fill(backBtnX, backBtnY, backBtnX + backBtnW, backBtnY + backBtnH, hoverBack ? 0xFF334155 : 0xFF1E2230);
        context.fill(backBtnX, backBtnY, backBtnX + backBtnW, backBtnY + 1, hoverBack ? MAGENTA_BRIGHT : BORDER_SUBTLE);
        drawCenteredScaledText(context, "‹ Назад (Esc)",
                backBtnX + backBtnW / 2.0f, backBtnY + 6.5f, 0.74f, TEXT_WHITE, true);
    }

    private void drawInfoRow(DrawContext context, int x, int y, int w, int h, String label, String value) {
        context.fill(x, y + h - 1, x + w, y + h, DIVIDER);
        drawScaledText(context, label, x + 2, y + 4.5f, 0.70f, TEXT_MUTED, false);
        int vw = Math.round(this.textRenderer.getWidth(value) * 0.70f);
        drawScaledText(context, value, x + w - vw - 2, y + 4.5f, 0.70f, TEXT_WHITE, false);
    }

    private void renderCenterColumn(DrawContext context, int mouseX, int mouseY) {
        context.fill(centerX, centerY, centerX + centerW, centerY + centerH, PANEL_BG);
        context.fill(centerX, centerY, centerX + centerW, centerY + 16, MAGENTA);

        String header = "ИГРОКИ " + lobbyPlayers.size() + " ИЗ " + RaceLobbyData.MAX_PLAYERS;
        drawCenteredScaledText(context, header, centerX + centerW / 2.0f, centerY + 4.5f, 0.78f, TEXT_WHITE, true);

        int hasScrollbar = maxLobbyScroll > 0.5 ? 5 : 0;
        int rowX = centerX + 2;
        int rowW = centerW - 4 - hasScrollbar;

        context.enableScissor(centerX, lobbyListY, centerX + centerW, lobbyListY + lobbyListH);
        int totalSlots = Math.max(RaceLobbyData.MAX_PLAYERS, lobbyPlayers.size());
        for (int i = 0; i < totalSlots; i++) {
            int rowY = lobbyListY + i * LOBBY_ROW_H - (int) Math.round(lobbyScroll);
            if (rowY + LOBBY_ROW_H < lobbyListY || rowY > lobbyListY + lobbyListH) {
                continue;
            }
            if (i < lobbyPlayers.size()) {
                LobbyPlayer p = lobbyPlayers.get(i);
                boolean selected = (i == selectedLobbyIndex);
                boolean hovered = !inviteOpen && isInside(mouseX, mouseY, rowX, Math.max(rowY, lobbyListY),
                        rowW, Math.min(rowY + LOBBY_ROW_H - 1, lobbyListY + lobbyListH) - Math.max(rowY, lobbyListY));

                int bg = selected ? MAGENTA_ROW : (hovered ? 0x663B1D34 : PANEL_ALT);
                context.fill(rowX, rowY, rowX + rowW, rowY + LOBBY_ROW_H - 1, bg);
                if (selected) {
                    context.fill(rowX, rowY, rowX + 2, rowY + LOBBY_ROW_H - 1, MAGENTA_BRIGHT);
                }

                // Player skin head
                int headSize = 13;
                int headX = rowX + 6;
                int headY = rowY + (LOBBY_ROW_H - 1 - headSize) / 2;
                PlayerSkinDrawer.draw(context, p.skinTextures().texture(), headX, headY, headSize);

                // Nickname
                drawScaledText(context, p.name(), headX + headSize + 5, rowY + 6.0f, 0.72f, TEXT_WHITE, true);

                if (p.host()) {
                    // HOST badge
                    int bw = 30;
                    int bh = 11;
                    int bx = rowX + rowW - bw - 5;
                    int by = rowY + (LOBBY_ROW_H - 1 - bh) / 2;
                    context.fill(bx, by, bx + bw, by + bh, MAGENTA);
                    drawCenteredScaledText(context, "HOST", bx + bw / 2.0f, by + 2.5f, 0.56f, TEXT_WHITE, true);
                } else if (RaceLobbyData.isLocalLobbyHost(this.client, testMode)) {
                    // Kick button: "НАХУЙ ИДИ"
                    int kx = rowX + rowW - KICK_BTN_W - 4;
                    int ky = rowY + (LOBBY_ROW_H - 1 - KICK_BTN_H) / 2;
                    boolean hoverKick = !inviteOpen && isInside(mouseX, mouseY, kx, ky, KICK_BTN_W, KICK_BTN_H);
                    context.fill(kx, ky, kx + KICK_BTN_W, ky + KICK_BTN_H, hoverKick ? KICK_RED_HOVER : KICK_RED);
                    drawCenteredScaledText(context, "НАХУЙ ИДИ", kx + KICK_BTN_W / 2.0f, ky + 3.0f, 0.52f, TEXT_WHITE, true);
                }
            } else {
                context.fill(rowX, rowY + LOBBY_ROW_H - 2, rowX + rowW, rowY + LOBBY_ROW_H - 1, DIVIDER);
            }
        }
        context.disableScissor();

        if (maxLobbyScroll > 0.5) {
            int trackX = centerX + centerW - 4;
            context.fill(trackX, lobbyListY, trackX + 2, lobbyListY + lobbyListH, 0x33FFFFFF);
            float contentH = totalSlots * LOBBY_ROW_H;
            int thumbH = Math.max(16, Math.round(lobbyListH * (lobbyListH / contentH)));
            int thumbY = lobbyListY + (int) Math.round((lobbyListH - thumbH) * (lobbyScroll / maxLobbyScroll));
            context.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, MAGENTA_BRIGHT);
        }
    }

    private void renderRightColumn(DrawContext context, int mouseX, int mouseY) {
        context.fill(rightX, rightY, rightX + rightW, rightY + rightH, PANEL_BG);
        context.fill(rightX, rightY, rightX + rightW, rightY + 16, MAGENTA);
        drawCenteredScaledText(context, "ПЕРСОНАЖ", rightX + rightW / 2.0f, rightY + 4.5f, 0.78f, TEXT_WHITE, true);

        if (!lobbyPlayers.isEmpty()) {
            LobbyPlayer selected = lobbyPlayers.get(MathHelper.clamp(selectedLobbyIndex, 0, lobbyPlayers.size() - 1));

            int nameBarY = rightY + 20;
            int nameBarH = 16;
            context.fill(rightX + 4, nameBarY, rightX + rightW - 4, nameBarY + nameBarH, MAGENTA_DARK);
            context.fill(rightX + 4, nameBarY, rightX + rightW - 4, nameBarY + 1, MAGENTA_BRIGHT);
            drawCenteredScaledText(context, selected.name(),
                    rightX + rightW / 2.0f, nameBarY + 4.5f, 0.78f, TEXT_WHITE, true);

            int areaTop = nameBarY + nameBarH + 4;
            int areaBottom = startBtnY - 12;
            int areaH = Math.max(54, areaBottom - areaTop);
            int modelCenterX = rightX + rightW / 2;
            int modelCenterY = areaTop + areaH / 2;
            float modelScale = Math.min(rightW * 0.40f, areaH * 0.44f);
            float bob = (float) Math.sin(timeSec * 2.2f) * 1.5f;

            int glowY = Math.min(areaBottom - 2, modelCenterY + Math.round(modelScale * 0.96f));
            context.fill(modelCenterX - Math.round(modelScale * 0.7f), glowY,
                    modelCenterX + Math.round(modelScale * 0.7f), glowY + 2, 0x66FF4BA3);

            // Hide 3D skin model when invite overlay is open so it never pokes through Z-buffer
            if (!inviteOpen) {
                PlayerSkinModelRenderer.render(context, selected.skinTextures(), modelCenterX, modelCenterY, modelScale, modelYaw, bob);
            }
        }

        // Prominent "СТАРТ" button in bottom-right corner (only for host)
        if (RaceLobbyData.isLocalLobbyHost(this.client, testMode)) {
            boolean hoverStart = !inviteOpen && !transitioningToBetting
                    && isInside(mouseX, mouseY, startBtnX, startBtnY, startBtnW, startBtnH);
            context.fill(startBtnX, startBtnY, startBtnX + startBtnW, startBtnY + startBtnH,
                    hoverStart ? START_GREEN_HOVER : START_GREEN);
            context.fill(startBtnX, startBtnY, startBtnX + startBtnW, startBtnY + 1, 0x66FFFFFF);
            drawCenteredScaledText(context, "СТАРТ", startBtnX + startBtnW / 2.0f, startBtnY + 7.0f, 0.90f, TEXT_WHITE, true);
        } else {
            context.fill(startBtnX, startBtnY, startBtnX + startBtnW, startBtnY + startBtnH, 0xFF1E2230);
            drawCenteredScaledText(context, "ОЖИДАНИЕ...", startBtnX + startBtnW / 2.0f, startBtnY + 7.0f, 0.72f, TEXT_MUTED, false);
        }
    }

    private void renderInviteOverlay(DrawContext context, int mouseX, int mouseY) {
        MatrixStack overlayMatrices = context.getMatrices();
        overlayMatrices.push();
        overlayMatrices.translate(0.0f, 0.0f, 200.0f);

        context.fill(0, 0, this.width, this.height, 0xCC06040A);

        context.fill(modalX - 1, modalY - 1, modalX + modalW + 1, modalY + modalH + 1, MAGENTA);
        context.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xF5110D16);

        context.fill(modalX, modalY, modalX + modalW, modalY + 28, MAGENTA_DARK);
        context.fill(modalX, modalY + 27, modalX + modalW, modalY + 28, MAGENTA_BRIGHT);
        String headerTitle = testMode ? "Пригласить смартов (ТЕСТ)" : "Пригласить смартов";
        drawScaledText(context, headerTitle, modalX + 12, modalY + 10, 0.90f, TEXT_WHITE, true);

        boolean hoverBack = isInside(mouseX, mouseY, modalBackX, modalBackY, modalBackW, modalBackH);
        context.fill(modalBackX, modalBackY, modalBackX + modalBackW, modalBackY + modalBackH,
                hoverBack ? MAGENTA_BRIGHT : 0xFF1F2433);
        drawCenteredScaledText(context, "‹ Назад",
                modalBackX + modalBackW / 2.0f, modalBackY + 5.5f, 0.72f, TEXT_WHITE, true);

        updateInviteScrollBounds();
        int hasScrollbar = maxInviteScroll > 0.5 ? 6 : 0;
        int rowW = modalListW - hasScrollbar - 2;

        context.enableScissor(modalListX, modalListY, modalListX + modalListW, modalListY + modalListH);
        if (serverPlayers.isEmpty()) {
            drawCenteredScaledText(context, "На сервере нет игроков",
                    modalListX + modalListW / 2.0f, modalListY + modalListH / 2.0f - 4, 0.80f, TEXT_MUTED, false);
        } else {
            for (int i = 0; i < serverPlayers.size(); i++) {
                LobbyPlayer p = serverPlayers.get(i);
                int rowY = modalListY + i * (INVITE_ROW_H + 3) - (int) Math.round(inviteScroll);
                if (rowY + INVITE_ROW_H < modalListY || rowY > modalListY + modalListH) {
                    continue;
                }

                boolean invited = RaceLobbyData.isInvited(p.uuid(), testMode);
                boolean selected = (i == selectedInviteIndex);
                boolean hovered = isInside(mouseX, mouseY, modalListX, Math.max(rowY, modalListY),
                        rowW, Math.min(rowY + INVITE_ROW_H, modalListY + modalListH) - Math.max(rowY, modalListY));

                int bg;
                if (invited) {
                    bg = selected ? 0xCC222530 : 0xB8141720;
                } else if (selected) {
                    bg = 0xCC6B1A45;
                } else if (hovered) {
                    bg = 0xCC3B1D34;
                } else {
                    bg = 0xCC181C28;
                }
                context.fill(modalListX, rowY, modalListX + rowW, rowY + INVITE_ROW_H, bg);
                if (selected) {
                    context.fill(modalListX, rowY, modalListX + 3, rowY + INVITE_ROW_H, invited ? TEXT_DIM : MAGENTA_BRIGHT);
                }

                int headSize = 18;
                int headX = modalListX + 7;
                int headY = rowY + (INVITE_ROW_H - headSize) / 2;
                if (invited) {
                    RenderSystem.setShaderColor(0.48f, 0.48f, 0.52f, 0.72f);
                } else {
                    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                }
                PlayerSkinDrawer.draw(context, p.skinTextures().texture(), headX, headY, headSize);
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

                int nameColor = invited ? TEXT_DIM : TEXT_WHITE;
                drawScaledText(context, p.name(), headX + headSize + 8, rowY + 9.0f, 0.82f, nameColor, !invited);

                if (invited) {
                    int bw = 62;
                    int bh = 13;
                    int bx = modalListX + rowW - bw - 6;
                    int by = rowY + (INVITE_ROW_H - bh) / 2;
                    context.fill(bx, by, bx + bw, by + bh, 0xFF282D3B);
                    drawCenteredScaledText(context, "ПРИГЛАШЁН", bx + bw / 2.0f, by + 3.5f, 0.58f, 0xFF94A3B8, false);
                } else if (selected || hovered) {
                    int bw = 62;
                    int bh = 13;
                    int bx = modalListX + rowW - bw - 6;
                    int by = rowY + (INVITE_ROW_H - bh) / 2;
                    context.fill(bx, by, bx + bw, by + bh, MAGENTA);
                    drawCenteredScaledText(context, "ПРИГЛАСИТЬ", bx + bw / 2.0f, by + 3.5f, 0.56f, TEXT_WHITE, true);
                }
            }
        }
        context.disableScissor();

        if (maxInviteScroll > 0.5) {
            int trackX = modalListX + modalListW - 4;
            context.fill(trackX, modalListY, trackX + 3, modalListY + modalListH, 0x33FFFFFF);
            float contentH = serverPlayers.size() * (INVITE_ROW_H + 3);
            int thumbH = Math.max(18, Math.round(modalListH * (modalListH / contentH)));
            int thumbY = modalListY + (int) Math.round((modalListH - thumbH) * (inviteScroll / maxInviteScroll));
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, MAGENTA_BRIGHT);
        }

        if (toastMessage != null) {
            drawCenteredScaledText(context, toastMessage, modalX + modalW / 2.0f, modalY + modalH - 14, 0.70f, MAGENTA_BRIGHT, true);
        } else {
            drawCenteredScaledText(context, "↑↓ / Колёсико — выбор   •   Enter / Клик — пригласить   •   Esc — назад",
                    modalX + modalW / 2.0f, modalY + modalH - 14, 0.62f, TEXT_MUTED, false);
        }
        overlayMatrices.pop();
    }

    private void renderToast(DrawContext context, int centerX, int y) {
        float w = this.textRenderer.getWidth(toastMessage) * 0.72f + 16;
        int x0 = Math.round(centerX - w / 2.0f);
        int x1 = Math.round(centerX + w / 2.0f);
        context.fill(x0, y - 4, x1, y + 9, 0xE6151822);
        context.fill(x0, y + 8, x1, y + 9, MAGENTA_BRIGHT);
        drawCenteredScaledText(context, toastMessage, centerX, y - 1, 0.72f, TEXT_WHITE, true);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (transitioningToBetting) {
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        if (inviteOpen) {
            if (isInside(mouseX, mouseY, modalBackX, modalBackY, modalBackW, modalBackH)) {
                closeInviteOverlay();
                return true;
            }
            if (isInside(mouseX, mouseY, modalListX, modalListY, modalListW, modalListH)) {
                double relY = mouseY - modalListY + inviteScroll;
                int index = (int) (relY / (INVITE_ROW_H + 3));
                if (index >= 0 && index < serverPlayers.size()) {
                    selectedInviteIndex = index;
                    sendInvite(serverPlayers.get(index));
                    return true;
                }
            }
            if (!isInside(mouseX, mouseY, modalX, modalY, modalW, modalH)) {
                closeInviteOverlay();
                return true;
            }
            return true;
        }

        if (isInside(mouseX, mouseY, mapPrevX, mapPrevY, mapPrevW, mapPrevH)) {
            prevMap();
            return true;
        }
        if (isInside(mouseX, mouseY, mapNextX, mapNextY, mapNextW, mapNextH)) {
            nextMap();
            return true;
        }
        if (isInside(mouseX, mouseY, inviteBtnX, inviteBtnY, inviteBtnW, inviteBtnH)) {
            openInviteOverlay();
            return true;
        }
        if (isInside(mouseX, mouseY, backBtnX, backBtnY, backBtnW, backBtnH)) {
            this.close();
            return true;
        }
        if (RaceLobbyData.isLocalLobbyHost(this.client, testMode)
                && isInside(mouseX, mouseY, startBtnX, startBtnY, startBtnW, startBtnH)) {
            PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.15f, 0.8f);
            if (!testMode) {
                try {
                    ClientPlayNetworking.send(RaceNetwork.StartBettingPayload.INSTANCE);
                } catch (Throwable ignored) {
                }
            } else {
                transitioningToBetting = true;
                transitionAlpha = 0.0f;
            }
            return true;
        }
        if (isInside(mouseX, mouseY, centerX + 2, lobbyListY, centerW - 4, lobbyListH)) {
            double relY = mouseY - lobbyListY + lobbyScroll;
            int idx = (int) (relY / LOBBY_ROW_H);
            if (idx >= 0 && idx < lobbyPlayers.size()) {
                LobbyPlayer target = lobbyPlayers.get(idx);
                int hasScrollbar = maxLobbyScroll > 0.5 ? 5 : 0;
                int rowX = centerX + 2;
                int rowW = centerW - 4 - hasScrollbar;
                int rowY = lobbyListY + idx * LOBBY_ROW_H - (int) Math.round(lobbyScroll);
                int kx = rowX + rowW - KICK_BTN_W - 4;
                int ky = rowY + (LOBBY_ROW_H - 1 - KICK_BTN_H) / 2;

                if (!target.host() && RaceLobbyData.isLocalLobbyHost(this.client, testMode)
                        && isInside(mouseX, mouseY, kx, ky, KICK_BTN_W, KICK_BTN_H)) {
                    if (!testMode) {
                        try {
                            ClientPlayNetworking.send(new RaceNetwork.KickLobbyPlayerPayload(target.uuid()));
                        } catch (Throwable ignored) {
                        }
                    }
                    RaceLobbyData.removeLobbyPlayer(target.uuid(), testMode);
                    this.lobbyPlayers = RaceLobbyData.getLobbyPlayers(testMode);
                    if (selectedLobbyIndex >= lobbyPlayers.size()) {
                        selectedLobbyIndex = Math.max(0, lobbyPlayers.size() - 1);
                    }
                    updateLobbyScrollBounds();
                    showToast(target.name() + " кикнут из лобби");
                    PhoneSounds.play(PhoneSounds.PHONE_BACK, 0.9f, 0.65f);
                    return true;
                }

                selectedLobbyIndex = idx;
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.6f);
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (inviteOpen && maxInviteScroll > 0.5) {
            inviteScroll = MathHelper.clamp(inviteScroll - verticalAmount * 18.0, 0.0, maxInviteScroll);
            return true;
        }
        if (!inviteOpen && maxLobbyScroll > 0.5 && isInside(mouseX, mouseY, centerX, lobbyListY, centerW, lobbyListH)) {
            lobbyScroll = MathHelper.clamp(lobbyScroll - verticalAmount * 18.0, 0.0, maxLobbyScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (transitioningToBetting) {
            return true;
        }
        if (inviteOpen) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                closeInviteOverlay();
                return true;
            }
            if (!serverPlayers.isEmpty()) {
                if (keyCode == GLFW.GLFW_KEY_UP) {
                    selectedInviteIndex = (selectedInviteIndex - 1 + serverPlayers.size()) % serverPlayers.size();
                    ensureInviteSelectedVisible();
                    PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.58f);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_DOWN) {
                    selectedInviteIndex = (selectedInviteIndex + 1) % serverPlayers.size();
                    ensureInviteSelectedVisible();
                    PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.58f);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    sendInvite(serverPlayers.get(selectedInviteIndex));
                    return true;
                }
            }
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            this.close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            prevMap();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            nextMap();
            return true;
        }
        if (!lobbyPlayers.isEmpty()) {
            if (keyCode == GLFW.GLFW_KEY_UP) {
                selectedLobbyIndex = (selectedLobbyIndex - 1 + lobbyPlayers.size()) % lobbyPlayers.size();
                ensureLobbySelectedVisible();
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.58f);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                selectedLobbyIndex = (selectedLobbyIndex + 1) % lobbyPlayers.size();
                ensureLobbySelectedVisible();
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.58f);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void prevMap() {
        if (!RaceLobbyData.isLocalLobbyHost(this.client, testMode)) {
            return;
        }
        int total = RACE_MAP_PREVIEWS.length;
        selectedMapIndex = (selectedMapIndex - 1 + total) % total;
        if (!testMode) {
            try {
                ClientPlayNetworking.send(new RaceNetwork.SelectMapPayload(selectedMapIndex));
            } catch (Throwable ignored) {
            }
        }
        PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.6f);
    }

    private void nextMap() {
        if (!RaceLobbyData.isLocalLobbyHost(this.client, testMode)) {
            return;
        }
        int total = RACE_MAP_PREVIEWS.length;
        selectedMapIndex = (selectedMapIndex + 1) % total;
        if (!testMode) {
            try {
                ClientPlayNetworking.send(new RaceNetwork.SelectMapPayload(selectedMapIndex));
            } catch (Throwable ignored) {
            }
        }
        PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.6f);
    }

    @Override
    public void close() {
        PhoneSounds.play(PhoneSounds.PHONE_BACK, 1.0f, 0.65f);
        super.close();
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawScaledText(DrawContext context, String text, float x, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(x, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        context.drawText(this.textRenderer, text, 0, 0, color, shadow);
        m.pop();
    }

    private void drawCenteredScaledText(DrawContext context, String text, float centerX, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(centerX, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        int tw = this.textRenderer.getWidth(text);
        context.drawText(this.textRenderer, text, -tw / 2, 0, color, shadow);
        m.pop();
    }
}
