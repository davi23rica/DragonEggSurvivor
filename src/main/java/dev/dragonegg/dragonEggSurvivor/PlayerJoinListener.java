package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class PlayerJoinListener implements Listener {

    private final GameManager game;

    public PlayerJoinListener(GameManager game) {
        this.game = game;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        game.showBar(event.getPlayer());
    }
}