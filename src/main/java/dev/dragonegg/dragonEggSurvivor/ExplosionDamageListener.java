package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * 침대(네더/엔드), 리스폰 정박기(오버월드), 엔드 수정 폭발의 피해만 줄입니다.
 * 폭발 자체나 블록 파괴 범위는 건드리지 않습니다.
 */
public final class ExplosionDamageListener implements Listener {

    private final DragonEggSurvivor plugin;

    public ExplosionDamageListener(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!plugin.getConfig().getBoolean("explosion-damage.enabled", true)) {
            return;
        }

        DamageSource source = event.getDamageSource();

        // 침대/리스폰 정박기 폭발은 BAD_RESPAWN_POINT 피해 종류를 사용합니다.
        boolean respawnPointBlast = source.getDamageType().equals(DamageType.BAD_RESPAWN_POINT);
        // 엔드 수정 폭발은 피해를 직접 입힌 엔티티가 엔더 수정입니다.
        boolean crystalBlast = source.getDirectEntity() instanceof EnderCrystal;

        if (!respawnPointBlast && !crystalBlast) {
            return;
        }

        double multiplier = plugin.getConfig().getDouble("explosion-damage.multiplier", 0.25);
        event.setDamage(event.getDamage() * multiplier);
    }
}