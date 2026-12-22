package dev.dragonegg.dragonEggSurvivor;

import io.papermc.paper.event.player.PlayerTradeEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TradeLimitManager implements Listener {

    private static final long TICKS_PER_DAY = 24000L;

    private final DragonEggSurvivor plugin;
    private final File dataFile;
    private final Map<UUID, Integer> counts = new HashMap<>();

    private long dayIndex = -1L;
    private boolean saveScheduled = false;

    public TradeLimitManager(DragonEggSurvivor plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "trades.yml");
    }

    // ---------------------------------------------------------------
    // 저장 / 불러오기
    // ---------------------------------------------------------------

    public void load() {
        counts.clear();
        dayIndex = -1L;
        if (!dataFile.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        dayIndex = yml.getLong("day-index", -1L);
        ConfigurationSection section = yml.getConfigurationSection("counts");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                try {
                    counts.put(UUID.fromString(key), section.getInt(key));
                } catch (IllegalArgumentException ignored) {
                    // 잘못된 키는 무시합니다.
                }
            }
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("day-index", dayIndex);
        for (Map.Entry<UUID, Integer> entry : counts.entrySet()) {
            yml.set("counts." + entry.getKey(), entry.getValue());
        }
        AtomicYaml.save(yml, dataFile, plugin.getLogger());
    }

    private void saveSoon() {
        if (saveScheduled) {
            return;
        }
        saveScheduled = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            saveScheduled = false;
            save();
        });
    }

    // ---------------------------------------------------------------
    // 하루가 바뀌면 횟수 초기화
    // ---------------------------------------------------------------

    private void refreshDay() {
        World overworld = null;
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == World.Environment.NORMAL) {
                overworld = world;
                break;
            }
        }
        if (overworld == null) {
            return;
        }
        long now = overworld.getFullTime() / TICKS_PER_DAY;
        if (now != dayIndex) {
            counts.clear();
            dayIndex = now;
            saveSoon();
        }
    }

    // ---------------------------------------------------------------
    // 이벤트
    // ---------------------------------------------------------------

    private boolean applies(PlayerTradeEvent event) {
        if (!plugin.getConfig().getBoolean("trade-limit.enabled", true)) {
            return false;
        }
        AbstractVillager merchant = event.getVillager();
        if (merchant instanceof Villager) {
            return true;
        }
        return merchant instanceof WanderingTrader
                && plugin.getConfig().getBoolean("trade-limit.include-wandering-trader", false);
    }

    /** 거래 직전: 한도를 넘었으면 거래를 취소합니다. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTradeCheck(PlayerTradeEvent event) {
        if (!applies(event)) {
            return;
        }
        refreshDay();
        int max = plugin.getConfig().getInt("trade-limit.max-per-day", 20);
        Player player = event.getPlayer();
        int used = counts.getOrDefault(player.getUniqueId(), 0);
        if (used >= max) {
            event.setCancelled(true);
            player.sendMessage(Component.text("오늘은 더 이상 주민과 거래할 수 없습니다. (하루 최대 "
                    + max + "회)", NamedTextColor.RED));
        }
    }

    /** 거래가 취소되지 않고 실제로 진행될 때만 횟수를 올립니다. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTradeDone(PlayerTradeEvent event) {
        if (!applies(event)) {
            return;
        }
        refreshDay();
        counts.merge(event.getPlayer().getUniqueId(), 1, Integer::sum);
        saveSoon();
    }
}