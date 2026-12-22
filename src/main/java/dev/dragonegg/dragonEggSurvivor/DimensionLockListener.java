package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 드래곤 알 보유자는 포탈로 차원을 이동할 수 없습니다.
 * 예외: 최초 획득자는 엔드 -> 오버월드 이동이 가능합니다.
 */
public final class DimensionLockListener implements Listener {

    private final DragonEggSurvivor plugin;
    private final EggManager eggs;
    private final Map<UUID, Long> lastWarnTime = new HashMap<>();

    public DimensionLockListener(DragonEggSurvivor plugin, EggManager eggs) {
        this.plugin = plugin;
        this.eggs = eggs;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("dimension-lock.enabled", true);
    }

    private boolean isFirstHolder(Player player) {
        UUID first = eggs.getFirstHolder();
        return first != null && first.equals(player.getUniqueId());
    }

    private void warn(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastWarnTime.get(player.getUniqueId());
        if (last != null && now - last < 3000L) {
            return;
        }
        lastWarnTime.put(player.getUniqueId(), now);
        player.sendMessage(Component.text("드래곤 알 보유자는 차원을 이동할 수 없습니다.", NamedTextColor.RED));
    }

    /** 네더 포탈 / 엔드 포탈 이동 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (!enabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (!eggs.isHolder(player)) {
            return;
        }

        World fromWorld = event.getFrom().getWorld();
        Location to = event.getTo();
        World toWorld = to == null ? null : to.getWorld();
        if (fromWorld == null) {
            return;
        }
        // 같은 차원 안에서의 이동이면 제한하지 않습니다.
        if (toWorld != null && toWorld.equals(fromWorld)) {
            return;
        }

        World.Environment fromEnv = fromWorld.getEnvironment();
        World.Environment toEnv = toWorld == null ? null : toWorld.getEnvironment();

        // 예외: 최초 획득자의 엔드 -> 오버월드 이동
        if (isFirstHolder(player)
                && fromEnv == World.Environment.THE_END
                && (toEnv == null || toEnv == World.Environment.NORMAL)) {
            return;
        }

        event.setCancelled(true);
        warn(player);
    }

    /** 엔드 출구 포탈(처음 엔드를 클리어하고 나올 때)은 리스폰 이벤트로 처리됩니다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (event.getRespawnReason() != PlayerRespawnEvent.RespawnReason.END_PORTAL) {
            return;
        }
        if (!enabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (!eggs.isHolder(player) || isFirstHolder(player)) {
            return;
        }
        // 엔드에 머물도록 엔드의 기본 스폰 위치로 되돌립니다.
        event.setRespawnLocation(player.getWorld().getSpawnLocation());
        warn(player);
    }

    /** 탈것(말, 배 등)을 타고 포탈을 지나는 경우 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent event) {
        if (!enabled()) {
            return;
        }
        for (Entity passenger : event.getEntity().getPassengers()) {
            if (passenger instanceof Player player && eggs.isHolder(player)) {
                event.setCancelled(true);
                warn(player);
                return;
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastWarnTime.remove(event.getPlayer().getUniqueId());
    }
}