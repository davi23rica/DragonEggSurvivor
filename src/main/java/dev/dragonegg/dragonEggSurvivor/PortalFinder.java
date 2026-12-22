package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.generator.structure.Structure;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.StructureSearchResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

public final class PortalFinder {

    public record Result(boolean found, double x, double z, String message) {}

    private PortalFinder() {
    }

    private static Result fail(String message) {
        return new Result(false, 0.0, 0.0, message);
    }

    public static void find(DragonEggSurvivor plugin, World world, Consumer<Result> callback) {
        // 1) 수동 지정
        if (plugin.getConfig().getBoolean("portal.manual.enabled", false)) {
            double x = plugin.getConfig().getDouble("portal.manual.x", 0.0);
            double z = plugin.getConfig().getDouble("portal.manual.z", 0.0);
            callback.accept(new Result(true, x, z, "config에서 수동 지정한 좌표"));
            return;
        }

        // 2) 월드 스폰에서 가장 가까운 요새 찾기
        int searchRadius = plugin.getConfig().getInt("portal.search-radius-chunks", 300);
        StructureSearchResult searchResult;
        try {
            searchResult = world.locateNearestStructure(world.getSpawnLocation(), Structure.STRONGHOLD, searchRadius, false);
        } catch (Exception e) {
            callback.accept(fail("요새 탐색 중 오류: " + e.getMessage()));
            return;
        }
        if (searchResult == null) {
            callback.accept(fail("요새를 찾지 못했습니다. (config의 portal.manual로 좌표를 직접 지정할 수 있습니다)"));
            return;
        }

        final Location origin = searchResult.getLocation();
        final int originChunkX = origin.getBlockX() >> 4;
        final int originChunkZ = origin.getBlockZ() >> 4;
        int scanRadiusBlocks = plugin.getConfig().getInt("portal.scan-radius-blocks", 112);
        final int chunkRadius = (scanRadiusBlocks + 15) >> 4;
        final int perTick = Math.max(1, plugin.getConfig().getInt("portal.chunks-per-tick", 2));

        final List<int[]> chunks = new ArrayList<>();
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                chunks.add(new int[]{originChunkX + dx, originChunkZ + dz});
            }
        }
        chunks.sort(Comparator.comparingInt(c ->
                (c[0] - originChunkX) * (c[0] - originChunkX) + (c[1] - originChunkZ) * (c[1] - originChunkZ)));

        final int minY = world.getMinHeight();
        final int maxY = Math.min(world.getMaxHeight() - 1, 100);
        final List<int[]> frames = new ArrayList<>();

        // 3) 틱마다 조금씩 스캔 (서버가 멈추지 않도록)
        new BukkitRunnable() {
            private int index = 0;

            @Override
            public void run() {
                try {
                    int processed = 0;
                    while (index < chunks.size() && processed < perTick) {
                        int[] coord = chunks.get(index);
                        index++;
                        processed++;
                        Chunk chunk = world.getChunkAt(coord[0], coord[1]);
                        ChunkSnapshot snapshot = chunk.getChunkSnapshot();
                        scanSnapshot(snapshot, minY, maxY, frames);
                    }
                    if (index >= chunks.size()) {
                        cancel();
                        callback.accept(buildResult(frames, origin));
                    }
                } catch (Exception e) {
                    cancel();
                    callback.accept(fail("포탈 스캔 중 오류: " + e));
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static void scanSnapshot(ChunkSnapshot snapshot, int minY, int maxY, List<int[]> frames) {
        int baseX = snapshot.getX() << 4;
        int baseZ = snapshot.getZ() << 4;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = minY; y <= maxY; y++) {
                    if (snapshot.getBlockType(x, y, z) == Material.END_PORTAL_FRAME) {
                        frames.add(new int[]{baseX + x, y, baseZ + z});
                    }
                }
            }
        }
    }

    private static Result buildResult(List<int[]> frames, Location origin) {
        if (frames.isEmpty()) {
            return fail("요새 주변에서 엔더 포탈 프레임을 찾지 못했습니다. (요새 위치 약 "
                    + origin.getBlockX() + ", " + origin.getBlockZ() + ")");
        }

        // 요새 위치에서 가장 가까운 프레임을 기준으로 같은 포탈방의 프레임만 모읍니다.
        int[] seed = frames.get(0);
        double best = Double.MAX_VALUE;
        for (int[] f : frames) {
            double dx = f[0] - origin.getX();
            double dz = f[2] - origin.getZ();
            double dist = dx * dx + dz * dz;
            if (dist < best) {
                best = dist;
                seed = f;
            }
        }

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int count = 0;
        for (int[] f : frames) {
            if (Math.abs(f[0] - seed[0]) <= 8 && Math.abs(f[2] - seed[2]) <= 8 && Math.abs(f[1] - seed[1]) <= 2) {
                minX = Math.min(minX, f[0]);
                maxX = Math.max(maxX, f[0]);
                minZ = Math.min(minZ, f[2]);
                maxZ = Math.max(maxZ, f[2]);
                count++;
            }
        }
        if (count < 8) {
            return fail("엔더 포탈 프레임이 너무 적게 발견되었습니다. (" + count + "개)");
        }

        double centerX = (minX + maxX) / 2.0 + 0.5;
        double centerZ = (minZ + maxZ) / 2.0 + 0.5;
        return new Result(true, centerX, centerZ, "요새 엔더 포탈 프레임 " + count + "개 발견");
    }
}