package net.gta5phone;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * C2S payload sent when the player selects "Вызов машины" in the phone.
 * Works in both singleplayer and multiplayer.
 */
public record SpawnCarPayload() implements CustomPayload {
    public static final SpawnCarPayload INSTANCE = new SpawnCarPayload();
    public static final CustomPayload.Id<SpawnCarPayload> ID =
            new CustomPayload.Id<>(Identifier.of(Gta5PhoneMod.MOD_ID, "spawn_car"));
    public static final PacketCodec<RegistryByteBuf, SpawnCarPayload> CODEC =
            PacketCodec.unit(INSTANCE);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
