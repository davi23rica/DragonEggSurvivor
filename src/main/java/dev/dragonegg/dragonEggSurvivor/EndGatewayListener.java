package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class EndGatewayListener implements Listener {

    private final DragonEggSurvivor plugin;
    private final Map<UUID, Long> lastMessageTime = new HashMap<>();

    public EndGatewayListener(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.END_GATEWAY) {
            return;
        }
        if (!plugin.getConfig().getBoolean("end-gateway.block", true)) {
            return;
        }
        event.setCancelled(true);

        // 메시지가 도배되지 않도록 3초에 한 번만 알려 줍니다.
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = lastMessageTime.get(player.getUniqueId());
        if (last == null || now - last > 3000L) {
            lastMessageTime.put(player.getUniqueId(), now);
            player.sendMessage(Component.text("엔드 게이트웨이는 사용할 수 없습니다.", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastMessageTime.remove(event.getPlayer().getUniqueId());
    }
}