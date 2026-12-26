package net.gta5phone;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

public final class PhoneState {
    public enum RaceMenuStep {
        MAIN,
        MODE,
        INVITES
    }

    private static boolean open = false;
    private static float slideProgress = 0.0f;

    private static int selectedIndex = 0;
    private static PhoneApp activeApp = null;
    private static PhoneApp renderedApp = null;
    private static float appOpenProgress = 0.0f;

    // Race app sub-menu state
    private static RaceMenuStep raceMenuStep = RaceMenuStep.MAIN;
    private static int raceSubIndex = 0;

    // Brief status toast inside phone
    private static String phoneToast = null;
    private static float phoneToastTimer = 0.0f;

    private static final float[] iconScales = new float[]{1.10f, 1.0f, 1.0f, 1.0f};
    private static long lastNanos = System.nanoTime();
    private static float timeSeconds = 0.0f;

    private PhoneState() {
    }

    public static void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    public static void open() {
        if (!open) {
            open = true;
            lastNanos = System.nanoTime();
            PhoneSounds.play(PhoneSounds.PHONE_OPEN, 1.0f, 0.75f);
        }
    }

    public static void close() {
        if (open) {
            open = false;
            lastNanos = System.nanoTime();
            PhoneSounds.play(PhoneSounds.PHONE_CLOSE, 1.0f, 0.70f);
        }
    }

    public static void forceClose() {
        open = false;
        slideProgress = 0.0f;
        activeApp = null;
        renderedApp = null;
        appOpenProgress = 0.0f;
        raceMenuStep = RaceMenuStep.MAIN;
        raceSubIndex = 0;
        phoneToast = null;
        phoneToastTimer = 0.0f;
    }

    public static void navigate(int delta) {
        if (!open) {
            return;
        }
        if (activeApp == null) {
            PhoneApp[] apps = PhoneApp.values();
            int next = (selectedIndex + delta) % apps.length;
            if (next < 0) {
                next += apps.length;
            }
            if (next != selectedIndex) {
                selectedIndex = next;
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.60f);
            }
        } else if (activeApp == PhoneApp.RACES) {
            if (RaceSessionClient.isRaceActive()) {
                return; // Only 1 button ("Выйти из гонки")
            }
            int count = (raceMenuStep == RaceMenuStep.INVITES)
                    ? Math.max(1, RaceLobbyData.getPendingInvites().size())
                    : 2;
            int next = (raceSubIndex + delta) % count;
            if (next < 0) {
                next += count;
            }
            if (next != raceSubIndex) {
                raceSubIndex = next;
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.60f);
            }
        }
    }

    public static void select() {
        if (!open) {
            return;
        }
        if (activeApp == null) {
            PhoneApp[] apps = PhoneApp.values();
            PhoneApp picked = apps[selectedIndex];
            if (picked == PhoneApp.MUSIC) {
                MinecraftClient client = MinecraftClient.getInstance();
                PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.70f);
                if (client != null) {
                    client.setScreen(new MusicPhoneScreen());
                }
                return;
            }
            if (picked == PhoneApp.SUMMON_CAR) {
                PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.08f, 0.72f);
                try {
                    ClientPlayNetworking.send(SpawnCarPayload.INSTANCE);
                } catch (Throwable ignored) {
                }
                close();
                return;
            }
            activeApp = picked;
            renderedApp = activeApp;
            raceMenuStep = RaceMenuStep.MAIN;
            raceSubIndex = 0;
            phoneToast = null;
            phoneToastTimer = 0.0f;
            PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.70f);
            return;
        }

        if (activeApp == PhoneApp.RACES) {
            if (RaceSessionClient.isRaceActive()) {
                MinecraftClient client = MinecraftClient.getInstance();
                RaceSessionClient.exitRace(client);
                PhoneSounds.play(PhoneSounds.PHONE_BACK, 1.0f, 0.65f);
                close();
                return;
            }
            if (raceMenuStep == RaceMenuStep.MAIN) {
                if (raceSubIndex == 0) {
                    // "Собрать лобби" -> show mode selection
                    raceMenuStep = RaceMenuStep.MODE;
                    raceSubIndex = 0;
                    phoneToast = null;
                    phoneToastTimer = 0.0f;
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.70f);
                } else {
                    // "Приглашение" -> open incoming invites list
                    raceMenuStep = RaceMenuStep.INVITES;
                    raceSubIndex = 0;
                    phoneToast = null;
                    phoneToastTimer = 0.0f;
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.70f);
                }
            } else if (raceMenuStep == RaceMenuStep.INVITES) {
                var invites = RaceLobbyData.getPendingInvites();
                if (!invites.isEmpty()) {
                    var inv = invites.get(Math.floorMod(raceSubIndex, invites.size()));
                    RaceLobbyData.removePendingInvite(inv.hostId());
                    try {
                        ClientPlayNetworking.send(new RaceNetwork.RespondInvitePayload(inv.hostId(), true));
                    } catch (Throwable ignored) {
                    }
                    showToast("Входим в лобби " + inv.hostName() + "...");
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.1f, 0.75f);
                } else {
                    showToast("Нет активных приглашений");
                    PhoneSounds.play(PhoneSounds.PHONE_NAV, 0.9f, 0.55f);
                }
            } else {
                boolean testMode = (raceSubIndex == 0);
                openLobby(testMode);
            }
        }
    }

    private static void openLobby(boolean testMode) {
        MinecraftClient client = MinecraftClient.getInstance();
        PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.05f, 0.75f);
        open = false;
        activeApp = null;
        raceMenuStep = RaceMenuStep.MAIN;
        raceSubIndex = 0;
        phoneToast = null;
        phoneToastTimer = 0.0f;
        if (client != null) {
            RaceLobbyData.ensureHost(client, testMode);
            client.setScreen(new RaceLobbyScreen(testMode));
        }
    }

    public static void deletePressed() {
        if (!open || activeApp != PhoneApp.RACES || raceMenuStep != RaceMenuStep.INVITES) {
            return;
        }
        var invites = RaceLobbyData.getPendingInvites();
        if (!invites.isEmpty()) {
            var inv = invites.get(Math.floorMod(raceSubIndex, invites.size()));
            RaceLobbyData.removePendingInvite(inv.hostId());
            try {
                ClientPlayNetworking.send(new RaceNetwork.RespondInvitePayload(inv.hostId(), false));
            } catch (Throwable ignored) {
            }
            if (raceSubIndex >= RaceLobbyData.getPendingInvites().size()) {
                raceSubIndex = Math.max(0, RaceLobbyData.getPendingInvites().size() - 1);
            }
            showToast("Отклонено: " + inv.hostName());
            PhoneSounds.play(PhoneSounds.PHONE_BACK, 0.9f, 0.6f);
        }
    }

    public static void returnHomeFromMusic() {
        open = true;
        activeApp = null;
        renderedApp = null;
        appOpenProgress = 0.0f;
        lastNanos = System.nanoTime();
    }

    public static void back() {
        if (!open) {
            return;
        }
        if (activeApp == PhoneApp.RACES && (raceMenuStep == RaceMenuStep.MODE || raceMenuStep == RaceMenuStep.INVITES)) {
            raceMenuStep = RaceMenuStep.MAIN;
            raceSubIndex = 0;
            phoneToast = null;
            phoneToastTimer = 0.0f;
            PhoneSounds.play(PhoneSounds.PHONE_BACK, 1.0f, 0.65f);
            return;
        }
        if (activeApp != null) {
            activeApp = null;
            raceMenuStep = RaceMenuStep.MAIN;
            raceSubIndex = 0;
            phoneToast = null;
            phoneToastTimer = 0.0f;
            PhoneSounds.play(PhoneSounds.PHONE_BACK, 1.0f, 0.65f);
        } else {
            close();
        }
    }

    public static void showToast(String message) {
        phoneToast = message;
        phoneToastTimer = 2.0f;
    }

    public static void update() {
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1_000_000_000.0f;
        lastNanos = now;
        if (dt < 0.0f) {
            dt = 0.0f;
        } else if (dt > 0.05f) {
            dt = 0.05f;
        }
        timeSeconds += dt;

        float slideSpeed = open ? 4.4f : 5.2f;
        slideProgress = approach(slideProgress, open ? 1.0f : 0.0f, dt * slideSpeed);

        float appTarget = (activeApp != null) ? 1.0f : 0.0f;
        appOpenProgress = approach(appOpenProgress, appTarget, dt * 5.2f);
        if (activeApp == null && appOpenProgress <= 0.001f) {
            renderedApp = null;
        }

        for (int i = 0; i < iconScales.length; i++) {
            float targetScale = (i == selectedIndex) ? 1.12f : 0.96f;
            iconScales[i] = lerp(iconScales[i], targetScale, Math.min(1.0f, dt * 14.0f));
        }

        if (phoneToastTimer > 0.0f) {
            phoneToastTimer = Math.max(0.0f, phoneToastTimer - dt);
            if (phoneToastTimer <= 0.0f) {
                phoneToast = null;
            }
        }

        if (!open && slideProgress <= 0.001f) {
            activeApp = null;
            renderedApp = null;
            appOpenProgress = 0.0f;
            raceMenuStep = RaceMenuStep.MAIN;
            raceSubIndex = 0;
        }
    }

    public static boolean isOpen() {
        return open;
    }

    public static boolean shouldRender() {
        return open || slideProgress > 0.002f;
    }

    public static float getSlideEased() {
        return open ? easeOutBack(slideProgress) : easeInOutCubic(slideProgress);
    }

    public static float getSlideRaw() {
        return slideProgress;
    }

    public static int getSelectedIndex() {
        return selectedIndex;
    }

    public static PhoneApp getActiveApp() {
        return activeApp;
    }

    public static PhoneApp getRenderedApp() {
        return renderedApp;
    }

    public static RaceMenuStep getRaceMenuStep() {
        return raceMenuStep;
    }

    public static int getRaceSubIndex() {
        return raceSubIndex;
    }

    public static String getPhoneToast() {
        return phoneToast;
    }

    public static float getAppOpenEased() {
        return easeOutCubic(appOpenProgress);
    }

    public static float getIconScale(int index) {
        if (index < 0 || index >= iconScales.length) {
            return 1.0f;
        }
        return iconScales[index];
    }

    public static float getTimeSeconds() {
        return timeSeconds;
    }

    private static float approach(float current, float target, float step) {
        if (current < target) {
            return Math.min(target, current + step);
        }
        return Math.max(target, current - step);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float easeOutCubic(float t) {
        float x = clamp01(t);
        float inv = 1.0f - x;
        return 1.0f - inv * inv * inv;
    }

    public static float easeInOutCubic(float t) {
        float x = clamp01(t);
        return x < 0.5f
                ? 4.0f * x * x * x
                : 1.0f - (float) Math.pow(-2.0f * x + 2.0f, 3) / 2.0f;
    }

    public static float easeOutBack(float t) {
        float x = clamp01(t);
        float c1 = 1.15f;
        float c3 = c1 + 1.0f;
        return 1.0f + c3 * (float) Math.pow(x - 1.0f, 3) + c1 * (float) Math.pow(x - 1.0f, 2);
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
