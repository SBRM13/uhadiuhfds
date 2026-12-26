package net.gta5phone;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * All C2S and S2C CustomPayload definitions for multiplayer race lobbies,
 * invites, synchronized betting, race start, checkpoints, and finishing.
 */
public final class RaceNetwork {
    private static boolean registered = false;

    private RaceNetwork() {
    }

    private static void writeUuid(RegistryByteBuf buf, UUID id) {
        UUID safe = (id != null) ? id : new UUID(0L, 0L);
        buf.writeLong(safe.getMostSignificantBits());
        buf.writeLong(safe.getLeastSignificantBits());
    }

    private static UUID readUuid(RegistryByteBuf buf) {
        return new UUID(buf.readLong(), buf.readLong());
    }

    private static CustomPayload.Id<CustomPayload> unused() {
        return null;
    }

    public static void registerPayloads() {
        if (registered) {
            return;
        }
        registered = true;

        // C2S
        PayloadTypeRegistry.playC2S().register(InvitePlayerPayload.ID, InvitePlayerPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RespondInvitePayload.ID, RespondInvitePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(KickLobbyPlayerPayload.ID, KickLobbyPlayerPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SelectMapPayload.ID, SelectMapPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(StartBettingPayload.ID, StartBettingPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ToggleHelmetPayload.ID, ToggleHelmetPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PlaceBetPayload.ID, PlaceBetPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CheckpointReachedPayload.ID, CheckpointReachedPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(FinishRacePayload.ID, FinishRacePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(LeaveRacePayload.ID, LeaveRacePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RespawnRaceCarPayload.ID, RespawnRaceCarPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SelectCarColorPayload.ID, SelectCarColorPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SelectCarConfigPayload.ID, SelectCarConfigPayload.CODEC);

        // S2C
        PayloadTypeRegistry.playS2C().register(ReceiveInvitePayload.ID, ReceiveInvitePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SyncLobbyStatePayload.ID, SyncLobbyStatePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(KickedFromLobbyPayload.ID, KickedFromLobbyPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(StartBettingS2CPayload.ID, StartBettingS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(StartRaceS2CPayload.ID, StartRaceS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(RaceFinishResultPayload.ID, RaceFinishResultPayload.CODEC);
    }

    // ==================== C2S PAYLOADS ====================

    public record InvitePlayerPayload(UUID targetId, int mapIndex) implements CustomPayload {
        public static final Id<InvitePlayerPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_invite"));
        public static final PacketCodec<RegistryByteBuf, InvitePlayerPayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    writeUuid(buf, v.targetId());
                    buf.writeVarInt(v.mapIndex());
                },
                buf -> new InvitePlayerPayload(readUuid(buf), buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record RespondInvitePayload(UUID hostId, boolean accept) implements CustomPayload {
        public static final Id<RespondInvitePayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_invite_respond"));
        public static final PacketCodec<RegistryByteBuf, RespondInvitePayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    writeUuid(buf, v.hostId());
                    buf.writeBoolean(v.accept());
                },
                buf -> new RespondInvitePayload(readUuid(buf), buf.readBoolean())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record KickLobbyPlayerPayload(UUID targetId) implements CustomPayload {
        public static final Id<KickLobbyPlayerPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_kick"));
        public static final PacketCodec<RegistryByteBuf, KickLobbyPlayerPayload> CODEC = PacketCodec.of(
                (v, buf) -> writeUuid(buf, v.targetId()),
                buf -> new KickLobbyPlayerPayload(readUuid(buf))
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SelectMapPayload(int mapIndex) implements CustomPayload {
        public static final Id<SelectMapPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_select_map"));
        public static final PacketCodec<RegistryByteBuf, SelectMapPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeVarInt(v.mapIndex()),
                buf -> new SelectMapPayload(buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record StartBettingPayload() implements CustomPayload {
        public static final StartBettingPayload INSTANCE = new StartBettingPayload();
        public static final Id<StartBettingPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_start_betting"));
        public static final PacketCodec<RegistryByteBuf, StartBettingPayload> CODEC = PacketCodec.unit(INSTANCE);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record ToggleHelmetPayload(boolean equipped) implements CustomPayload {
        public static final Id<ToggleHelmetPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_helmet"));
        public static final PacketCodec<RegistryByteBuf, ToggleHelmetPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeBoolean(v.equipped()),
                buf -> new ToggleHelmetPayload(buf.readBoolean())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record PlaceBetPayload(UUID targetId, int amount) implements CustomPayload {
        public static final Id<PlaceBetPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_bet"));
        public static final PacketCodec<RegistryByteBuf, PlaceBetPayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    writeUuid(buf, v.targetId());
                    buf.writeVarInt(v.amount());
                },
                buf -> new PlaceBetPayload(readUuid(buf), buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record CheckpointReachedPayload(int checkpointIndex) implements CustomPayload {
        public static final Id<CheckpointReachedPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_cp"));
        public static final PacketCodec<RegistryByteBuf, CheckpointReachedPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeVarInt(v.checkpointIndex()),
                buf -> new CheckpointReachedPayload(buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record FinishRacePayload() implements CustomPayload {
        public static final FinishRacePayload INSTANCE = new FinishRacePayload();
        public static final Id<FinishRacePayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_finish"));
        public static final PacketCodec<RegistryByteBuf, FinishRacePayload> CODEC = PacketCodec.unit(INSTANCE);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record LeaveRacePayload() implements CustomPayload {
        public static final LeaveRacePayload INSTANCE = new LeaveRacePayload();
        public static final Id<LeaveRacePayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_leave"));
        public static final PacketCodec<RegistryByteBuf, LeaveRacePayload> CODEC = PacketCodec.unit(INSTANCE);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record RespawnRaceCarPayload(int checkpointIndex, boolean beginOnly) implements CustomPayload {
        public static final Id<RespawnRaceCarPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_respawn_car"));
        public static final PacketCodec<RegistryByteBuf, RespawnRaceCarPayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    buf.writeVarInt(v.checkpointIndex());
                    buf.writeBoolean(v.beginOnly());
                },
                buf -> new RespawnRaceCarPayload(buf.readVarInt(), buf.readBoolean())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SelectCarColorPayload(int colorIndex) implements CustomPayload {
        public static final Id<SelectCarColorPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_car_color"));
        public static final PacketCodec<RegistryByteBuf, SelectCarColorPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeVarInt(v.colorIndex()),
                buf -> new SelectCarColorPayload(buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SelectCarConfigPayload(int primaryColor, int secondaryColor, int emblemId) implements CustomPayload {
        public static final Id<SelectCarConfigPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_car_config"));
        public static final PacketCodec<RegistryByteBuf, SelectCarConfigPayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    buf.writeVarInt(v.primaryColor());
                    buf.writeVarInt(v.secondaryColor());
                    buf.writeVarInt(v.emblemId());
                },
                buf -> new SelectCarConfigPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    // ==================== S2C PAYLOADS ====================

    public record ReceiveInvitePayload(UUID hostId, String hostName, int mapIndex) implements CustomPayload {
        public static final Id<ReceiveInvitePayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_receive_invite"));
        public static final PacketCodec<RegistryByteBuf, ReceiveInvitePayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    writeUuid(buf, v.hostId());
                    buf.writeString(v.hostName() != null ? v.hostName() : "Host", 64);
                    buf.writeVarInt(v.mapIndex());
                },
                buf -> new ReceiveInvitePayload(readUuid(buf), buf.readString(64), buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record SyncLobbyStatePayload(
            UUID hostId,
            int mapIndex,
            int phaseOrdinal,
            List<UUID> members,
            List<String> memberNames,
            List<UUID> invited,
            Map<UUID, Boolean> helmets,
            Map<UUID, Integer> carColors,
            Map<UUID, int[]> carConfigs
    ) implements CustomPayload {
        public static final Id<SyncLobbyStatePayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_sync_lobby"));
        public static final PacketCodec<RegistryByteBuf, SyncLobbyStatePayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    writeUuid(buf, v.hostId());
                    buf.writeVarInt(v.mapIndex());
                    buf.writeVarInt(v.phaseOrdinal());

                    int mc = Math.min(v.members().size(), v.memberNames().size());
                    buf.writeVarInt(mc);
                    for (int i = 0; i < mc; i++) {
                        writeUuid(buf, v.members().get(i));
                        buf.writeString(v.memberNames().get(i) != null ? v.memberNames().get(i) : "Player", 64);
                    }

                    buf.writeVarInt(v.invited().size());
                    for (UUID id : v.invited()) {
                        writeUuid(buf, id);
                    }

                    buf.writeVarInt(v.helmets().size());
                    for (Map.Entry<UUID, Boolean> e : v.helmets().entrySet()) {
                        writeUuid(buf, e.getKey());
                        buf.writeBoolean(Boolean.TRUE.equals(e.getValue()));
                    }

                    buf.writeVarInt(v.carColors().size());
                    for (Map.Entry<UUID, Integer> e : v.carColors().entrySet()) {
                        writeUuid(buf, e.getKey());
                        buf.writeVarInt(e.getValue() != null ? e.getValue() : 0);
                    }

                    buf.writeVarInt(v.carConfigs().size());
                    for (Map.Entry<UUID, int[]> e : v.carConfigs().entrySet()) {
                        writeUuid(buf, e.getKey());
                        int[] cfg = e.getValue();
                        buf.writeVarInt(cfg != null && cfg.length > 0 ? cfg[0] : 0);
                        buf.writeVarInt(cfg != null && cfg.length > 1 ? cfg[1] : 7);
                        buf.writeVarInt(cfg != null && cfg.length > 2 ? cfg[2] : 0);
                    }
                },
                buf -> {
                    UUID hostId = readUuid(buf);
                    int mapIndex = buf.readVarInt();
                    int phaseOrdinal = buf.readVarInt();

                    int mc = buf.readVarInt();
                    List<UUID> members = new ArrayList<>(mc);
                    List<String> memberNames = new ArrayList<>(mc);
                    for (int i = 0; i < mc; i++) {
                        members.add(readUuid(buf));
                        memberNames.add(buf.readString(64));
                    }

                    int ic = buf.readVarInt();
                    List<UUID> invited = new ArrayList<>(ic);
                    for (int i = 0; i < ic; i++) {
                        invited.add(readUuid(buf));
                    }

                    int hc = buf.readVarInt();
                    Map<UUID, Boolean> helmets = new HashMap<>(hc);
                    for (int i = 0; i < hc; i++) {
                        helmets.put(readUuid(buf), buf.readBoolean());
                    }

                    int cc = buf.readVarInt();
                    Map<UUID, Integer> carColors = new HashMap<>(cc);
                    for (int i = 0; i < cc; i++) {
                        carColors.put(readUuid(buf), buf.readVarInt());
                    }

                    int cfgc = buf.readVarInt();
                    Map<UUID, int[]> carConfigs = new HashMap<>(cfgc);
                    for (int i = 0; i < cfgc; i++) {
                        carConfigs.put(readUuid(buf), new int[]{buf.readVarInt(), buf.readVarInt(), buf.readVarInt()});
                    }

                    return new SyncLobbyStatePayload(hostId, mapIndex, phaseOrdinal, members, memberNames, invited, helmets, carColors, carConfigs);
                }
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record KickedFromLobbyPayload(String reason) implements CustomPayload {
        public static final Id<KickedFromLobbyPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_kicked"));
        public static final PacketCodec<RegistryByteBuf, KickedFromLobbyPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeString(v.reason() != null ? v.reason() : "", 128),
                buf -> new KickedFromLobbyPayload(buf.readString(128))
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record StartBettingS2CPayload(int seconds) implements CustomPayload {
        public static final Id<StartBettingS2CPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_start_betting_s2c"));
        public static final PacketCodec<RegistryByteBuf, StartBettingS2CPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeVarInt(v.seconds()),
                buf -> new StartBettingS2CPayload(buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record StartRaceS2CPayload(BlockPos origin, int gridSlot, int totalCars) implements CustomPayload {
        public static final Id<StartRaceS2CPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_start_s2c"));
        public static final PacketCodec<RegistryByteBuf, StartRaceS2CPayload> CODEC = PacketCodec.of(
                (v, buf) -> {
                    buf.writeBlockPos(v.origin() != null ? v.origin() : BlockPos.ORIGIN);
                    buf.writeVarInt(v.gridSlot());
                    buf.writeVarInt(v.totalCars());
                },
                buf -> new StartRaceS2CPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record RaceFinishResultPayload(int place) implements CustomPayload {
        public static final Id<RaceFinishResultPayload> ID = new Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "race_finish_result"));
        public static final PacketCodec<RegistryByteBuf, RaceFinishResultPayload> CODEC = PacketCodec.of(
                (v, buf) -> buf.writeVarInt(v.place()),
                buf -> new RaceFinishResultPayload(buf.readVarInt())
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }
}
