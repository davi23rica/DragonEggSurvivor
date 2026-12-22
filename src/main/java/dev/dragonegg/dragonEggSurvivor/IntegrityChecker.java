package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Material;
import org.bukkit.block.Block;

/**
 * 알이 두 군데에 동시에 존재하지 않도록(서버가 제단 생성 직후 꺼진 경우 등) 5초마다 점검합니다.
 */
public final class IntegrityChecker {

    private final DragonEggSurvivor plugin;
    private final EggManager eggs;
    private final AltarManager altars;

    public IntegrityChecker(DragonEggSurvivor plugin, EggManager eggs, AltarManager altars) {
        this.plugin = plugin;
        this.eggs = eggs;
        this.altars = altars;
    }

    public void check() {
        EggManager.EggState state = eggs.getState();

        for (Block block : altars.eggPositions()) {
            if (block.getType() != Material.DRAGON_EGG) {
                continue;
            }

            boolean trackedHere = (state == EggManager.EggState.ALTAR || state == EggManager.EggState.BLOCK)
                    && eggs.isTracked(block);
            if (trackedHere) {
                continue;
            }

            if (state == EggManager.EggState.NONE) {
                // 알 상태 정보는 없는데 제단 위에 알이 있음 -> 그 알을 정식 알로 인정합니다.
                eggs.placeOnAltar(block);
                plugin.getLogger().warning("제단 위의 알을 정식 알로 복구했습니다.");
            } else {
                // 이미 다른 곳(보유자 또는 다른 제단)에 알이 있으므로 중복 블록을 지웁니다.
                block.setType(Material.AIR, false);
                plugin.getLogger().warning("중복된 드래곤 알 블록을 제거했습니다: "
                        + block.getWorld().getName() + " " + block.getX() + ", " + block.getY() + ", " + block.getZ());
            }
        }
    }
}