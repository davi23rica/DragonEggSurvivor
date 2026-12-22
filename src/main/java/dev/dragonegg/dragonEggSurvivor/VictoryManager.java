package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 100일 차 승리 이벤트.
 *  - 날짜가 최종일이 되고 알 보유자가 온라인이면 시작
 *  - 모든 플레이어를 승리자에게 모으고, 승리자는 (투명 좌석 + 드래곤 모델)을 타고 날아다님
 *  - 드래곤에 닿거나 승리자에게 죽은 플레이어는 관전 모드
 */
public final class VictoryManager {

    public enum Phase { NONE, ACTIVE, ENDED }

    private static final String ADMIN_PERMISSION = "dragoneggsurvivor.admin";

    private final DragonEggSurvivor plugin;
    private final GameManager game;
    private final EggManager eggs;
    private final AltarManager altars;
    private final File dataFile;
    private final Random random = new Random();

    private Phase phase = Phase.NONE;
    private UUID winner;
    private final Set<UUID> participants = new HashSet<>();
    private final Set<UUID> eliminated = new HashSet<>();
    private final Set<UUID> pendingRelease = new HashSet<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();

    private ArmorStand seat;
    private EnderDragon dragon;
    private long tickCounter = 0L;
    private long lastWarnMillis = 0L;

    public VictoryManager(DragonEggSurvivor plugin, GameManager game, EggManager eggs, AltarManager altars) {
        this.plugin = plugin;
        this.game = game;
        this.eggs = eggs;
        this.altars = altars;
        this.dataFile = new File(plugin.getDataFolder(), "victory.yml");
    }

    // ---------------------------------------------------------------
    // 설정 도우미
    // ---------------------------------------------------------------

    private double cfgD(String path, double def) {
        return plugin.getConfig().getDouble(path, def);
    }

    private int cfgI(String path, int def) {
        return plugin.getConfig().getInt(path, def);
    }

    private boolean cfgB(String path, boolean def) {
        return plugin.getConfig().getBoolean(path, def);
    }

    // ---------------------------------------------------------------
    // 저장 / 불러오기
    // ---------------------------------------------------------------

    public void load() {
        if (!dataFile.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        try {
            phase = Phase.valueOf(yml.getString("phase", "NONE"));
        } catch (IllegalArgumentException e) {
            phase = Phase.NONE;
        }
        winner = parseUuid(yml.getString("winner"));
        readSet(yml.getStringList("participants"), participants);
        readSet(yml.getStringList("eliminated"), eliminated);
        readSet(yml.getStringList("pending-release"), pendingRelease);
        if (phase != Phase.NONE) {
            plugin.getLogger().info("승리 이벤트 상태를 불러왔습니다: " + phase);
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("phase", phase.name());
        yml.set("winner", winner == null ? null : winner.toString());
        yml.set("participants", toStrings(participants));
        yml.set("eliminated", toStrings(eliminated));
        yml.set("pending-release", toStrings(pendingRelease));
        AtomicYaml.save(yml, dataFile, plugin.getLogger());
    }

    private static UUID parseUuid(String text) {
        if (text == null) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void readSet(List<String> source, Set<UUID> target) {
        for (String text : source) {
            UUID id = parseUuid(text);
            if (id != null) {
                target.add(id);
            }
        }
    }

    private static List<String> toStrings(Set<UUID> set) {
        List<String> list = new ArrayList<>();
        for (UUID id : set) {
            list.add(id.toString());
        }
        return list;
    }

    // ---------------------------------------------------------------
    // 조회
    // ---------------------------------------------------------------

    public Phase getPhase() {
        return phase;
    }

    public boolean isActive() {
        return phase == Phase.ACTIVE;
    }

    public boolean isWinner(Player player) {
        return winner != null && winner.equals(player.getUniqueId());
    }

    public boolean isEliminated(UUID id) {
        return eliminated.contains(id);
    }

    public boolean isVictoryDragon(Entity entity) {
        return dragon != null && entity != null && dragon.getUniqueId().equals(entity.getUniqueId());
    }

    private Player winnerPlayer() {
        return winner == null ? null : Bukkit.getPlayer(winner);
    }

    public Location winnerLocation() {
        Player w = winnerPlayer();
        return w == null ? null : w.getLocation();
    }

    private String nameOf(UUID id) {
        if (id == null) {
            return "없음";
        }
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name == null ? "알 수 없음" : name;
    }

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        lines.add("이벤트 상태: " + phase);
        lines.add("승리자: " + nameOf(winner));
        lines.add("도전자 " + participants.size() + "명 / 탈락 " + eliminated.size() + "명");
        return lines;
    }

    // ---------------------------------------------------------------
    // 매 틱 실행
    // ---------------------------------------------------------------

    public void tick() {
        tickCounter++;

        if (phase == Phase.NONE) {
            if (tickCounter % 20L == 0L) {
                checkTrigger();
            }
            return;
        }
        if (phase != Phase.ACTIVE) {
            return;
        }

        Player w = winnerPlayer();
        if (w == null || w.isDead()) {
            removeDragonEntities();
            return;
        }

        ensureDragon(w);
        controlDragon(w);

        int interval = Math.max(1, cfgI("victory.dragon.destroy.interval-ticks", 2));
        if (cfgB("victory.dragon.destroy.enabled", true) && tickCounter % interval == 0L) {
            destroyBlocks();
        }
        hitPlayers();

        if (tickCounter % 20L == 0L) {
            checkAutoEnd();
        }
    }

    // ---------------------------------------------------------------
    // 시작 조건 확인 (1초마다)
    // ---------------------------------------------------------------

    private void checkTrigger() {
        if (!game.isRunning() || game.getCurrentDay() < game.getTotalDays()) {
            return;
        }

        if (eggs.getState() == EggManager.EggState.HELD && eggs.getHolder() != null) {
            Player holder = Bukkit.getPlayer(eggs.getHolder());
            if (holder != null && !holder.isDead()) {
                start(holder);
                return;
            }
            warnAdmins("최종 날짜에 도달했지만 드래곤 알 보유자가 오프라인입니다. 접속하면 승리 이벤트가 시작됩니다.");
            return;
        }
        warnAdmins("최종 날짜에 도달했지만 드래곤 알 보유자가 없습니다. (알 상태: " + eggs.getState()
                + ") 누군가 알을 얻으면 승리 이벤트가 시작됩니다.");
    }

    private void warnAdmins(String text) {
        long now = System.currentTimeMillis();
        if (now - lastWarnMillis < 600_000L) {
            return;
        }
        lastWarnMillis = now;
        plugin.getLogger().warning(text);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission(ADMIN_PERMISSION)) {
                player.sendMessage(Component.text(text, NamedTextColor.RED));
            }
        }
    }

    // ---------------------------------------------------------------
    // 이벤트 시작
    // ---------------------------------------------------------------

    public boolean start(Player w) {
        if (phase != Phase.NONE) {
            return false;
        }
        phase = Phase.ACTIVE;
        winner = w.getUniqueId();
        participants.clear();
        eliminated.clear();
        lastHit.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getUniqueId().equals(winner)) {
                participants.add(player.getUniqueId());
            }
        }
        save();
        plugin.getLogger().info("승리 이벤트를 시작합니다. 승리자: " + w.getName());

        announce(w);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getUniqueId().equals(winner) && !player.isDead()) {
                teleportNear(player, w.getLocation());
            }
        }
        ensureDragon(w);
        return true;
    }

    private void announce(Player w) {
        String name = w.getName();
        Bukkit.broadcast(Component.text("100일이 지났습니다! 드래곤 알의 주인: " + name, NamedTextColor.GOLD));
        Title title = Title.title(
                Component.text(name + " 승리!", NamedTextColor.GOLD),
                Component.text("드래곤 알의 주인이 하늘을 지배합니다", NamedTextColor.LIGHT_PURPLE),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofSeconds(1)));
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showTitle(title);
        }
    }

    private void teleportNear(Player player, Location center) {
        double radius = Math.max(3.0, cfgD("victory.teleport-radius", 6.0));
        double angle = random.nextDouble() * Math.PI * 2.0;
        double distance = 2.0 + random.nextDouble() * (radius - 2.0);
        Location target = center.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);

        Block feet = target.getBlock();
        Block head = feet.getRelative(BlockFace.UP);
        if (!feet.isPassable() || !head.isPassable()) {
            target = center.clone();
        }
        player.setFallDistance(0f);
        player.teleport(target);
    }

    // ---------------------------------------------------------------
    // 드래곤 + 좌석
    // ---------------------------------------------------------------

    private void ensureDragon(Player w) {
        boolean missing = seat == null || !seat.isValid() || dragon == null || !dragon.isValid()
                || !seat.getWorld().equals(w.getWorld());
        if (missing) {
            removeDragonEntities();
            spawnPair(w);
        } else if (!seat.getPassengers().contains(w)) {
            seat.addPassenger(w);
        }
    }

    private void spawnPair(Player w) {
        World world = w.getWorld();
        Location location = w.getLocation().clone();
        double offset = cfgD("victory.dragon.rider-offset", 2.0);

        ArmorStand newSeat = world.spawn(location, ArmorStand.class, stand -> {
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setSmall(true);
            stand.setBasePlate(false);
            stand.setSilent(true);
            stand.setCollidable(false);
            stand.setPersistent(false);
        });

        Location dragonLocation = location.clone().subtract(0, offset, 0);
        EnderDragon newDragon = world.spawn(dragonLocation, EnderDragon.class, d -> {
            d.setInvulnerable(true);
            d.setPersistent(false);
            d.setRemoveWhenFarAway(false);
            d.setPhase(EnderDragon.Phase.HOVER);
        });

        seat = newSeat;
        dragon = newDragon;
        newSeat.addPassenger(w);
    }

    private void removeDragonEntities() {
        if (seat != null) {
            seat.eject();
            seat.remove();
            seat = null;
        }
        if (dragon != null) {
            dragon.remove();
            dragon = null;
        }
    }

    /** 승리자의 시선과 키 입력으로 좌석을 움직이고, 드래곤 모델이 따라가게 합니다. */
    private void controlDragon(Player w) {
        if (seat == null || !seat.isValid() || dragon == null || !dragon.isValid()) {
            return;
        }
        // Shift로 내려도 다시 태웁니다.
        if (!seat.getPassengers().contains(w)) {
            seat.addPassenger(w);
        }

        Input input = w.getCurrentInput();
        Vector direction = w.getLocation().getDirection();
        Vector move = new Vector(0, 0, 0);

        if (input.isForward()) {
            move.add(direction);
        }
        if (input.isBackward()) {
            move.subtract(direction);
        }
        Vector right = new Vector(-direction.getZ(), 0, direction.getX());
        if (right.lengthSquared() > 1.0E-6) {
            right.normalize();
            if (input.isRight()) {
                move.add(right);
            }
            if (input.isLeft()) {
                move.subtract(right);
            }
        }
        if (input.isJump()) {
            move.add(new Vector(0, 1, 0));
        }
        if (input.isSneak()) {
            move.subtract(new Vector(0, 1, 0));
        }

        double speed = cfgD("victory.dragon.speed", 0.8);
        if (input.isSprint()) {
            speed *= cfgD("victory.dragon.sprint-multiplier", 2.0);
        }
        if (move.lengthSquared() > 1.0E-6) {
            move.normalize().multiply(speed);
        } else {
            move.zero();
        }

        // 월드보더와 높이 제한 밖으로 나가지 않게 합니다.
        Location seatLocation = seat.getLocation();
        World world = seatLocation.getWorld();
        Location next = seatLocation.clone().add(move);
        if (!world.getWorldBorder().isInside(next)
                || next.getY() < world.getMinHeight() - 20
                || next.getY() > world.getMaxHeight() + 100) {
            move.zero();
        }
        seat.setVelocity(move);

        // 드래곤 모델이 좌석을 따라다닙니다.
        double offset = cfgD("victory.dragon.rider-offset", 2.0);
        Location dragonLocation = seat.getLocation().clone().subtract(0, offset, 0);
        dragonLocation.setYaw(w.getLocation().getYaw() + (float) cfgD("victory.dragon.yaw-offset", 180.0));
        dragonLocation.setPitch(0f);
        dragon.teleport(dragonLocation);
    }

    // ---------------------------------------------------------------
    // 블록 파괴
    // ---------------------------------------------------------------

    private void destroyBlocks() {
        if (seat == null || !seat.isValid()) {
            return;
        }
        Location center = seat.getLocation();
        World world = center.getWorld();
        WorldBorder border = world.getWorldBorder();

        int radius = Math.max(1, cfgI("victory.dragon.destroy.radius", 6));
        int maxBlocks = Math.max(1, cfgI("victory.dragon.destroy.max-blocks-per-run", 200));
        int radiusSquared = radius * radius;
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int destroyed = 0;

        for (int dx = -radius; dx <= radius && destroyed < maxBlocks; dx++) {
            for (int dy = -radius; dy <= radius && destroyed < maxBlocks; dy++) {
                for (int dz = -radius; dz <= radius && destroyed < maxBlocks; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radiusSquared) {
                        continue;
                    }
                    int x = cx + dx;
                    int y = cy + dy;
                    int z = cz + dz;
                    if (y < world.getMinHeight() || y >= world.getMaxHeight()) {
                        continue;
                    }
                    if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                        continue;
                    }
                    Block block = world.getBlockAt(x, y, z);
                    Material type = block.getType();
                    if (type.isAir() || block.isLiquid() || type == Material.DRAGON_EGG) {
                        continue;
                    }
                    if (type.getHardness() < 0) {
                        continue; // 기반암, 포탈 등 부술 수 없는 블록
                    }
                    if (altars.isProtected(block)) {
                        continue;
                    }
                    if (!border.isInside(block.getLocation())) {
                        continue;
                    }
                    if (block.getState() instanceof Container) {
                        block.breakNaturally(); // 보관함은 아이템이 사라지지 않게 떨어뜨립니다.
                    } else {
                        block.setType(Material.AIR, false);
                    }
                    destroyed++;
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // 드래곤 접촉 피해
    // ---------------------------------------------------------------

    private void hitPlayers() {
        if (seat == null || !seat.isValid() || dragon == null || !dragon.isValid()) {
            return;
        }
        Location center = seat.getLocation();
        double radius = cfgD("victory.dragon.hit-radius", 7.0);
        double radiusSquared = radius * radius;
        double damage = cfgD("victory.dragon.hit-damage", 8.0);
        int cooldown = Math.max(1, cfgI("victory.dragon.hit-cooldown-ticks", 10));

        for (Player player : center.getWorld().getPlayers()) {
            UUID id = player.getUniqueId();
            if (id.equals(winner) || eliminated.contains(id)) {
                continue;
            }
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (player.getLocation().distanceSquared(center) > radiusSquared) {
                continue;
            }
            Long last = lastHit.get(id);
            if (last != null && tickCounter - last < cooldown) {
                continue;
            }
            lastHit.put(id, tickCounter);
            player.damage(damage, dragon);
        }
    }

    // ---------------------------------------------------------------
    // 탈락 / 관전 전환
    // ---------------------------------------------------------------

    /** 승리자 또는 드래곤에게 죽었는지 */
    public boolean isWinnerSideKill(DamageSource source, Player victim) {
        if (matchesWinnerSide(source.getCausingEntity()) || matchesWinnerSide(source.getDirectEntity())) {
            return true;
        }
        Player killer = victim.getKiller();
        return killer != null && winner != null && killer.getUniqueId().equals(winner);
    }

    private boolean matchesWinnerSide(Entity entity) {
        if (entity == null) {
            return false;
        }
        UUID id = entity.getUniqueId();
        if (winner != null && winner.equals(id)) {
            return true;
        }
        return dragon != null && dragon.getUniqueId().equals(id);
    }

    public void eliminate(Player victim) {
        if (phase != Phase.ACTIVE) {
            return;
        }
        UUID id = victim.getUniqueId();
        if (id.equals(winner)) {
            return;
        }
        if (eliminated.add(id)) {
            participants.add(id);
            save();
            plugin.getLogger().info(victim.getName() + " 님이 탈락했습니다. (관전 모드로 전환 예정)");
        }
    }

    /** 이미 관전 모드면 아무것도 하지 않으므로, 여러 번 호출되어도 한 번만 적용됩니다. */
    public void applySpectatorLater(Player player) {
        UUID id = player.getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!eliminated.contains(id) || !player.isOnline()) {
                return;
            }
            if (player.getGameMode() != GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SPECTATOR);
            }
        });
    }

    private void checkAutoEnd() {
        if (!cfgB("victory.auto-end", true) || participants.isEmpty()) {
            return;
        }
        if (eliminated.containsAll(participants)) {
            finish();
        }
    }

    private void finish() {
        if (phase != Phase.ACTIVE) {
            return;
        }
        phase = Phase.ENDED;
        save();
        Bukkit.broadcast(Component.text("모든 도전자가 쓰러졌습니다! 최종 승리자: " + nameOf(winner), NamedTextColor.GOLD));
        Bukkit.getScheduler().runTaskLater(plugin, this::removeDragonEntities, 200L);
    }

    // ---------------------------------------------------------------
    // 접속 처리
    // ---------------------------------------------------------------

    public void onJoin(Player player) {
        UUID id = player.getUniqueId();

        // 이벤트 초기화 때 오프라인이던 탈락자는 접속하면 관전 모드를 풀어 줍니다.
        if (pendingRelease.remove(id)) {
            save();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && player.getGameMode() == GameMode.SPECTATOR) {
                    player.setGameMode(GameMode.SURVIVAL);
                }
            });
        }

        if (phase == Phase.NONE || id.equals(winner)) {
            return; // 승리자는 tick()에서 드래곤이 다시 만들어집니다.
        }

        if (participants.add(id)) {
            save();
        }
        if (eliminated.contains(id)) {
            applySpectatorLater(player);
            return;
        }
        if (phase == Phase.ACTIVE) {
            Player w = winnerPlayer();
            if (w != null) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline() && !player.isDead()) {
                        teleportNear(player, w.getLocation());
                    }
                });
            }
        }
    }

    // ---------------------------------------------------------------
    // 초기화 (관리자)
    // ---------------------------------------------------------------

    public void reset() {
        removeDragonEntities();

        List<UUID> toRelease = new ArrayList<>(eliminated);
        phase = Phase.NONE;
        winner = null;
        participants.clear();
        eliminated.clear();
        lastHit.clear();

        for (UUID id : toRelease) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                pendingRelease.add(id);
            } else if (player.getGameMode() == GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SURVIVAL);
            }
        }
        save();
    }
}