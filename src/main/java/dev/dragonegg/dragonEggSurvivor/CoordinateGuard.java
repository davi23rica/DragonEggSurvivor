package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.world.WorldLoadEvent;

import java.util.List;
import java.util.Locale;

/**
 * 좌표 노출 최소화:
 *  - F3 화면의 좌표 숨김(reducedDebugInfo 게임룰)
 *  - 일반 플레이어의 좌표 확인 명령어 차단
 * 클라이언트 모드(미니맵 등)가 보여 주는 좌표는 서버가 막을 수 없습니다.
 */
public final class CoordinateGuard implements Listener {

    private static final String ADMIN_PERMISSION = "dragoneggsurvivor.admin";

    private final DragonEggSurvivor plugin;
    private boolean warned = false;

    public CoordinateGuard(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("hide-coordinates.enabled", true);
    }

    /** 모든 월드에 게임룰을 적용합니다. (1분마다 다시 확인) */
    public void apply() {
        if (!enabled()) {
            return;
        }
        for (World world : Bukkit.getWorlds()) {
            applyTo(world);
        }
    }

    private void applyTo(World world) {
        boolean ok = GameRuleHelper.setBoolean(world, "REDUCED_DEBUG_INFO", true);
        if (plugin.getConfig().getBoolean("hide-coordinates.disable-locator-bar", false)) {
            GameRuleHelper.setBoolean(world, "LOCATOR_BAR", false);
        }
        if (!ok && !warned) {
            warned = true;
            plugin.getLogger().warning("reducedDebugInfo 게임룰을 적용하지 못했습니다. "
                    + "서버에서 직접 /gamerule 로 설정해 주세요.");
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        if (enabled()) {
            applyTo(event.getWorld());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!enabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.hasPermission(ADMIN_PERMISSION)) {
            return;
        }
        String message = event.getMessage();
        if (message.length() < 2) {
            return;
        }
        String label = message.substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }
        List<String> blocked = plugin.getConfig().getStringList("hide-coordinates.blocked-commands");
        for (String command : blocked) {
            if (label.equals(command.toLowerCase(Locale.ROOT))) {
                event.setCancelled(true);
                player.sendMessage(Component.text("이 명령어는 사용할 수 없습니다.", NamedTextColor.RED));
                return;
            }
        }
    }
}
