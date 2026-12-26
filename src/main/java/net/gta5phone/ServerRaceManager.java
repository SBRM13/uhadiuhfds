package net.gta5phone;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative server-side manager for multiplayer race lobbies, invites,
 * synchronized betting countdown, shared race start, and per-player finish placement.
 */
public final class ServerRaceManager {
    public enum Phase {
        LOBBY,
        BETTING,
        RACING
    }

    public static final class LobbySession {
        public final UUID hostId;
        public final List<UUID> members = new ArrayList<>();
        public final Set<UUID> invited = new LinkedHashSet<>();
        public final Map<UUID, Boolean> helmets = new HashMap<>();
        public final Map<UUID, Integer> carColors = new HashMap<>();
        public final Map<UUID, RaceTrackManager.CarConfig> carConfigs = new HashMap<>();
        public final Map<UUID, Map<UUID, Integer>> bets = new HashMap<>();
        public final List<UUID> finishers = new ArrayList<>();
        public final Map<UUID, Integer> lastCheckpoint = new HashMap<>();
        public final Map<UUID, Entity> playerCars = new HashMap<>();
        public int mapIndex = 0;
        public Phase phase = Phase.LOBBY;
        public int bettingTicksLeft = 0;

        LobbySession(UUID hostId) {
            this.hostId = hostId;
            this.members.add(hostId);
            this.helmets.put(hostId, true);
        }
    }

    private static final Map<UUID, LobbySession> LOBBIES_BY_HOST = new HashMap<>();
    private static final Map<UUID, UUID> PLAYER_TO_HOST = new HashMap<>();

    private ServerRaceManager() {
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.InvitePlayerPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleInvite(ctx.server(), ctx.player(), payload.targetId(), payload.mapIndex())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.RespondInvitePayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleRespondInvite(ctx.server(), ctx.player(), payload.hostId(), payload.accept())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.KickLobbyPlayerPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleKick(ctx.server(), ctx.player(), payload.targetId())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.SelectMapPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleSelectMap(ctx.server(), ctx.player(), payload.mapIndex())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.StartBettingPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleStartBetting(ctx.server(), ctx.player())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.ToggleHelmetPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleToggleHelmet(ctx.server(), ctx.player(), payload.equipped())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.SelectCarColorPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleSelectCarColor(ctx.server(), ctx.player(), payload.colorIndex())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.SelectCarConfigPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleSelectCarConfig(ctx.server(), ctx.player(), payload.primaryColor(), payload.secondaryColor(), payload.emblemId())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.PlaceBetPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handlePlaceBet(ctx.server(), ctx.player(), payload.targetId(), payload.amount())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.CheckpointReachedPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleCheckpoint(ctx.player(), payload.checkpointIndex())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.FinishRacePayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleFinish(ctx.server(), ctx.player())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.LeaveRacePayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> handleLeaveRace(ctx.server(), ctx.player())));

        ServerPlayNetworking.registerGlobalReceiver(RaceNetwork.RespawnRaceCarPayload.ID, (payload, ctx) ->
                ctx.server().execute(() -> {
                    ServerPlayerEntity sp = ctx.player();
                    if (payload.beginOnly()) {
                        RaceTrackManager.beginRespawnOnServer(sp);
                    } else {
                        RaceTrackManager.respawnPlayerAtCheckpoint(sp.getServerWorld(), sp, payload.checkpointIndex());
                    }
                }));
    }

    private static LobbySession getOrCreateHostLobby(ServerPlayerEntity host) {
        UUID existingHost = PLAYER_TO_HOST.get(host.getUuid());
        if (existingHost != null) {
            LobbySession s = LOBBIES_BY_HOST.get(existingHost);
            if (s != null && s.hostId.equals(host.getUuid())) {
                return s;
            }
        }
        LobbySession created = new LobbySession(host.getUuid());
        LOBBIES_BY_HOST.put(host.getUuid(), created);
        PLAYER_TO_HOST.put(host.getUuid(), host.getUuid());
        return created;
    }

    public static boolean isInActiveRace(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        LobbySession s = getPlayerLobby(playerId);
        return s != null && s.phase == Phase.RACING;
    }

    private static void handleSelectCarColor(MinecraftServer server, ServerPlayerEntity player, int colorIndex) {
        if (player == null) {
            return;
        }
        RaceTrackManager.CarConfig prev = RaceTrackManager.getPlayerCarConfig(player.getUuid());
        handleSelectCarConfig(server, player, colorIndex, prev.secondaryColor(), prev.emblemId());
    }

    private static void handleSelectCarConfig(MinecraftServer server, ServerPlayerEntity player, int primaryColor, int secondaryColor, int emblemId) {
        if (player == null) {
            return;
        }
        RaceTrackManager.CarConfig cfg = new RaceTrackManager.CarConfig(primaryColor, secondaryColor, emblemId).normalized();
        RaceTrackManager.setPlayerCarConfig(player.getUuid(), cfg.primaryColor(), cfg.secondaryColor(), cfg.emblemId());
        LobbySession session = getPlayerLobby(player.getUuid());
        if (session != null) {
            session.carColors.put(player.getUuid(), cfg.primaryColor());
            session.carConfigs.put(player.getUuid(), cfg);
            broadcastLobbyState(server, session);
        }
    }

    private static LobbySession getPlayerLobby(UUID playerId) {
        UUID hostId = PLAYER_TO_HOST.get(playerId);
        if (hostId == null) {
            return null;
        }
        return LOBBIES_BY_HOST.get(hostId);
    }

    private static void handleInvite(MinecraftServer server, ServerPlayerEntity host, UUID targetId, int mapIndex) {
        if (host == null || targetId == null || targetId.equals(host.getUuid())) {
            return;
        }
        LobbySession session = getOrCreateHostLobby(host);
        session.mapIndex = Math.floorMod(mapIndex, 4);
        if (session.phase != Phase.LOBBY) {
            return;
        }
        session.invited.add(targetId);

        ServerPlayerEntity target = server.getPlayerManager().getPlayer(targetId);
        if (target != null) {
            ServerPlayNetworking.send(target, new RaceNetwork.ReceiveInvitePayload(
                    host.getUuid(),
                    host.getName().getString(),
                    session.mapIndex
            ));
        }
        broadcastLobbyState(server, session);
    }

    private static void handleRespondInvite(MinecraftServer server, ServerPlayerEntity responder, UUID hostId, boolean accept) {
        if (responder == null || hostId == null) {
            return;
        }
        LobbySession session = LOBBIES_BY_HOST.get(hostId);
        if (session == null) {
            responder.sendMessage(Text.literal("§cЛобби больше не существует"), true);
            return;
        }
        if (!accept) {
            session.invited.remove(responder.getUuid());
            broadcastLobbyState(server, session);
            return;
        }
        if (session.phase != Phase.LOBBY) {
            responder.sendMessage(Text.literal("§cГонка уже началась"), true);
            return;
        }
        if (session.members.size() >= RaceLobbyData.MAX_PLAYERS) {
            responder.sendMessage(Text.literal("§cЛобби заполнено"), true);
            return;
        }

        // Remove responder from any previous lobby
        LobbySession old = getPlayerLobby(responder.getUuid());
        if (old != null && old != session) {
            removePlayerFromLobby(server, old, responder.getUuid());
        }

        UUID rid = responder.getUuid();
        if (!session.members.contains(rid)) {
            session.members.add(rid);
        }
        session.helmets.putIfAbsent(rid, true);
        PLAYER_TO_HOST.put(rid, session.hostId);
        broadcastLobbyState(server, session);
    }

    private static void handleKick(MinecraftServer server, ServerPlayerEntity host, UUID targetId) {
        if (host == null || targetId == null || targetId.equals(host.getUuid())) {
            return;
        }
        LobbySession session = getPlayerLobby(host.getUuid());
        if (session == null || !session.hostId.equals(host.getUuid())) {
            return;
        }
        session.members.remove(targetId);
        session.invited.remove(targetId);
        session.helmets.remove(targetId);
        session.bets.remove(targetId);
        PLAYER_TO_HOST.remove(targetId);

        ServerPlayerEntity kicked = server.getPlayerManager().getPlayer(targetId);
        if (kicked != null) {
            ServerPlayNetworking.send(kicked, new RaceNetwork.KickedFromLobbyPayload("Вас исключили из лобби"));
        }
        broadcastLobbyState(server, session);
    }

    private static void handleSelectMap(MinecraftServer server, ServerPlayerEntity host, int mapIndex) {
        if (host == null) {
            return;
        }
        LobbySession session = getOrCreateHostLobby(host);
        if (!session.hostId.equals(host.getUuid())) {
            return;
        }
        session.mapIndex = Math.floorMod(mapIndex, 4);
        broadcastLobbyState(server, session);
    }

    private static void handleStartBetting(MinecraftServer server, ServerPlayerEntity host) {
        if (host == null) {
            return;
        }
        LobbySession session = getOrCreateHostLobby(host);
        if (!session.hostId.equals(host.getUuid()) || session.phase != Phase.LOBBY) {
            return;
        }
        session.phase = Phase.BETTING;
        session.bettingTicksLeft = 30 * 20;
        session.finishers.clear();
        session.lastCheckpoint.clear();

        // Save pre-race positions & teleport ALL lobby members to the real beach
        for (UUID uid : new ArrayList<>(session.members)) {
            ServerPlayerEntity member = server.getPlayerManager().getPlayer(uid);
            if (member != null) {
                RaceTrackManager.ensureBeachAndPositionPlayer(server, member);
            }
        }
        broadcastLobbyState(server, session);
        for (UUID uid : new ArrayList<>(session.members)) {
            ServerPlayerEntity member = server.getPlayerManager().getPlayer(uid);
            if (member != null) {
                ServerPlayNetworking.send(member, new RaceNetwork.StartBettingS2CPayload(30));
            }
        }
    }

    private static void handleToggleHelmet(MinecraftServer server, ServerPlayerEntity player, boolean equipped) {
        if (player == null) {
            return;
        }
        LobbySession session = getPlayerLobby(player.getUuid());
        if (session == null) {
            return;
        }
        session.helmets.put(player.getUuid(), equipped);
        broadcastLobbyState(server, session);
    }

    private static void handlePlaceBet(MinecraftServer server, ServerPlayerEntity player, UUID targetId, int amount) {
        if (player == null || targetId == null) {
            return;
        }
        LobbySession session = getPlayerLobby(player.getUuid());
        if (session == null) {
            return;
        }
        session.bets.computeIfAbsent(player.getUuid(), k -> new HashMap<>())
                .put(targetId, Math.max(0, Math.min(100000, amount)));
    }

    private static void handleCheckpoint(ServerPlayerEntity player, int cpIdx) {
        if (player == null) {
            return;
        }
        LobbySession session = getPlayerLobby(player.getUuid());
        if (session == null) {
            return;
        }
        session.lastCheckpoint.put(player.getUuid(), cpIdx);
    }

    private static void handleFinish(MinecraftServer server, ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        LobbySession session = getPlayerLobby(player.getUuid());
        if (session == null) {
            ServerPlayNetworking.send(player, new RaceNetwork.RaceFinishResultPayload(1));
            return;
        }
        UUID uid = player.getUuid();
        if (!session.finishers.contains(uid)) {
            session.finishers.add(uid);
        }
        int place = session.finishers.indexOf(uid) + 1;
        ServerPlayNetworking.send(player, new RaceNetwork.RaceFinishResultPayload(Math.max(1, place)));
    }

    private static void handleLeaveRace(MinecraftServer server, ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        UUID uid = player.getUuid();
        LobbySession session = getPlayerLobby(uid);

        // Discard ONLY this player's car and return them to their pre-race position
        if (session != null) {
            Entity car = session.playerCars.remove(uid);
            if (car != null && !car.isRemoved()) {
                car.removeAllPassengers();
                car.discard();
            }
            RaceTrackManager.returnSinglePlayerToPreRace(player);
            removePlayerFromLobby(server, session, uid);
        } else {
            RaceTrackManager.finishAndExitRace(player);
        }
    }

    private static void removePlayerFromLobby(MinecraftServer server, LobbySession session, UUID playerId) {
        session.members.remove(playerId);
        session.invited.remove(playerId);
        session.helmets.remove(playerId);
        session.bets.remove(playerId);
        PLAYER_TO_HOST.remove(playerId);

        if (session.members.isEmpty()) {
            // Everyone left — clean up lobby and remaining track entities
            for (Entity car : session.playerCars.values()) {
                if (car != null && !car.isRemoved()) {
                    car.removeAllPassengers();
                    car.discard();
                }
            }
            session.playerCars.clear();
            LOBBIES_BY_HOST.remove(session.hostId);
            RaceTrackManager.clearAllIfEmpty();
        } else {
            broadcastLobbyState(server, session);
        }
    }

    private static void startSharedRace(MinecraftServer server, LobbySession session) {
        ServerPlayerEntity host = server.getPlayerManager().getPlayer(session.hostId);
        if (host == null && !session.members.isEmpty()) {
            host = server.getPlayerManager().getPlayer(session.members.get(0));
        }
        if (host == null) {
            LOBBIES_BY_HOST.remove(session.hostId);
            return;
        }

        ServerWorld world = host.getServerWorld();
        RaceTrackManager.ensureTrackBuiltOnce(world, host);
        BlockPos origin = RaceTrackManager.getArenaOrigin();
        List<RaceTrackManager.GridSlot> slots = RaceTrackManager.getGridSlots();

        session.phase = Phase.RACING;
        session.playerCars.clear();
        int totalCars = Math.max(1, session.members.size());

        for (int i = 0; i < session.members.size(); i++) {
            UUID uid = session.members.get(i);
            ServerPlayerEntity member = server.getPlayerManager().getPlayer(uid);
            if (member == null) {
                continue;
            }
            RaceTrackManager.savePreRacePositionIfAbsent(member);
            RaceTrackManager.GridSlot slot = slots.get(Math.floorMod(i, slots.size()));
            RaceTrackManager.CarConfig defaultCfg = new RaceTrackManager.CarConfig(
                    Math.floorMod(10 + i * 3, RaceTrackManager.CAR_COLORS.length),
                    7,
                    0
            );
            RaceTrackManager.CarConfig chosenCfg = session.carConfigs.getOrDefault(uid, defaultCfg);
            Entity car = RaceTrackManager.spawnAndTrackCar(world, uid, slot.x(), slot.y(), slot.z(), slot.yaw(), chosenCfg);
            if (car != null) {
                session.playerCars.put(uid, car);
            }
            member.teleport(world, slot.x(), slot.y(), slot.z(), slot.yaw(), 0.0f);
            member.setVelocity(Vec3d.ZERO);
            member.velocityModified = true;
            if (car != null) {
                member.startRiding(car, true);
            }
            ServerPlayNetworking.send(member, new RaceNetwork.StartRaceS2CPayload(origin, i, totalCars));
        }
        RaceTrackManager.spawnCreepersForRace(world);
        broadcastLobbyState(server, session);
    }

    public static void tickServer(MinecraftServer server) {
        for (LobbySession session : new ArrayList<>(LOBBIES_BY_HOST.values())) {
            if (session.phase == Phase.BETTING) {
                session.bettingTicksLeft--;
                if (session.bettingTicksLeft <= 0) {
                    startSharedRace(server, session);
                }
            }
        }
        RaceTrackManager.tickServer(server);
    }

    private static void broadcastLobbyState(MinecraftServer server, LobbySession session) {
        List<UUID> memberIds = new ArrayList<>();
        List<String> memberNames = new ArrayList<>();
        for (UUID uid : session.members) {
            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uid);
            if (sp != null) {
                memberIds.add(uid);
                memberNames.add(sp.getName().getString());
            }
        }
        Map<UUID, int[]> syncedConfigs = new HashMap<>();
        for (Map.Entry<UUID, RaceTrackManager.CarConfig> e : session.carConfigs.entrySet()) {
            RaceTrackManager.CarConfig c = e.getValue().normalized();
            syncedConfigs.put(e.getKey(), new int[]{c.primaryColor(), c.secondaryColor(), c.emblemId()});
        }
        RaceNetwork.SyncLobbyStatePayload payload = new RaceNetwork.SyncLobbyStatePayload(
                session.hostId,
                session.mapIndex,
                session.phase.ordinal(),
                memberIds,
                memberNames,
                new ArrayList<>(session.invited),
                new HashMap<>(session.helmets),
                new HashMap<>(session.carColors),
                syncedConfigs
        );
        for (UUID uid : session.members) {
            ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uid);
            if (sp != null) {
                ServerPlayNetworking.send(sp, payload);
            }
        }
    }
}
