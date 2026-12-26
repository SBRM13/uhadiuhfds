package net.gta5phone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import java.lang.reflect.Method;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Optional;
import java.util.UUID;

/**
 * Generates and protects:
 * - A 3x-scaled replica of the race track shown in image_f1517c.jpg
 * - A real Minecraft beach scene nearby for the pre-race betting screen
 * Also spawns all lobby cars (up to 16) in distinct vibrant colors without
 * requiring any external car mod JAR at compile time.
 */
public final class RaceTrackManager {
    public record Checkpoint(double x, double y, double z, float yawToNext) {
        public Vec3d pos() {
            return new Vec3d(x, y, z);
        }
    }

    public record GridSlot(double x, double y, double z, float yaw) {
    }

    public record PreRacePos(double x, double y, double z, float yaw, float pitch) {
    }

    public record CarConfig(int primaryColor, int secondaryColor, int emblemId) {
        public CarConfig normalized() {
            int p = Math.floorMod(primaryColor, CAR_COLORS.length);
            int s = Math.floorMod(secondaryColor, CAR_COLORS.length);
            int e = Math.floorMod(emblemId, EMBLEM_NAMES.length);
            return new CarConfig(p, s, e);
        }
    }

    // Track bounds (relative to origin) at 3x scale (~192 x 168 blocks)
    public static final int MIN_X = -96;
    public static final int MAX_X = 96;
    public static final int MIN_Z = -84;
    public static final int MAX_Z = 84;
    private static final int WALL_HEIGHT = 3;
    private static final double ROAD_HALF_W = 9.0;

    // Track centerline waypoints (loop clockwise starting at right straight heading north -Z)
    public static final double[][] CENTERLINE = new double[][]{
            { 68,  34}, // start grid straight (south)
            { 68, -28}, // start/finish -> north straight
            { 48, -62}, // sweeping top-right corner
            {-18, -64}, // top straight
            {-66, -54}, // top-left corner
            {-68,  34}, // left straight (white braking stripes)
            {-50,  56}, // bottom-left hairpin
            {-12,  14}, // middle S-bend apex (up-right)
            {  8,   8}, // middle crest
            { 32,  52}, // bottom-right hairpin entry
            { 56,  60}, // bottom-right hairpin exit
            { 68,  46}  // back to start straight
    };

    private static final BlockState[] WALL_COLORS = new BlockState[]{
            Blocks.BLUE_CONCRETE.getDefaultState(),
            Blocks.RED_CONCRETE.getDefaultState(),
            Blocks.YELLOW_CONCRETE.getDefaultState(),
            Blocks.GREEN_CONCRETE.getDefaultState()
    };

    // EXACT 64-color palette extracted from pico/Palette.class (Benefactor-Panto-3.5.0-mc1.21.1.jar)
    // Note: Benefactor-Panto stores colorId = 17 + index (17..80 == Palette.MAX) inside packed PantoPaint int.
    public static final int PANTO_COLOR_OFFSET = 17;

    public static final String[] CAR_COLOR_NAMES = new String[]{
            "Чёрный", "Графит", "Чёрная сталь", "Тёмная сталь",
            "Серебро полуночи", "Серебро", "Алюминий", "Ледяной белый",
            "Морозный белый", "Кремовый", "Красный", "Красный Торино",
            "Формула", "Пламя", "Гранат", "Закат",
            "Каберне", "Карамель", "Винный", "Лава",
            "Рассвет", "Апельсин", "Ярко-оранжевый", "Жёлтый",
            "Гоночный жёлтый", "Лимонный", "Лайм", "Кислотный зелёный",
            "Ярко-зелёный", "Гоночный зелёный", "Тёмно-зелёный", "Морская зелень",
            "Оливковый", "Бензиновый", "Сёрф", "Бриллиантовый",
            "Небесный", "Гавань", "Маринер", "Ультрасиний",
            "Гоночный синий", "Саксонский", "Тёмно-синий", "Галактика",
            "Полуночный синий", "Спинакер", "Шафтер", "Ночная фиалка",
            "Ярко-фиолетовый", "Фуксия", "Горячий розовый", "Лососевый",
            "Бронза", "Матовое золото", "Чистое золото", "Песочный",
            "Белёный дуб", "Бук", "Соломенный", "Сиена",
            "Седельная кожа", "Клён", "Бизон", "Шоколад"
    };

    public static final int[] CAR_COLORS = new int[]{
            0x0D1116, 0x1C1D21, 0x32383D, 0x454B4F,
            0x697187, 0x999DA0, 0xC2C4C6, 0xF0F0F0,
            0xFFFFF6, 0xF7EDD5, 0xC00E1A, 0xDA1918,
            0xB6111B, 0xA51E23, 0x71121A, 0x8A1414,
            0x391D24, 0xD90E25, 0x5E0B15, 0xFF3E1D,
            0xEC6A30, 0xF78616, 0xFF6600, 0xFFC91F,
            0xF6DC00, 0xEDEA2C, 0x9C9F1E, 0x6BD423,
            0x155C2D, 0x122E2B, 0x132428, 0x31423F,
            0x58594E, 0x1B6770, 0x76AFBE, 0xD6E7F1,
            0x6EA3C6, 0x345E72, 0x3A85B8, 0x0B9CF1,
            0x2354A1, 0x47578F, 0x233155, 0x222E46,
            0x0A0C17, 0x282862, 0x2F2D52, 0x0C0D18,
            0x621276, 0xB21C62, 0xF21F99, 0xFDD6CD,
            0x916532, 0x7F6A48, 0xD8AF54, 0xAC9975,
            0xE0D6B8, 0xB5A079, 0xB0A375, 0xA94744,
            0x845C35, 0x653F23, 0x503218, 0x221918
    };

    // EXACT 16 crew emblems extracted from pico/Garage.EMBLEMS (Benefactor-Panto-3.5.0-mc1.21.1.jar)
    public static final String[] EMBLEM_NAMES = new String[]{
            "Без эмблемы",
            "Смартики",
            "I <3 VICE CITY",
            "Дебил",
            "Polixez",
            "Аура",
            "8",
            "Завалите ему",
            "Чипо",
            "Настоящий босс",
            "Херобрин",
            "Шина сделал завоз",
            "RESPECTOS",
            "Дребе",
            "Снеговик",
            "Ход гения"
    };

    public static final String[] EMBLEM_SYMBOLS = new String[]{
            "", "S", "♥", "!", "P", "✦", "8", "Z", "C", "♛", "H", "Ш", "R", "D", "☃", "G"
    };

    public static final int[] EMBLEM_COLORS = new int[]{
            0x000000,
            0xF97316,
            0xEC4899,
            0xEF4444,
            0x38BDF8,
            0xA855F7,
            0xF8FAFC,
            0xF59E0B,
            0x22C55E,
            0xFACC15,
            0x06B6D4,
            0x84CC16,
            0xEAB308,
            0xFB7185,
            0xE2E8F0,
            0x6366F1
    };

    /**
     * Exact bit-packing matching pico.Paint.set(packed, slot, colorId):
     *   colorId = 17 + paletteIndex (range 17..80 == Palette.MAX)
     *   slot 0 (primary):   low 5 bits at shift 0, high 2 bits at shift 10
     *   slot 1 (secondary): low 5 bits at shift 5, high 2 bits at shift 12
     */
    public static int packPantoPaint(int primaryPaletteIdx, int secondaryPaletteIdx) {
        int p = PANTO_COLOR_OFFSET + Math.floorMod(primaryPaletteIdx, CAR_COLORS.length);
        int s = PANTO_COLOR_OFFSET + Math.floorMod(secondaryPaletteIdx, CAR_COLORS.length);
        int packed = 0;
        packed |= (p & 31);
        packed |= ((p >>> 5) & 3) << 10;
        packed |= (s & 31) << 5;
        packed |= ((s >>> 5) & 3) << 12;
        return packed;
    }

    private static volatile BlockPos arenaOrigin = null;
    private static volatile BlockPos beachOrigin = null;
    private static volatile boolean arenaBuilt = false;
    private static volatile boolean beachBuilt = false;
    private static volatile List<Checkpoint> checkpoints = List.of();
    private static volatile List<GridSlot> gridSlots = List.of();

    private static volatile boolean raceActiveOnServer = false;
    private static volatile long serverStartTick = 0L;
    private static final Map<UUID, Integer> PLAYER_COLOR_INDEX = new HashMap<>();
    private static final Map<UUID, CarConfig> PLAYER_CAR_CONFIG = new HashMap<>();
    private static final List<Entity> SPAWNED_CARS = new ArrayList<>();
    private static final List<Entity> SPAWNED_CREEPERS = new ArrayList<>();
    private static final Map<UUID, PreRacePos> PRE_RACE_POS = new HashMap<>();
    private static final Set<UUID> ALLOW_DISMOUNT = ConcurrentHashMap.newKeySet();

    public static boolean isDismountAllowed(UUID uuid) {
        return uuid != null && ALLOW_DISMOUNT.contains(uuid);
    }

    public static void setDismountAllowed(UUID uuid, boolean allowed) {
        if (uuid == null) {
            return;
        }
        if (allowed) {
            ALLOW_DISMOUNT.add(uuid);
        } else {
            ALLOW_DISMOUNT.remove(uuid);
        }
    }

    public static void setPlayerColorIndex(UUID uuid, int colorIndex) {
        if (uuid != null) {
            int clamped = Math.floorMod(colorIndex, CAR_COLORS.length);
            PLAYER_COLOR_INDEX.put(uuid, clamped);
            CarConfig prev = PLAYER_CAR_CONFIG.getOrDefault(uuid, new CarConfig(clamped, 7, 0));
            PLAYER_CAR_CONFIG.put(uuid, new CarConfig(clamped, prev.secondaryColor(), prev.emblemId()));
        }
    }

    public static int getPlayerColorIndex(UUID uuid) {
        return PLAYER_COLOR_INDEX.getOrDefault(uuid, 0);
    }

    public static void setPlayerCarConfig(UUID uuid, int primaryColor, int secondaryColor, int emblemId) {
        if (uuid != null) {
            CarConfig cfg = new CarConfig(primaryColor, secondaryColor, emblemId).normalized();
            PLAYER_CAR_CONFIG.put(uuid, cfg);
            PLAYER_COLOR_INDEX.put(uuid, cfg.primaryColor());
        }
    }

    public static CarConfig getPlayerCarConfig(UUID uuid) {
        if (uuid != null && PLAYER_CAR_CONFIG.containsKey(uuid)) {
            return PLAYER_CAR_CONFIG.get(uuid).normalized();
        }
        int p = PLAYER_COLOR_INDEX.getOrDefault(uuid, 0);
        return new CarConfig(p, 7, 0).normalized();
    }

    private RaceTrackManager() {
    }

    public static boolean isProtected(BlockPos pos) {
        BlockPos origin = arenaOrigin;
        if (origin != null && pos != null) {
            int dx = pos.getX() - origin.getX();
            int dz = pos.getZ() - origin.getZ();
            int dy = pos.getY() - origin.getY();
            if (dx >= MIN_X - 4 && dx <= MAX_X + 4
                    && dz >= MIN_Z - 4 && dz <= MAX_Z + 4
                    && dy >= -3 && dy <= WALL_HEIGHT + 10) {
                return true;
            }
        }
        return false;
    }

    public static BlockPos getArenaOrigin() {
        return arenaOrigin;
    }

    public static void ensureClientTrackReady(BlockPos origin) {
        if (origin == null) {
            return;
        }
        arenaOrigin = origin;
        int oy = origin.getY();
        List<Checkpoint> cps = new ArrayList<>();
        // 10 regular checkpoints + 11th FINISH checkpoint at the checkered start/finish line
        double[][] cpCoords = new double[][]{
                { 68, -22}, // 1
                { 56, -56}, // 2
                { 18, -64}, // 3
                {-26, -64}, // 4
                {-66, -46}, // 5
                {-68,  18}, // 6
                {-46,  54}, // 7
                {-10,  16}, // 8
                { 22,  36}, // 9
                { 56,  54}, // 10
                { 68,  -2}  // 11 = FINISH
        };
        for (int i = 0; i < cpCoords.length; i++) {
            double[] cur = cpCoords[i];
            double[] nxt = cpCoords[(i + 1) % cpCoords.length];
            float yaw = computeYaw(cur[0], cur[1], nxt[0], nxt[1]);
            cps.add(new Checkpoint(origin.getX() + cur[0], oy + 1.0, origin.getZ() + cur[1], yaw));
        }
        checkpoints = cps;

        List<GridSlot> slots = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            int row = i / 2;
            int col = i % 2;
            double sx = origin.getX() + (col == 0 ? 63.5 : 72.5);
            double sz = origin.getZ() + 8.0 + row * 6.0 + (col == 1 ? 1.5 : 0.0);
            slots.add(new GridSlot(sx, oy + 1.0, sz, 180.0f));
        }
        gridSlots = slots;
    }

    public static List<Checkpoint> getCheckpoints() {
        return checkpoints;
    }

    public static List<GridSlot> getGridSlots() {
        return gridSlots;
    }

    public static boolean isRaceActive() {
        return raceActiveOnServer;
    }

    /**
     * Builds a real Minecraft sandy beach + turquoise ocean + palm trees nearby
     * and teleports the local player to face the ocean so RaceBettingScreen has a live 3D background.
     */
    public static void savePreRacePositionIfAbsent(ServerPlayerEntity player) {
        if (player != null && !PRE_RACE_POS.containsKey(player.getUuid())) {
            PRE_RACE_POS.put(player.getUuid(), new PreRacePos(
                    player.getX(), player.getY(), player.getZ(),
                    player.getYaw(), player.getPitch()
            ));
        }
    }

    public static void ensureBeachAndPositionPlayer(MinecraftServer server, ServerPlayerEntity player) {
        if (server == null || player == null) {
            return;
        }
        savePreRacePositionIfAbsent(player);
        ServerWorld world = player.getServerWorld();
        RaceArenaState state = RaceArenaState.get(world);
        if (state.trackOrigin != null) {
            arenaOrigin = state.trackOrigin;
        } else if (arenaOrigin == null) {
            int oy = Math.max(world.getBottomY() + 18, Math.min(world.getTopY() - 28, player.getBlockY() + 24));
            arenaOrigin = new BlockPos(player.getBlockX(), oy, player.getBlockZ());
            state.trackOrigin = arenaOrigin;
            state.markDirty();
        }
        if (state.beachBuilt && state.beachOrigin != null && !world.getBlockState(state.beachOrigin).isAir()) {
            beachOrigin = state.beachOrigin;
            beachBuilt = true;
        } else {
            beachOrigin = arenaOrigin.add(0, 0, MAX_Z + 46);
            buildBeachScene(world, beachOrigin);
            state.beachOrigin = beachOrigin;
            state.beachBuilt = true;
            state.markDirty();
        }
        // Clear sky daytime lighting for the beach screen
        world.setTimeOfDay(6000L);
        player.teleport(world, beachOrigin.getX() + 0.5, beachOrigin.getY() + 2.0, beachOrigin.getZ() - 10.5, 0.0f, 5.0f);
    }

    public static void buildBeachScene(ServerWorld world, BlockPos origin) {
        int oy = origin.getY();
        BlockPos.Mutable m = new BlockPos.Mutable();
        BlockState sand = Blocks.SAND.getDefaultState();
        BlockState sandstone = Blocks.SANDSTONE.getDefaultState();
        BlockState water = Blocks.WATER.getDefaultState();
        BlockState air = Blocks.AIR.getDefaultState();

        for (int dx = -34; dx <= 34; dx++) {
            for (int dz = -18; dz <= 28; dz++) {
                int wx = origin.getX() + dx;
                int wz = origin.getZ() + dz;

                // Clear air above beach
                for (int h = 1; h <= 14; h++) {
                    m.set(wx, oy + h, wz);
                    world.setBlockState(m, air, Block.NOTIFY_LISTENERS);
                }

                // Gentle curved shoreline
                double shoreZ = 2.0 + Math.sin(dx * 0.14) * 2.5;
                if (dz < shoreZ) {
                    m.set(wx, oy - 1, wz);
                    world.setBlockState(m, sandstone, Block.NOTIFY_LISTENERS);
                    m.set(wx, oy, wz);
                    world.setBlockState(m, sand, Block.NOTIFY_LISTENERS);
                } else {
                    m.set(wx, oy - 2, wz);
                    world.setBlockState(m, sand, Block.NOTIFY_LISTENERS);
                    m.set(wx, oy - 1, wz);
                    world.setBlockState(m, water, Block.NOTIFY_LISTENERS);
                    m.set(wx, oy, wz);
                    world.setBlockState(m, water, Block.NOTIFY_LISTENERS);
                }
            }
        }

        // Add natural Minecraft palm trees along the beach edges
        buildPalmTree(world, origin.add(-18, 1, -2), 7);
        buildPalmTree(world, origin.add(-11, 1, -5), 6);
        buildPalmTree(world, origin.add(15, 1, -1), 8);
        buildPalmTree(world, origin.add(22, 1, -4), 6);

        beachBuilt = true;
    }

    private static void buildPalmTree(ServerWorld world, BlockPos base, int height) {
        BlockState log = Blocks.JUNGLE_LOG.getDefaultState();
        BlockState leaves = Blocks.JUNGLE_LEAVES.getDefaultState();
        BlockPos top = base;
        for (int i = 0; i < height; i++) {
            int ox = (i >= 3) ? (base.getX() < (beachOrigin != null ? beachOrigin.getX() : 0) ? 1 : -1) : 0;
            top = base.add(ox, i, 0);
            world.setBlockState(top, log, Block.NOTIFY_LISTENERS);
        }
        // Star-like palm canopy
        int[][] dirs = new int[][]{
                {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        world.setBlockState(top.up(), leaves, Block.NOTIFY_LISTENERS);
        for (int[] d : dirs) {
            for (int r = 1; r <= 3; r++) {
                int drop = (r == 3) ? -1 : 0;
                world.setBlockState(top.add(d[0] * r, drop, d[1] * r), leaves, Block.NOTIFY_LISTENERS);
            }
        }
    }

    public static void ensureTrackAndStart(MinecraftServer server, ServerPlayerEntity host, int lobbyCount) {
        if (server == null || host == null) {
            return;
        }
        savePreRacePositionIfAbsent(host);
        ServerWorld world = host.getServerWorld();
        ensureTrackBuiltOnce(world, host);

        // Clean up any leftover cars and creepers from a previous race start
        discardSpawnedCars();
        discardSpawnedCreepers();

        int count = Math.max(1, Math.min(16, lobbyCount));
        PLAYER_COLOR_INDEX.putIfAbsent(host.getUuid(), 0);

        // Spawn ALL lobby cars (host in slot 0 + remaining cars on 2-per-row staggered grid)
        for (int i = 0; i < count; i++) {
            GridSlot slot = gridSlots.get(Math.floorMod(i, gridSlots.size()));
            CarConfig cfg = (i == 0) ? getPlayerCarConfig(host.getUuid()) : new CarConfig((10 + i * 3) % CAR_COLORS.length, 7, i % EMBLEM_NAMES.length);
            Entity car = spawnRaceCar(world, slot.x(), slot.y(), slot.z(), slot.yaw(), cfg);
            if (car != null) {
                SPAWNED_CARS.add(car);
            }
            if (i == 0) {
                host.teleport(world, slot.x(), slot.y(), slot.z(), slot.yaw(), 0.0f);
                host.setVelocity(Vec3d.ZERO);
                host.velocityModified = true;
                if (car != null) {
                    host.startRiding(car, true);
                }
            }
        }

        // Spawn 2 persistent creepers near checkpoint #3 slightly to the sides of the road
        spawnTrackCreepers(world);

        raceActiveOnServer = true;
        serverStartTick = server.getTicks();
    }

    private static void discardSpawnedCars() {
        for (Entity e : SPAWNED_CARS) {
            if (e != null && !e.isRemoved()) {
                e.discard();
            }
        }
        SPAWNED_CARS.clear();
    }

    private static void discardSpawnedCreepers() {
        for (Entity e : SPAWNED_CREEPERS) {
            if (e != null && !e.isRemoved()) {
                e.discard();
            }
        }
        SPAWNED_CREEPERS.clear();
    }

    private static void spawnTrackCreepers(ServerWorld world) {
        if (checkpoints.isEmpty()) {
            return;
        }
        // Checkpoint index 2 (#3, 1-indexed) on the top straight/turn
        int cpIdx = Math.min(2, checkpoints.size() - 1);
        Checkpoint cp = checkpoints.get(cpIdx);
        double rad = Math.toRadians(cp.yawToNext());
        // Perpendicular vector across the road so creepers sit near the left and right edges
        double perpX = Math.cos(rad);
        double perpZ = Math.sin(rad);
        double[] offsets = new double[]{-5.2, 5.2};

        for (double off : offsets) {
            CreeperEntity creeper = EntityType.CREEPER.create(world);
            if (creeper != null) {
                double cx = cp.x() + perpX * off;
                double cz = cp.z() + perpZ * off;
                creeper.refreshPositionAndAngles(cx, cp.y(), cz, cp.yawToNext() + 180.0f, 0.0f);
                creeper.setPersistent();
                world.spawnEntity(creeper);
                SPAWNED_CREEPERS.add(creeper);
            }
        }
    }

    public static void buildTrack(ServerWorld world, BlockPos origin) {
        arenaOrigin = origin;
        int oy = origin.getY();
        BlockPos.Mutable m = new BlockPos.Mutable();

        BlockState yellow = Blocks.YELLOW_CONCRETE.getDefaultState();
        BlockState gray = Blocks.GRAY_CONCRETE.getDefaultState();
        BlockState grass = Blocks.GREEN_CONCRETE.getDefaultState();
        BlockState white = Blocks.WHITE_CONCRETE.getDefaultState();
        BlockState black = Blocks.BLACK_CONCRETE.getDefaultState();
        BlockState red = Blocks.RED_CONCRETE.getDefaultState();
        BlockState air = Blocks.AIR.getDefaultState();

        for (int dx = MIN_X; dx <= MAX_X; dx++) {
            for (int dz = MIN_Z; dz <= MAX_Z; dz++) {
                if (!isInsideArenaFootprint(dx, dz)) {
                    continue;
                }
                int wx = origin.getX() + dx;
                int wz = origin.getZ() + dz;

                boolean outerBorder = isOuterBorder(dx, dz);
                double roadDist = distanceToCenterline(dx, dz);
                boolean onRoad = roadDist <= ROAD_HALF_W;
                boolean innerGrass = isInsideGrassIsland(dx, dz);

                BlockState floor;
                if (onRoad) {
                    if (dx >= 59 && dx <= 77 && dz >= -4 && dz <= -1) {
                        floor = (((dx + dz) & 1) == 0) ? white : black;
                    } else if (dx >= 59 && dx <= 77 && dz >= 4 && dz <= 44 && ((dz / 3) % 2 == 0)) {
                        floor = white;
                    } else if (dx >= -77 && dx <= -59 && dz >= -30 && dz <= 18 && ((dz / 3) % 2 == 0)) {
                        floor = white;
                    } else {
                        floor = gray;
                    }
                } else if (roadDist <= ROAD_HALF_W + 1.8 && isCurbZone(dx, dz)) {
                    floor = (((dx + dz) / 2) % 2 == 0) ? red : white;
                } else if (innerGrass) {
                    floor = grass;
                } else {
                    floor = yellow;
                }

                m.set(wx, oy, wz);
                world.setBlockState(m, floor, Block.NOTIFY_LISTENERS);
                for (int h = 1; h <= WALL_HEIGHT + 2; h++) {
                    m.set(wx, oy + h, wz);
                    world.setBlockState(m, air, Block.NOTIFY_LISTENERS);
                }

                if (outerBorder || isGrassIslandBorder(dx, dz)) {
                    int stripeIdx = Math.floorMod((dx + dz) / 3, WALL_COLORS.length);
                    BlockState wall = WALL_COLORS[stripeIdx];
                    for (int h = 1; h <= WALL_HEIGHT; h++) {
                        m.set(wx, oy + h, wz);
                        world.setBlockState(m, wall, Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }

        ensureClientTrackReady(origin);
        arenaBuilt = true;
    }

    public static Entity spawnRaceCar(ServerWorld world, double x, double y, double z, float yaw, int colorIndex) {
        return spawnRaceCar(world, x, y, z, yaw, new CarConfig(colorIndex, 7, 0));
    }

    public static Entity spawnRaceCar(ServerWorld world, double x, double y, double z, float yaw, CarConfig config) {
        CarConfig safeCfg = (config != null ? config : new CarConfig(10, 7, 0)).normalized();
        String[] candidates = new String[]{"benefactor:panto", "pico:duo"};
        for (String idStr : candidates) {
            Optional<EntityType<?>> opt = Registries.ENTITY_TYPE.getOrEmpty(Identifier.of(idStr));
            if (opt.isPresent()) {
                Entity car = opt.get().create(world);
                if (car != null) {
                    car.refreshPositionAndAngles(x, y, z, yaw, 0.0f);
                    applyCarConfigSafely(car, safeCfg);
                    world.spawnEntity(car);
                    return car;
                }
            }
        }
        return null;
    }

    public static void applyCarConfigSafely(Entity car, CarConfig config) {
        if (car == null) {
            return;
        }
        CarConfig cfg = (config != null ? config : new CarConfig(10, 7, 0)).normalized();
        int packedPaint = packPantoPaint(cfg.primaryColor(), cfg.secondaryColor());
        int emblemId = Math.max(0, Math.min(15, cfg.emblemId()));

        // EXACT NBT keys read by pico.Pico.readCustomDataFromNbt (method_5749) in Benefactor-Panto-3.5.0:
        //   "PantoPaint"  -> int packed by pico.Paint.set(0, 0, 17+primary) | set(..., 1, 17+secondary)
        //   "PantoEmblem" -> int 0..15 (0 = "Без эмблемы", 1..15 = Garage.EMBLEMS)
        // Setting via readNbt invokes dataTracker.set(PAINT, ...) & dataTracker.set(EMBLEM, ...),
        // which automatically synchronizes to ALL clients on the server!
        try {
            NbtCompound nbt = new NbtCompound();
            car.writeNbt(nbt);
            nbt.putInt("PantoPaint", packedPaint);
            nbt.putInt("PantoEmblem", emblemId);
            car.readNbt(nbt);
        } catch (Throwable ignored) {
            // Safe fallback if entity is not a Panto
        }

        // Also update DataTracker directly via exact static fields pico.Pico.PAINT / EMBLEM if present
        // (useful on client-side preview entities where readNbt might skip some fields)
        try {
            Class<?> cls = car.getClass();
            if (cls.getName().equals("pico.Pico")) {
                java.lang.reflect.Field fPaint = cls.getDeclaredField("PAINT");
                java.lang.reflect.Field fEmblem = cls.getDeclaredField("EMBLEM");
                fPaint.setAccessible(true);
                fEmblem.setAccessible(true);
                @SuppressWarnings("unchecked")
                net.minecraft.entity.data.TrackedData<Integer> paintKey =
                        (net.minecraft.entity.data.TrackedData<Integer>) fPaint.get(null);
                @SuppressWarnings("unchecked")
                net.minecraft.entity.data.TrackedData<Integer> emblemKey =
                        (net.minecraft.entity.data.TrackedData<Integer>) fEmblem.get(null);
                if (paintKey != null) {
                    car.getDataTracker().set(paintKey, packedPaint);
                }
                if (emblemKey != null) {
                    car.getDataTracker().set(emblemKey, emblemId);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isCarWrecked(Entity car) {
        if (car == null || car.isRemoved()) {
            return false;
        }
        Identifier id = Registries.ENTITY_TYPE.getId(car.getType());
        String s = id.toString();
        if (!s.equals("benefactor:panto") && !s.equals("pico:duo")) {
            return false;
        }
        // Check reflection methods safely without compile-time dependency on car mod JAR
        for (String methodName : new String[]{"isWrecked", "getWrecked", "isDestroyed"}) {
            try {
                Method m = car.getClass().getMethod(methodName);
                Object res = m.invoke(car);
                if (res instanceof Boolean b && b) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        // Check common NBT flags
        try {
            NbtCompound nbt = new NbtCompound();
            car.writeNbt(nbt);
            for (String key : new String[]{"PantoWrecked", "Wrecked", "wrecked", "Destroyed", "destroyed"}) {
                if (nbt.contains(key)) {
                    if (nbt.getBoolean(key) || nbt.getInt(key) != 0) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void beginRespawnOnServer(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        Entity oldCar = player.getVehicle();
        if (oldCar != null) {
            setDismountAllowed(player.getUuid(), true);
            try {
                player.dismountVehicle();
            } finally {
                setDismountAllowed(player.getUuid(), false);
            }
            SPAWNED_CARS.remove(oldCar);
            oldCar.discard();
        }
        // Also discard any wrecked car right next to the player (if already ejected on explosion)
        ServerWorld world = player.getServerWorld();
        Box box = player.getBoundingBox().expand(5.0);
        for (Entity e : world.getOtherEntities(player, box)) {
            if (isCarWrecked(e)) {
                e.removeAllPassengers();
                SPAWNED_CARS.remove(e);
                e.discard();
            }
        }
        player.setVelocity(Vec3d.ZERO);
        player.velocityModified = true;
    }

    public static void ensureTrackBuiltOnce(ServerWorld world, ServerPlayerEntity host) {
        RaceArenaState state = RaceArenaState.get(world);
        if (state.trackBuilt && state.trackOrigin != null && !world.getBlockState(state.trackOrigin).isAir()) {
            arenaOrigin = state.trackOrigin;
            ensureClientTrackReady(arenaOrigin);
            arenaBuilt = true;
        } else {
            if (state.trackOrigin != null) {
                arenaOrigin = state.trackOrigin;
            } else if (arenaOrigin == null) {
                int oy = Math.max(world.getBottomY() + 18, Math.min(world.getTopY() - 28, host.getBlockY() + 24));
                arenaOrigin = new BlockPos(host.getBlockX(), oy, host.getBlockZ());
            }
            buildTrack(world, arenaOrigin);
            state.trackOrigin = arenaOrigin;
            state.trackBuilt = true;
            state.markDirty();
        }
        raceActiveOnServer = true;
    }

    public static Entity spawnAndTrackCar(ServerWorld world, UUID ownerId, double x, double y, double z, float yaw, int colorIndex) {
        CarConfig prev = getPlayerCarConfig(ownerId);
        return spawnAndTrackCar(world, ownerId, x, y, z, yaw, new CarConfig(colorIndex, prev.secondaryColor(), prev.emblemId()));
    }

    public static Entity spawnAndTrackCar(ServerWorld world, UUID ownerId, double x, double y, double z, float yaw, CarConfig config) {
        CarConfig safeCfg = (config != null ? config : new CarConfig(10, 7, 0)).normalized();
        PLAYER_CAR_CONFIG.put(ownerId, safeCfg);
        PLAYER_COLOR_INDEX.put(ownerId, safeCfg.primaryColor());
        Entity car = spawnRaceCar(world, x, y, z, yaw, safeCfg);
        if (car != null) {
            SPAWNED_CARS.add(car);
        }
        return car;
    }

    public static void spawnCreepersForRace(ServerWorld world) {
        discardSpawnedCreepers();
        spawnTrackCreepers(world);
    }

    public static void returnSinglePlayerToPreRace(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        Entity oldCar = player.getVehicle();
        if (oldCar != null) {
            setDismountAllowed(player.getUuid(), true);
            try {
                player.dismountVehicle();
            } finally {
                setDismountAllowed(player.getUuid(), false);
            }
            SPAWNED_CARS.remove(oldCar);
            oldCar.discard();
        }
        PreRacePos prev = PRE_RACE_POS.remove(player.getUuid());
        if (prev != null) {
            player.teleport(player.getServerWorld(), prev.x(), prev.y(), prev.z(), prev.yaw(), prev.pitch());
        }
        player.setVelocity(Vec3d.ZERO);
        player.velocityModified = true;
    }

    public static void clearAllIfEmpty() {
        discardSpawnedCars();
        discardSpawnedCreepers();
        raceActiveOnServer = false;
    }

    public static void finishAndExitRace(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        Entity oldCar = player.getVehicle();
        if (oldCar != null) {
            setDismountAllowed(player.getUuid(), true);
            try {
                player.dismountVehicle();
            } finally {
                setDismountAllowed(player.getUuid(), false);
            }
            SPAWNED_CARS.remove(oldCar);
            oldCar.discard();
        }
        discardSpawnedCars();
        discardSpawnedCreepers();

        PreRacePos prev = PRE_RACE_POS.remove(player.getUuid());
        ServerWorld world = player.getServerWorld();
        if (prev != null) {
            player.teleport(world, prev.x(), prev.y(), prev.z(), prev.yaw(), prev.pitch());
        }
        player.setVelocity(Vec3d.ZERO);
        player.velocityModified = true;
        raceActiveOnServer = false;
    }

    public static void respawnPlayerAtCheckpoint(ServerWorld world, ServerPlayerEntity player, int checkpointIndex) {
        if (checkpoints.isEmpty() || player == null) {
            return;
        }
        // Ensure any old vehicle is discarded before spawning the new one
        Entity oldCar = player.getVehicle();
        if (oldCar != null) {
            setDismountAllowed(player.getUuid(), true);
            try {
                player.dismountVehicle();
            } finally {
                setDismountAllowed(player.getUuid(), false);
            }
            SPAWNED_CARS.remove(oldCar);
            oldCar.discard();
        }

        int idx = Math.floorMod(checkpointIndex, checkpoints.size());
        Checkpoint cp = checkpoints.get(idx);
        player.teleport(world, cp.x(), cp.y(), cp.z(), cp.yawToNext(), 0.0f);
        player.setVelocity(Vec3d.ZERO);
        player.velocityModified = true;

        CarConfig cfg = getPlayerCarConfig(player.getUuid());
        Entity car = spawnRaceCar(world, cp.x(), cp.y(), cp.z(), cp.yawToNext(), cfg);
        if (car != null) {
            SPAWNED_CARS.add(car);
            player.startRiding(car, true);
        }
    }

    public static void tickServer(MinecraftServer server) {
        if (!raceActiveOnServer || arenaOrigin == null) {
            return;
        }
        // Remove any exploded/wrecked cars immediately so smoke hulks never linger on the track
        for (Entity car : new ArrayList<>(SPAWNED_CARS)) {
            if (car == null || car.isRemoved()) {
                SPAWNED_CARS.remove(car);
                continue;
            }
            if (isCarWrecked(car)) {
                car.removeAllPassengers();
                SPAWNED_CARS.remove(car);
                car.discard();
            }
        }
        if (server.getTicks() - serverStartTick > 20L * 60L * 30L) {
            raceActiveOnServer = false;
        }
    }

    private static boolean isInsideArenaFootprint(int dx, int dz) {
        if (dx < MIN_X || dx > MAX_X || dz < MIN_Z || dz > MAX_Z) {
            return false;
        }
        if (dx > 38 && dz < -68) {
            return false;
        }
        if (dx < -22 && dz > 62) {
            return false;
        }
        return true;
    }

    private static boolean isOuterBorder(int dx, int dz) {
        return !isInsideArenaFootprint(dx - 1, dz)
                || !isInsideArenaFootprint(dx + 1, dz)
                || !isInsideArenaFootprint(dx, dz - 1)
                || !isInsideArenaFootprint(dx, dz + 1);
    }

    private static boolean isInsideGrassIsland(int dx, int dz) {
        boolean topBar = (dx >= -44 && dx <= 46 && dz >= -42 && dz <= -26);
        boolean rightLeg = (dx >= 28 && dx <= 46 && dz >= -42 && dz <= 24);
        boolean leftLeg = (dx >= -44 && dx <= -28 && dz >= -42 && dz <= 6);
        return topBar || rightLeg || leftLeg;
    }

    private static boolean isGrassIslandBorder(int dx, int dz) {
        if (!isInsideGrassIsland(dx, dz)) {
            return false;
        }
        return !isInsideGrassIsland(dx - 1, dz)
                || !isInsideGrassIsland(dx + 1, dz)
                || !isInsideGrassIsland(dx, dz - 1)
                || !isInsideGrassIsland(dx, dz + 1);
    }

    private static boolean isCurbZone(int dx, int dz) {
        return (dx > 28 && dx < 62 && dz < -36)
                || (dx < -38 && dz > 18 && dz < 60)
                || (dx > -22 && dx < 18 && dz > -8 && dz < 28)
                || (dx > 16 && dx < 60 && dz > 26 && dz < 66);
    }

    private static double distanceToCenterline(double px, double pz) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < CENTERLINE.length; i++) {
            double[] a = CENTERLINE[i];
            double[] b = CENTERLINE[(i + 1) % CENTERLINE.length];
            double d = pointToSegmentDist(px, pz, a[0], a[1], b[0], b[1]);
            if (d < best) {
                best = d;
            }
        }
        return best;
    }

    private static double pointToSegmentDist(double px, double pz, double ax, double az, double bx, double bz) {
        double abx = bx - ax;
        double abz = bz - az;
        double lenSq = abx * abx + abz * abz;
        if (lenSq < 1e-6) {
            return Math.hypot(px - ax, pz - az);
        }
        double t = MathHelper.clamp(((px - ax) * abx + (pz - az) * abz) / lenSq, 0.0, 1.0);
        double cx = ax + t * abx;
        double cz = az + t * abz;
        return Math.hypot(px - cx, pz - cz);
    }

    public static float computeYaw(double x1, double z1, double x2, double z2) {
        double dx = x2 - x1;
        double dz = z2 - z1;
        return (float) (Math.toDegrees(Math.atan2(-dx, dz)));
    }
}
