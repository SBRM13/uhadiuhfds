package net.gta5phone;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/**
 * Persists whether the race track and beach betting scene have already been generated
 * in this world so blocks are built only once and reused across all subsequent races.
 */
public class RaceArenaState extends PersistentState {
    private static final String STATE_KEY = "gta5phone_race_arena";

    public static final Type<RaceArenaState> TYPE = new Type<>(
            RaceArenaState::new,
            RaceArenaState::fromNbt,
            null
    );

    public boolean trackBuilt = false;
    public BlockPos trackOrigin = null;
    public boolean beachBuilt = false;
    public BlockPos beachOrigin = null;

    public RaceArenaState() {
    }

    public static RaceArenaState get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, STATE_KEY);
    }

    public static RaceArenaState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        RaceArenaState state = new RaceArenaState();
        state.trackBuilt = nbt.getBoolean("trackBuilt");
        if (nbt.contains("trackOriginX")) {
            state.trackOrigin = new BlockPos(
                    nbt.getInt("trackOriginX"),
                    nbt.getInt("trackOriginY"),
                    nbt.getInt("trackOriginZ")
            );
        }
        state.beachBuilt = nbt.getBoolean("beachBuilt");
        if (nbt.contains("beachOriginX")) {
            state.beachOrigin = new BlockPos(
                    nbt.getInt("beachOriginX"),
                    nbt.getInt("beachOriginY"),
                    nbt.getInt("beachOriginZ")
            );
        }
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putBoolean("trackBuilt", trackBuilt);
        if (trackOrigin != null) {
            nbt.putInt("trackOriginX", trackOrigin.getX());
            nbt.putInt("trackOriginY", trackOrigin.getY());
            nbt.putInt("trackOriginZ", trackOrigin.getZ());
        }
        nbt.putBoolean("beachBuilt", beachBuilt);
        if (beachOrigin != null) {
            nbt.putInt("beachOriginX", beachOrigin.getX());
            nbt.putInt("beachOriginY", beachOrigin.getY());
            nbt.putInt("beachOriginZ", beachOrigin.getZ());
        }
        return nbt;
    }
}
