package net.gta5phone;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

/**
 * Client-side handlers for all S2C race lobby/invite/race synchronization payloads.
 */
public final class RaceNetworkClient {
    private RaceNetworkClient() {
    }

    public static void registerClientReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(RaceNetwork.ReceiveInvitePayload.ID, (payload, ctx) ->
                ctx.client().execute(() -> {
                    RaceLobbyData.addPendingInvite(payload.hostId(), payload.hostName(), payload.mapIndex());
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.42f, 0.95f);
                    MinecraftClient client = ctx.client();
                    if (client.player != null) {
                        client.player.sendMessage(Text.literal(
                                "§dПриглашение на гонку от §f" + payload.hostName()
                                        + "§d! Откройте телефон → Гонки → Приглашение"
                        ), true);
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(RaceNetwork.SyncLobbyStatePayload.ID, (payload, ctx) ->
                ctx.client().execute(() -> {
                    MinecraftClient client = ctx.client();
                    boolean wasInLobby = RaceLobbyData.isInSyncedLobby();
                    RaceLobbyData.applyServerSync(
                            client,
                            payload.hostId(),
                            payload.mapIndex(),
                            payload.members(),
                            payload.memberNames(),
                            payload.invited(),
                            payload.helmets(),
                            payload.carColors(),
                            payload.carConfigs()
                    );
                    // Automatically open RaceLobbyScreen when a player newly joins via invite
                    if (payload.phaseOrdinal() == 0 && (!wasInLobby || !(client.currentScreen instanceof RaceLobbyScreen))) {
                        if (PhoneState.isOpen()) {
                            PhoneState.forceClose();
                        }
                        if (client.currentScreen == null || client.currentScreen instanceof RaceLobbyScreen) {
                            client.setScreen(new RaceLobbyScreen(false));
                        }
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(RaceNetwork.KickedFromLobbyPayload.ID, (payload, ctx) ->
                ctx.client().execute(() -> {
                    MinecraftClient client = ctx.client();
                    RaceLobbyData.clearSyncedLobby();
                    if (client.currentScreen instanceof RaceLobbyScreen || client.currentScreen instanceof RaceBettingScreen) {
                        client.setScreen(null);
                    }
                    PhoneSounds.play(PhoneSounds.PHONE_BACK, 0.85f, 0.85f);
                    if (client.player != null) {
                        String msg = payload.reason().isBlank() ? "Вас исключили из лобби" : payload.reason();
                        client.player.sendMessage(Text.literal("§c" + msg), true);
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(RaceNetwork.StartBettingS2CPayload.ID, (payload, ctx) ->
                ctx.client().execute(() -> {
                    MinecraftClient client = ctx.client();
                    if (PhoneState.isOpen()) {
                        PhoneState.forceClose();
                    }
                    client.setScreen(new RaceBettingScreen(false, payload.seconds()));
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.15f, 0.85f);
                }));

        ClientPlayNetworking.registerGlobalReceiver(RaceNetwork.StartRaceS2CPayload.ID, (payload, ctx) ->
                ctx.client().execute(() -> {
                    MinecraftClient client = ctx.client();
                    if (client.currentScreen instanceof RaceBettingScreen || client.currentScreen instanceof RaceLobbyScreen) {
                        client.setScreen(null);
                    }
                    RaceSessionClient.beginSyncedRaceFromServer(payload.origin(), payload.gridSlot(), payload.totalCars());
                }));

        ClientPlayNetworking.registerGlobalReceiver(RaceNetwork.RaceFinishResultPayload.ID, (payload, ctx) ->
                ctx.client().execute(() -> RaceSessionClient.onServerFinishResult(payload.place())));
    }
}
