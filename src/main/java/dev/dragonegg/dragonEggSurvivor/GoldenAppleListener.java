package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * 황금사과를 먹었을 때 받는 재생 효과의 지속 시간만 줄입니다.
 * 흡수 등 다른 효과는 건드리지 않습니다.
 */
public final class GoldenAppleListener implements Listener {

    private final DragonEggSurvivor plugin;

    public GoldenAppleListener(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (!plugin.getConfig().getBoolean("golden-apple.enabled", true)) {
            return;
        }

        Material type = event.getItem().getType();
        boolean normal = type == Material.GOLDEN_APPLE;
        boolean enchanted = type == Material.ENCHANTED_GOLDEN_APPLE
                && plugin.getConfig().getBoolean("golden-apple.apply-to-enchanted", false);
        if (!normal && !enchanted) {
            return;
        }

        Player player = event.getPlayer();

        // 이미 재생 효과가 있는 상태라면(포션 등) 그 효과를 건드리지 않습니다.
        if (player.getPotionEffect(PotionEffectType.REGENERATION) != null) {
            return;
        }

        double seconds = plugin.getConfig().getDouble("golden-apple.regeneration-seconds", 2.0);
        int targetTicks = Math.max(1, (int) Math.round(seconds * 20.0));

        // 효과는 이 이벤트 직후에 적용되므로 다음 틱에 확인해서 시간을 줄입니다.
        Bukkit.getScheduler().runTask(plugin, () -> {
            PotionEffect now = player.getPotionEffect(PotionEffectType.REGENERATION);
            if (now == null || now.getDuration() <= targetTicks) {
                return;
            }
            player.removePotionEffect(PotionEffectType.REGENERATION);
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.REGENERATION,
                    targetTicks,
                    now.getAmplifier(),
                    now.isAmbient(),
                    now.hasParticles(),
                    now.hasIcon()
            ));
        });
    }
}