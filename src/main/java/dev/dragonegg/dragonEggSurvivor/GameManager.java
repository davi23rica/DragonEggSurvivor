package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public final class GameManager {

    private static final long TICKS_PER_DAY = 24000L;

    private record BorderBackup(World world, Location center, double size) {}

    private final DragonEggSurvivor plugin;
    private final File dataFile;

    private boolean running;
    private boolean starting;
    private int totalDays = 100;
    private int currentDay;
    private long lastDayIndex;
    private boolean finalDayAnnounced;
    private long startedAtMillis;
    private double portalX;
    private double portalZ;
    private double overworldSize = 1000;
    private double netherSize = 500;
    private double endSize = 400;

    private BossBar bossBar;

    public GameManager(DragonEggSurvivor plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");
    }

    // ---------------------------------------------------------------
    // 저장 / 불러오기
    // ---------------------------------------------------------------

    public void load() {
        totalDays = Math.max(2, plugin.getConfig().getInt("game.total-days", 100));
        if (!dataFile.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        running = yml.getBoolean("running", false);
        if (running) {
            totalDays = Math.max(2, yml.getInt("total-days", totalDays));
        }
        currentDay = yml.getInt("current-day", 0);
        lastDayIndex = yml.getLong("last-day-index", 0L);
        finalDayAnnounced = yml.getBoolean("final-day-announced", false);
        startedAtMillis = yml.getLong("started-at-millis", 0L);
        portalX = yml.getDouble("portal-x", 0.0);
        portalZ = yml.getDouble("portal-z", 0.0);
        overworldSize = yml.getDouble("border-overworld", overworldSize);
        netherSize = yml.getDouble("border-nether", netherSize);
        endSize = yml.getDouble("border-end", endSize);
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("running", running);
        yml.set("total-days", totalDays);
        yml.set("current-day", currentDay);
        yml.set("last-day-index", lastDayIndex);
        yml.set("final-day-announced", finalDayAnnounced);
        yml.set("started-at-millis", startedAtMillis);
        yml.set("portal-x", portalX);
        yml.set("portal-z", portalZ);
        yml.set("border-overworld", overworldSize);
        yml.set("border-nether", netherSize);
        yml.set("border-end", endSize);

        File folder = plugin.getDataFolder();
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().severe("데이터 폴더를 만들 수 없습니다: " + folder);
            return;
        }
        File tmp = new File(folder, "data.yml.tmp");
        try {
            yml.save(tmp);
            try {
                Files.move(tmp.toPath(), dataFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                Files.move(tmp.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            plugin.getLogger().severe("data.yml 저장 실패: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    // 서버 시작 시
    // ---------------------------------------------------------------

    public void onEnable() {
        if (running) {
            applyBorders();
            refreshBarForAll();
            plugin.getLogger().info("진행 중인 게임을 불러왔습니다. (" + currentDay + "/" + totalDays + ")");
        }
    }

    // ---------------------------------------------------------------
    // 날짜 계산 (1초마다 호출)
    // ---------------------------------------------------------------

    public void tick() {
        if (!running) {
            return;
        }
        World overworld = getOverworld();
        if (overworld == null) {
            return;
        }
        long dayIndex = overworld.getFullTime() / TICKS_PER_DAY;
        if (dayIndex > lastDayIndex) {
            long diff = dayIndex - lastDayIndex;
            lastDayIndex = dayIndex;
            advanceDays((int) Math.min(diff, (long) totalDays));
        } else if (dayIndex < lastDayIndex) {
            // 관리자가 시간을 뒤로 돌린 경우: 날짜는 줄이지 않고 기준만 맞춥니다.
            lastDayIndex = dayIndex;
            save();
        }
    }

    private void advanceDays(int amount) {
        int before = currentDay;
        currentDay = Math.min(totalDays, currentDay + amount);
        if (currentDay != before) {
            updateBar();
            Bukkit.broadcast(Component.text("마인크래프트 " + currentDay + "일 차가 되었습니다! ("
                    + currentDay + "/" + totalDays + ")", NamedTextColor.GOLD));
        }
        if (currentDay >= totalDays && !finalDayAnnounced) {
            finalDayAnnounced = true;
            Bukkit.broadcast(Component.text(totalDays + "일 차에 도달했습니다!", NamedTextColor.LIGHT_PURPLE));
            plugin.getLogger().info("최종 날짜에 도달했습니다. (승리 이벤트는 7단계에서 구현 예정)");
        }
        save();
    }

    // ---------------------------------------------------------------
    // 게임 시작
    // ---------------------------------------------------------------

    public void startGame(CommandSender sender) {
        if (running) {
            sender.sendMessage(Component.text("이미 게임이 진행 중입니다. (현재 " + currentDay + "/" + totalDays
                    + ") 초기화하려면 /DragonEggSurvivor reset 을 사용하세요.", NamedTextColor.RED));
            return;
        }
        if (starting) {
            sender.sendMessage(Component.text("이미 시작 준비 중입니다. 잠시만 기다려 주세요.", NamedTextColor.RED));
            return;
        }
        World overworld = getOverworld();
        if (overworld == null) {
            sender.sendMessage(Component.text("오버월드를 찾을 수 없습니다.", NamedTextColor.RED));
            return;
        }

        starting = true;
        sender.sendMessage(Component.text("엔더 포탈 위치를 탐색합니다. 몇 초 걸릴 수 있습니다...", NamedTextColor.YELLOW));

        PortalFinder.find(plugin, overworld, result -> finishStart(sender, result));
    }

    private void finishStart(CommandSender sender, PortalFinder.Result result) {
        starting = false;

        if (!result.found()) {
            notifyAdmin(sender, "게임 시작이 취소되었습니다: " + result.message(), NamedTextColor.RED);
            return;
        }
        if (running) {
            return;
        }
        World overworld = getOverworld();
        if (overworld == null) {
            notifyAdmin(sender, "오버월드를 찾을 수 없어 시작을 취소했습니다.", NamedTextColor.RED);
            return;
        }

        FileConfiguration cfg = plugin.getConfig();
        totalDays = Math.max(2, cfg.getInt("game.total-days", 100));
        portalX = result.x();
        portalZ = result.z();
        overworldSize = cfg.getDouble("border.overworld-size", 1000);
        netherSize = cfg.getDouble("border.nether-size", 500);
        endSize = cfg.getDouble("border.end-size", 400);

        List<BorderBackup> backups = backupBorders();
        List<String> failedPlayers = new ArrayList<>();

        try {
            applyBorders();
            placePlayers(overworld, failedPlayers);

            lastDayIndex = overworld.getFullTime() / TICKS_PER_DAY;
            currentDay = 1;
            finalDayAnnounced = false;
            startedAtMillis = System.currentTimeMillis();
            running = true;
            save();
        } catch (Exception e) {
            restoreBorders(backups);
            running = false;
            currentDay = 0;
            plugin.getLogger().severe("게임 시작 중 오류: " + e);
            notifyAdmin(sender, "게임 시작 중 오류가 발생해 취소했습니다: " + e.getMessage(), NamedTextColor.RED);
            return;
        }

        refreshBarForAll();
        Bukkit.broadcast(Component.text("게임이 시작되었습니다! (1/" + totalDays + ")", NamedTextColor.GREEN));
        notifyAdmin(sender, "월드 중심: " + String.format("%.1f, %.1f", portalX, portalZ)
                + " (" + result.message() + ")", NamedTextColor.GRAY);

        for (String name : failedPlayers) {
            notifyAdmin(sender, name + " 님의 안전한 시작 위치를 찾지 못해 이동시키지 못했습니다.", NamedTextColor.RED);
        }
    }

    private void placePlayers(World world, List<String> failedPlayers) {
        FileConfiguration cfg = plugin.getConfig();
        double half = overworldSize / 2.0;
        double margin = cfg.getDouble("spawn.border-margin", 25);
        double minDistance = cfg.getDouble("spawn.min-distance", 150);
        int attempts = cfg.getInt("spawn.max-attempts-per-player", 80);
        double usableHalf = Math.max(10.0, half - margin);

        SpawnPlacer placer = new SpawnPlacer();
        List<Location> used = new ArrayList<>();

        for (Player player : new ArrayList<>(Bukkit.getOnlinePlayers())) {
            Location location = placer.findSafeLocation(world, portalX, portalZ, usableHalf, used, minDistance, attempts);
            if (location == null) {
                failedPlayers.add(player.getName());
                continue;
            }
            used.add(location);
            player.setFallDistance(0f);
            player.teleport(location);
        }
    }

    // ---------------------------------------------------------------
    // 초기화 / 설정 다시 불러오기
    // ---------------------------------------------------------------

    public void reset(CommandSender sender) {
        if (starting) {
            sender.sendMessage(Component.text("시작 준비 중에는 초기화할 수 없습니다.", NamedTextColor.RED));
            return;
        }
        running = false;
        currentDay = 0;
        lastDayIndex = 0L;
        finalDayAnnounced = false;
        startedAtMillis = 0L;
        save();

        if (bossBar != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.hideBossBar(bossBar);
            }
            bossBar = null;
        }
        for (World world : Bukkit.getWorlds()) {
            world.getWorldBorder().reset();
        }
        sender.sendMessage(Component.text("게임을 초기화했습니다. 월드보더도 기본값으로 되돌렸습니다.", NamedTextColor.YELLOW));
    }

    public void reload() {
        plugin.reloadConfig();
        if (!running) {
            totalDays = Math.max(2, plugin.getConfig().getInt("game.total-days", 100));
        }
    }

    // ---------------------------------------------------------------
    // 월드보더
    // ---------------------------------------------------------------

    private void applyBorders() {
        World overworld = getOverworld();
        if (overworld != null) {
            setBorder(overworld, portalX, portalZ, overworldSize);
        }
        World nether = findWorld(World.Environment.NETHER);
        if (nether != null) {
            setBorder(nether, portalX / 8.0, portalZ / 8.0, netherSize);
        }
        World end = findWorld(World.Environment.THE_END);
        if (end != null) {
            setBorder(end, 0.0, 0.0, endSize);
        }
    }

    private void setBorder(World world, double x, double z, double size) {
        WorldBorder border = world.getWorldBorder();
        border.setCenter(x, z);
        border.setSize(size);
    }

    private List<BorderBackup> backupBorders() {
        List<BorderBackup> list = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            WorldBorder border = world.getWorldBorder();
            list.add(new BorderBackup(world, border.getCenter(), border.getSize()));
        }
        return list;
    }

    private void restoreBorders(List<BorderBackup> backups) {
        for (BorderBackup backup : backups) {
            try {
                WorldBorder border = backup.world().getWorldBorder();
                border.setCenter(backup.center());
                border.setSize(backup.size());
            } catch (Exception e) {
                plugin.getLogger().warning("월드보더 복구 실패: " + backup.world().getName());
            }
        }
    }

    // ---------------------------------------------------------------
    // 보스바 (화면 위쪽 중앙 날짜 표시)
    // ---------------------------------------------------------------

    private void updateBar() {
        if (bossBar == null) {
            bossBar = BossBar.bossBar(Component.text(""), 1.0f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        }
        bossBar.name(Component.text(currentDay + "/" + totalDays, NamedTextColor.WHITE));
        float progress = (float) currentDay / (float) totalDays;
        bossBar.progress(Math.max(0.0f, Math.min(1.0f, progress)));
    }

    private void refreshBarForAll() {
        updateBar();
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showBossBar(bossBar);
        }
    }

    public void showBar(Player player) {
        if (running) {
            if (bossBar == null) {
                updateBar();
            }
            player.showBossBar(bossBar);
        }
    }

    // ---------------------------------------------------------------
    // 도우미
    // ---------------------------------------------------------------

    private void notifyAdmin(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
        plugin.getLogger().info(text);
    }

    private World getOverworld() {
        return findWorld(World.Environment.NORMAL);
    }

    private World findWorld(World.Environment environment) {
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == environment) {
                return world;
            }
        }
        return null;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isStarting() {
        return starting;
    }

    public int getCurrentDay() {
        return currentDay;
    }

    public int getTotalDays() {
        return totalDays;
    }

    public double getPortalX() {
        return portalX;
    }

    public double getPortalZ() {
        return portalZ;
    }

    public double getOverworldSize() {
        return overworldSize;
    }

    public double getNetherSize() {
        return netherSize;
    }

    public double getEndSize() {
        return endSize;
    }

    public long getStartedAtMillis() {
        return startedAtMillis;
    }
}