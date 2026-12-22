package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class SystemMessageListener implements Listener {

    private final DragonEggSurvivor plugin;

    public SystemMessageListener(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        if (plugin.getConfig().getBoolean("chat.hide-death-messages", true)) {
            event.deathMessage(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (plugin.getConfig().getBoolean("chat.hide-advancement-messages", true)) {
            event.message(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        if (plugin.getConfig().getBoolean("chat.hide-join-quit-messages", true)) {
            event.joinMessage(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.getConfig().getBoolean("chat.hide-join-quit-messages", true)) {
            event.quitMessage(null);
        }
    }
}