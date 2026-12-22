package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EnderDragonChangePhaseEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

public final class VictoryListener implements Listener {

    private final VictoryManager victory;

    public VictoryListener(VictoryManager victory) {
        this.victory = victory;
    }

    /** 승리자나 드래곤에게 죽으면 탈락 처리 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        if (!victory.isActive()) {
            return;
        }
        Player dead = event.getPlayer();
        if (victory.isWinner(dead)) {
            return;
        }
        if (victory.isWinnerSideKill(event.getDamageSource(), dead)) {
            victory.eliminate(dead);
        }
    }

    /** 탈락자는 승리자 위치에서 부활해서 관전 모드가 됩니다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!victory.isEliminated(player.getUniqueId())) {
            return;
        }
        Location winnerLocation = victory.winnerLocation();
        if (winnerLocation != null) {
            event.setRespawnLocation(winnerLocation);
        }
        victory.applySpectatorLater(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        victory.onJoin(event.getPlayer());
    }

    /** 탈락자는 관전 모드 외의 게임모드로 바꿀 수 없습니다. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGameMode(PlayerGameModeChangeEvent event) {
        if (victory.getPhase() == VictoryManager.Phase.NONE) {
            return;
        }
        if (victory.isEliminated(event.getPlayer().getUniqueId())
                && event.getNewGameMode() != GameMode.SPECTATOR) {
            event.setCancelled(true);
        }
    }

    /** 이벤트 중 승리자는 피해를 받지 않습니다. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (!victory.isActive()) {
            return;
        }
        if (event.getEntity() instanceof Player player && victory.isWinner(player)) {
            event.setCancelled(true);
        }
    }

    /** 승리 이벤트용 드래곤의 자체 블록 파괴는 막고, 우리 방식으로만 부숩니다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDragonExplode(EntityExplodeEvent event) {
        if (victory.isVictoryDragon(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /** 승리 이벤트용 드래곤은 제자리 상태(HOVER)로 고정합니다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDragonPhase(EnderDragonChangePhaseEvent event) {
        if (victory.isVictoryDragon(event.getEntity())) {
            event.setCancelled(true);
        }
    }
}