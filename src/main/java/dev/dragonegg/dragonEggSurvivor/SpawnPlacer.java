package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public final class SpawnPlacer {

    private static final Set<Material> DANGEROUS_GROUND = EnumSet.of(
            Material.MAGMA_BLOCK,
            Material.CACTUS,
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.POWDER_SNOW,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.SWEET_BERRY_BUSH
    );

    private final Random random = new Random();

    /**
     * 월드보더 안의 안전한 무작위 위치를 찾습니다. 못 찾으면 null을 반환합니다.
     * 시도가 늘어날수록 "다른 플레이어와의 최소 거리"를 조금씩 줄여서 자리가 부족해도 배치되게 합니다.
     */
    public Location findSafeLocation(World world, double centerX, double centerZ, double usableHalf,
                                     List<Location> used, double minDistance, int maxAttempts) {
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            double ratio = 1.0 - 0.6 * ((double) attempt / (double) maxAttempts);
            double requiredDistance = minDistance * ratio;

            int x = (int) Math.floor(centerX + (random.nextDouble() * 2.0 - 1.0) * usableHalf);
            int z = (int) Math.floor(centerZ + (random.nextDouble() * 2.0 - 1.0) * usableHalf);

            Location candidate = toSafeLocation(world, x, z);
            if (candidate == null) {
                continue;
            }
            if (!world.getWorldBorder().isInside(candidate)) {
                continue;
            }
            if (!farEnough(candidate, used, requiredDistance)) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    private boolean farEnough(Location candidate, List<Location> used, double requiredDistance) {
        double requiredSquared = requiredDistance * requiredDistance;
        for (Location other : used) {
            double dx = candidate.getX() - other.getX();
            double dz = candidate.getZ() - other.getZ();
            if (dx * dx + dz * dz < requiredSquared) {
                return false;
            }
        }
        return true;
    }

    private Location toSafeLocation(World world, int x, int z) {
        Block ground = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);

        if (ground.isLiquid() || !ground.getType().isSolid()) {
            return null;
        }
        if (DANGEROUS_GROUND.contains(ground.getType())) {
            return null;
        }

        Block feet = ground.getRelative(BlockFace.UP);
        Block head = feet.getRelative(BlockFace.UP);
        if (!feet.isPassable() || feet.isLiquid() || !head.isPassable() || head.isLiquid()) {
            return null;
        }

        return new Location(world, x + 0.5, ground.getY() + 1.0, z + 0.5);
    }
}