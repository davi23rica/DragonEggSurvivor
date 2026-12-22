package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

/**
 * 엔더맨 관련 효과: 보유자 주변에 보라색 포탈 파티클이 나옵니다. (소리 없음)
 */
public final class EndermanParticleEffect implements EndermanEffectManager.EggEffect {

    private final DragonEggSurvivor plugin;

    public EndermanParticleEffect(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    @Override
    public String id() {
        return "particles";
    }

    @Override
    public void tick(Player holder) {
        int count = Math.max(1, plugin.getConfig().getInt("enderman-effects.particles.count", 40));
        double spread = plugin.getConfig().getDouble("enderman-effects.particles.spread", 0.5);
        boolean visibleToHolder = plugin.getConfig().getBoolean("enderman-effects.particles.visible-to-holder", false);

        Location location = holder.getLocation().add(0, 1.0, 0);
        for (Player viewer : holder.getWorld().getPlayers()) {
            if (!visibleToHolder && viewer.getUniqueId().equals(holder.getUniqueId())) {
                continue;
            }
            if (viewer.getLocation().distanceSquared(location) > 48.0 * 48.0) {
                continue;
            }
            viewer.spawnParticle(Particle.PORTAL, location, count, spread, 0.9, spread, 0.4);
        }
    }
}