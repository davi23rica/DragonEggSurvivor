package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 드래곤 알 보유자가 죽었을 때 만들어지는 제단을 관리합니다.
 *
 * 구조 (중심 기준, cy = 철 블록 층):
 *   cy     : 철 블록 3x3
 *   cy + 1 : 가운데 신호기, 둘레 8칸은 이끼 낀 조약돌 계단
 *   cy + 2 : 드래곤 알
 *   cy + 3 : 보라색 색유리 (빛이 끝나면 색조 유리로 교체)
 */
public final class AltarManager {

    private enum Kind { IRON, BEACON, STAIRS, EGG, GLASS }

    private record Part(int dx, int dy, int dz, Kind kind) {}

    private static final class Altar {
        final String world;
        final int cx;
        final int cy;
        final int cz;
        boolean beamActive;
        long beamRemainingMillis;

        Altar(String world, int cx, int cy, int cz) {
            this.world = world;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
        }
    }

    private static final List<Part> PARTS = buildParts();

    private static List<Part> buildParts() {
        List<Part> list = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                list.add(new Part(dx, 0, dz, Kind.IRON));
                if (dx == 0 && dz == 0) {
                    list.add(new Part(0, 1, 0, Kind.BEACON));
                } else {
                    list.add(new Part(dx, 1, dz, Kind.STAIRS));
                }
            }
        }
        list.add(new Part(0, 2, 0, Kind.EGG));
        list.add(new Part(0, 3, 0, Kind.GLASS));
        return list;
    }

    private final DragonEggSurvivor plugin;
    private final File dataFile;
    private final List<Altar> altars = new ArrayList<>();
    private final Set<String> protectedKeys = new HashSet<>();

    private long lastTickMillis = System.currentTimeMillis();
    private boolean dirty = false;

    public AltarManager(DragonEggSurvivor plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "altars.yml");
    }

    // ---------------------------------------------------------------
    // 도우미
    // ---------------------------------------------------------------

    private static String key(String world, int x, int y, int z) {
        return world + ";" + x + ";" + y + ";" + z;
    }

    public boolean isProtected(Block block) {
        if (protectedKeys.isEmpty()) {
            return false;
        }
        return protectedKeys.contains(key(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public int count() {
        return altars.size();
    }

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (Altar a : altars) {
            long minutes = a.beamRemainingMillis / 60000L;
            lines.add(a.world + " " + a.cx + ", " + (a.cy + 2) + ", " + a.cz
                    + " | 빛: " + (a.beamActive ? ("켜짐, 약 " + minutes + "분 남음") : "꺼짐"));
        }
        return lines;
    }

    private void register(Altar altar) {
        altars.add(altar);
        for (Part part : PARTS) {
            protectedKeys.add(key(altar.world, altar.cx + part.dx(), altar.cy + part.dy(), altar.cz + part.dz()));
        }
    }

    private static BlockFace facingToward(int dx, int dz) {
        if (dx == 0) {
            return dz < 0 ? BlockFace.SOUTH : BlockFace.NORTH;
        }
        if (dz == 0) {
            return dx < 0 ? BlockFace.EAST : BlockFace.WEST;
        }
        return dz < 0 ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    private BlockData dataFor(Altar altar, Part part) {
        return switch (part.kind()) {
            case IRON -> Material.IRON_BLOCK.createBlockData();
            case BEACON -> Material.BEACON.createBlockData();
            case STAIRS -> {
                Stairs stairs = (Stairs) Material.MOSSY_COBBLESTONE_STAIRS.createBlockData();
                stairs.setFacing(facingToward(part.dx(), part.dz()));
                yield stairs;
            }
            case EGG -> Material.DRAGON_EGG.createBlockData();
            case GLASS -> (altar.beamActive ? Material.PURPLE_STAINED_GLASS : Material.TINTED_GLASS).createBlockData();
        };
    }

    // ---------------------------------------------------------------
    // 저장 / 불러오기
    // ---------------------------------------------------------------

    public void load() {
        if (!dataFile.exists()) {
            return;
        }
        long now = System.currentTimeMillis();
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        long savedAt = yml.getLong("saved-at", now);
        boolean countOffline = plugin.getConfig().getBoolean("altar.beam.count-offline-time", false);
        long offline = Math.max(0L, now - savedAt);

        ConfigurationSection section = yml.getConfigurationSection("altars");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection a = section.getConfigurationSection(id);
                if (a == null) {
                    continue;
                }
                String world = a.getString("world");
                if (world == null) {
                    continue;
                }
                Altar altar = new Altar(world, a.getInt("x"), a.getInt("y"), a.getInt("z"));
                long remaining = a.getLong("beam-remaining", 0L);
                boolean active = a.getBoolean("beam-active", false);
                if (active && countOffline) {
                    remaining -= offline;
                }
                altar.beamActive = active && remaining > 0L;
                altar.beamRemainingMillis = Math.max(0L, remaining);
                register(altar);
            }
        }
        lastTickMillis = now;
        plugin.getLogger().info("제단 " + altars.size() + "개를 불러왔습니다.");
    }

    public void save() {
        boolean anyActive = false;
        for (Altar a : altars) {
            if (a.beamActive) {
                anyActive = true;
                break;
            }
        }
        if (!dirty && !anyActive) {
            return;
        }
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("saved-at", System.currentTimeMillis());
        int index = 0;
        for (Altar a : altars) {
            String path = "altars." + index;
            yml.set(path + ".world", a.world);
            yml.set(path + ".x", a.cx);
            yml.set(path + ".y", a.cy);
            yml.set(path + ".z", a.cz);
            yml.set(path + ".beam-active", a.beamActive);
            yml.set(path + ".beam-remaining", a.beamRemainingMillis);
            index++;
        }
        AtomicYaml.save(yml, dataFile, plugin.getLogger());
        dirty = false;
    }

    // ---------------------------------------------------------------
    // 제단 생성
    // ---------------------------------------------------------------

    /**
     * 사망 위치 근처에 제단을 만들고 알 블록을 반환합니다. 실패하면 아무것도 바꾸지 않고 null을 반환합니다.
     */
    public Block build(Location death) {
        World world = death.getWorld();
        if (world == null) {
            return null;
        }
        int radius = Math.max(0, plugin.getConfig().getInt("altar.search-radius", 8));

        List<int[]> offsets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                offsets.add(new int[]{dx, dz});
            }
        }
        offsets.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));

        for (int[] offset : offsets) {
            int cx = death.getBlockX() + offset[0];
            int cz = death.getBlockZ() + offset[1];
            int cy = findBaseY(world, cx, death.getBlockY(), cz);
            if (!isSiteValid(world, cx, cy, cz)) {
                continue;
            }
            Block eggBlock = tryPlace(world, cx, cy, cz);
            if (eggBlock != null) {
                return eggBlock;
            }
        }
        return null;
    }

    /** 지면(철 블록이 들어갈 높이)을 찾습니다. */
    private int findBaseY(World world, int x, int startY, int z) {
        int min = world.getMinHeight() + 1;
        int max = world.getMaxHeight() - 6;
        int y = Math.max(min, Math.min(max, startY));

        // 블록 안에 끼어 있으면 빈 공간까지 올라갑니다.
        int up = 0;
        while (up < 8 && y < max) {
            Block block = world.getBlockAt(x, y, z);
            if (block.isPassable() || block.isLiquid()) {
                break;
            }
            y++;
            up++;
        }
        // 공중이면 지면까지 내려갑니다.
        int down = 0;
        while (down < 12 && y > min) {
            Block below = world.getBlockAt(x, y - 1, z);
            if (below.isPassable() && !below.isLiquid()) {
                y--;
                down++;
            } else {
                break;
            }
        }
        return Math.max(world.getMinHeight(), y - 1);
    }

    private boolean isSiteValid(World world, int cx, int cy, int cz) {
        if (cy < world.getMinHeight() || cy + 3 >= world.getMaxHeight()) {
            return false;
        }
        WorldBorder border = world.getWorldBorder();
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                if (!border.isInside(new Location(world, cx + dx + 0.5, cy, cz + dz + 0.5))) {
                    return false;
                }
            }
        }
        for (Part part : PARTS) {
            int x = cx + part.dx();
            int y = cy + part.dy();
            int z = cz + part.dz();
            if (protectedKeys.contains(key(world.getName(), x, y, z))) {
                return false;
            }
            Material type = world.getBlockAt(x, y, z).getType();
            if (type.getHardness() < 0) {
                return false; // 기반암, 포탈, 명령 블록 등 부술 수 없는 블록
            }
        }
        return true;
    }

    private void collectItems(BlockState state, List<ItemStack> out) {
        Inventory inventory = null;
        if (state instanceof Chest chest) {
            inventory = chest.getBlockInventory();
        } else if (state instanceof Container container) {
            inventory = container.getInventory();
        }
        if (inventory == null) {
            return;
        }
        out.add(new ItemStack(state.getType()));
        for (ItemStack item : inventory.getContents()) {
            if (item != null && item.getType() != Material.AIR) {
                out.add(item.clone());
            }
        }
    }

    private Block tryPlace(World world, int cx, int cy, int cz) {
        Altar altar = new Altar(world.getName(), cx, cy, cz);
        altar.beamActive = true;
        altar.beamRemainingMillis = Math.max(1, plugin.getConfig().getInt("altar.beam.minutes", 100)) * 60_000L;

        // 1) 원래 상태를 모두 저장 (실패하면 되돌리기 위해)
        List<BlockState> snapshots = new ArrayList<>();
        List<ItemStack> pendingDrops = new ArrayList<>();
        for (Part part : PARTS) {
            Block block = world.getBlockAt(cx + part.dx(), cy + part.dy(), cz + part.dz());
            BlockState state = block.getState();
            snapshots.add(state);
            collectItems(state, pendingDrops);
        }

        // 2) 제단 블록 배치
        try {
            Block eggBlock = null;
            for (Part part : PARTS) {
                Block block = world.getBlockAt(cx + part.dx(), cy + part.dy(), cz + part.dz());
                BlockData data = dataFor(altar, part);
                // 계단은 모양이 이어지도록 물리 갱신을 켭니다.
                block.setBlockData(data, part.kind() == Kind.STAIRS);
                if (part.kind() == Kind.EGG) {
                    eggBlock = block;
                }
            }
            if (eggBlock == null || eggBlock.getType() != Material.DRAGON_EGG) {
                throw new IllegalStateException("알 블록 배치 실패");
            }

            // 3) 성공: 기록하고 저장
            register(altar);
            dirty = true;
            save();

            // 원래 보관함에 있던 아이템은 바닥에 떨어뜨립니다.
            Location dropLocation = new Location(world, cx + 0.5, cy + 1, cz + 0.5);
            for (ItemStack item : pendingDrops) {
                world.dropItemNaturally(dropLocation, item);
            }
            plugin.getLogger().info("제단을 생성했습니다: " + world.getName() + " " + cx + ", " + (cy + 2) + ", " + cz);
            return eggBlock;
        } catch (Exception e) {
            // 실패: 모든 블록을 원래대로 되돌립니다.
            plugin.getLogger().severe("제단 생성 중 오류, 되돌립니다: " + e);
            for (BlockState state : snapshots) {
                try {
                    state.update(true, false);
                } catch (Exception restoreError) {
                    plugin.getLogger().severe("블록 복구 실패: " + restoreError);
                }
            }
            return null;
        }
    }

    // ---------------------------------------------------------------
    // 1초마다: 빛 시간 계산
    // ---------------------------------------------------------------

    public void tick() {
        long now = System.currentTimeMillis();
        long delta = Math.max(0L, now - lastTickMillis);
        lastTickMillis = now;

        for (Altar altar : altars) {
            if (!altar.beamActive) {
                continue;
            }
            altar.beamRemainingMillis -= delta;
            if (altar.beamRemainingMillis <= 0L) {
                altar.beamRemainingMillis = 0L;
                altar.beamActive = false;
                dirty = true;
                applyGlass(altar);
                plugin.getLogger().info("제단의 빛이 종료되었습니다: " + altar.world + " "
                        + altar.cx + ", " + altar.cy + ", " + altar.cz);
            }
        }
    }

    private void applyGlass(Altar altar) {
        World world = Bukkit.getWorld(altar.world);
        if (world == null || !world.isChunkLoaded(altar.cx >> 4, altar.cz >> 4)) {
            return; // 청크가 로드되면 verify()가 맞춰 줍니다.
        }
        Block glass = world.getBlockAt(altar.cx, altar.cy + 3, altar.cz);
        glass.setType(altar.beamActive ? Material.PURPLE_STAINED_GLASS : Material.TINTED_GLASS, false);
    }

    // ---------------------------------------------------------------
    // 5초마다: 사라진 제단 블록 복구 (알 블록은 EggManager가 담당)
    // ---------------------------------------------------------------

    public void verify() {
        for (Altar altar : altars) {
            World world = Bukkit.getWorld(altar.world);
            if (world == null) {
                continue;
            }
            for (Part part : PARTS) {
                if (part.kind() == Kind.EGG) {
                    continue;
                }
                int x = altar.cx + part.dx();
                int y = altar.cy + part.dy();
                int z = altar.cz + part.dz();
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                Block block = world.getBlockAt(x, y, z);
                BlockData wanted = dataFor(altar, part);
                if (block.getType() != wanted.getMaterial()) {
                    block.setBlockData(wanted, false);
                    plugin.getLogger().warning("제단 블록을 복구했습니다: " + world.getName() + " " + x + ", " + y + ", " + z);
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // 관리자: 제단 전부 제거 (알 블록이 있다면 그 자리에 남깁니다)
    // ---------------------------------------------------------------

    public int removeAll() {
        int removed = altars.size();
        for (Altar altar : altars) {
            World world = Bukkit.getWorld(altar.world);
            if (world == null) {
                continue;
            }
            for (Part part : PARTS) {
                if (part.kind() == Kind.EGG) {
                    continue;
                }
                world.getBlockAt(altar.cx + part.dx(), altar.cy + part.dy(), altar.cz + part.dz())
                        .setType(Material.AIR, false);
            }
        }
        altars.clear();
        protectedKeys.clear();
        dirty = true;
        save();
        return removed;
    }

    /** 로드된 모든 제단의 "알 자리" 블록 목록 */
    public List<Block> eggPositions() {
        List<Block> list = new ArrayList<>();
        for (Altar altar : altars) {
            World world = Bukkit.getWorld(altar.world);
            if (world == null || !world.isChunkLoaded(altar.cx >> 4, altar.cz >> 4)) {
                continue;
            }
            list.add(world.getBlockAt(altar.cx, altar.cy + 2, altar.cz));
        }
        return list;
    }
}