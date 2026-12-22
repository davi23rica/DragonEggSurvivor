package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 드래곤 알 보유자의 발자국 시스템.
 *  - 걷기, 점프, 낙하, 비행, 수영, 탑승, 파묻힌 상태 모두 기록합니다.
 *  - 기록/유지/삭제/밤 숨김/저장은 항상 동작합니다.
 *  - 화면 표시(ItemDisplay)는 config의 footprints.render.enabled 가 true일 때만 합니다. (리소스팩 필요)
 */
public final class FootprintManager implements Listener {

    private static final class Footprint {
        final String world;
        final double x;
        final double y;
        final double z;
        final float yaw;
        final long created;
        ItemDisplay entity;

        Footprint(String world, double x, double y, double z, float yaw, long created) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.created = created;
        }

        int chunkX() {
            return ((int) Math.floor(x)) >> 4;
        }

        int chunkZ() {
            return ((int) Math.floor(z)) >> 4;
        }
    }

    private final DragonEggSurvivor plugin;
    private final EggManager eggs;
    private final File dataFile;

    private final Deque<Footprint> all = new ArrayDeque<>();
    private final Map<String, List<Footprint>> byChunk = new HashMap<>();

    private Location lastLocation;
    private boolean leftFoot = true;
    private boolean dirty = false;
    private boolean nightKnown = false;
    private boolean lastNight = false;

    public FootprintManager(DragonEggSurvivor plugin, EggManager eggs) {
        this.plugin = plugin;
        this.eggs = eggs;
        this.dataFile = new File(plugin.getDataFolder(), "footprints.dat");
    }

    public int count() {
        return all.size();
    }

    // ---------------------------------------------------------------
    // 설정 도우미
    // ---------------------------------------------------------------

    private boolean cfgBool(String path, boolean def) {
        return plugin.getConfig().getBoolean(path, def);
    }

    private double cfgDouble(String path, double def) {
        return plugin.getConfig().getDouble(path, def);
    }

    private int cfgInt(String path, int def) {
        return plugin.getConfig().getInt(path, def);
    }

    private World overworld() {
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == World.Environment.NORMAL) {
                return world;
            }
        }
        return null;
    }

    private long clockNow() {
        World overworld = overworld();
        return overworld == null ? 0L : overworld.getFullTime();
    }

    private boolean isNight(World overworld) {
        long time = overworld.getTime();
        int start = cfgInt("footprints.night-start", 13000);
        int end = cfgInt("footprints.night-end", 23000);
        if (start <= end) {
            return time >= start && time < end;
        }
        return time >= start || time < end;
    }

    private static String chunkKey(String world, int cx, int cz) {
        return world + ":" + cx + ":" + cz;
    }

    // ---------------------------------------------------------------
    // 저장 / 불러오기 (한 줄 = 발자국 하나)
    // ---------------------------------------------------------------

    public void load() {
        if (!dataFile.exists()) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(dataFile.toPath(), StandardCharsets.UTF_8);
            for (String line : lines) {
                String[] parts = line.split(";");
                if (parts.length != 6) {
                    continue;
                }
                try {
                    Footprint fp = new Footprint(parts[0],
                            Double.parseDouble(parts[1]),
                            Double.parseDouble(parts[2]),
                            Double.parseDouble(parts[3]),
                            Float.parseFloat(parts[4]),
                            Long.parseLong(parts[5]));
                    add(fp);
                } catch (NumberFormatException ignored) {
                    // 깨진 줄은 건너뜁니다.
                }
            }
            plugin.getLogger().info("발자국 " + all.size() + "개를 불러왔습니다.");
        } catch (IOException e) {
            plugin.getLogger().severe("footprints.dat 읽기 실패: " + e.getMessage());
        }
    }

    public void save() {
        if (!dirty) {
            return;
        }
        List<String> lines = new ArrayList<>(all.size());
        for (Footprint f : all) {
            lines.add(f.world + ";" + f.x + ";" + f.y + ";" + f.z + ";" + f.yaw + ";" + f.created);
        }
        File folder = plugin.getDataFolder();
        if (!folder.exists() && !folder.mkdirs()) {
            return;
        }
        File tmp = new File(folder, "footprints.dat.tmp");
        try {
            Files.write(tmp.toPath(), lines, StandardCharsets.UTF_8);
            try {
                Files.move(tmp.toPath(), dataFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                Files.move(tmp.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (IOException e) {
            plugin.getLogger().severe("footprints.dat 저장 실패: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    // 추가 / 제거
    // ---------------------------------------------------------------

    private void add(Footprint fp) {
        all.addLast(fp);
        byChunk.computeIfAbsent(chunkKey(fp.world, fp.chunkX(), fp.chunkZ()), k -> new ArrayList<>()).add(fp);
    }

    /** 이미 deque에서 꺼낸 발자국을 정리합니다. */
    private void detach(Footprint fp) {
        despawn(fp);
        List<Footprint> list = byChunk.get(chunkKey(fp.world, fp.chunkX(), fp.chunkZ()));
        if (list != null) {
            list.remove(fp);
            if (list.isEmpty()) {
                byChunk.remove(chunkKey(fp.world, fp.chunkX(), fp.chunkZ()));
            }
        }
        dirty = true;
    }

    private void despawn(Footprint fp) {
        if (fp.entity != null) {
            fp.entity.remove();
            fp.entity = null;
        }
    }

    // ---------------------------------------------------------------
    // 기록 (0.25초마다)
    // ---------------------------------------------------------------

    public void recordTick() {
        if (!cfgBool("footprints.enabled", true)) {
            return;
        }
        if (eggs.getState() != EggManager.EggState.HELD || eggs.getHolder() == null) {
            lastLocation = null;
            return;
        }
        Player holder = Bukkit.getPlayer(eggs.getHolder());
        if (holder == null || holder.isDead() || holder.getGameMode() == GameMode.SPECTATOR) {
            lastLocation = null;
            return;
        }

        Location current = holder.getLocation();
        if (lastLocation == null || lastLocation.getWorld() != current.getWorld()) {
            lastLocation = current.clone();
            return;
        }

        double dx = current.getX() - lastLocation.getX();
        double dy = current.getY() - lastLocation.getY();
        double dz = current.getZ() - lastLocation.getZ();
        // 위아래 이동(점프, 낙하, 잠수)도 거리에 포함합니다.
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance < cfgDouble("footprints.step-distance", 1.2)) {
            return;
        }

        // 수직으로만 움직였다면 바라보는 방향을 사용합니다.
        double flat = Math.sqrt(dx * dx + dz * dz);
        float yaw = flat < 0.1 ? current.getYaw() : (float) Math.toDegrees(Math.atan2(-dx, dz));
        double radians = Math.toRadians(yaw);
        double nx = -Math.sin(radians);
        double nz = Math.cos(radians);
        double side = leftFoot ? 1.0 : -1.0;
        leftFoot = !leftFoot;
        double offset = 0.18;

        double px = current.getX() + (-nz) * side * offset;
        double pz = current.getZ() + nx * side * offset;
        double py = current.getY() + 0.02;

        // 눈, 영혼 모래 등에 발이 살짝 파묻히면 블록 윗면에 표시합니다.
        Block feet = current.getBlock();
        if (!feet.isPassable() || feet.getType() == Material.SNOW) {
            double top = feet.getBoundingBox().getMaxY();
            if (top > current.getY()) {
                py = top + 0.02;
            }
        }

        Footprint fp = new Footprint(current.getWorld().getName(), px, py, pz, yaw, clockNow());
        add(fp);
        dirty = true;

        int max = Math.max(100, cfgInt("footprints.max-total", 20000));
        while (all.size() > max) {
            detach(all.pollFirst());
        }

        render(fp);
        lastLocation = current.clone();
    }

    // ---------------------------------------------------------------
    // 1초마다: 만료 삭제 + 밤/낮 전환
    // ---------------------------------------------------------------

    public void tick() {
        World overworld = overworld();
        if (overworld == null) {
            return;
        }

        long now = overworld.getFullTime();
        long lifetime = (long) (cfgDouble("footprints.lifetime-days", 5.0) * 24000.0);
        while (!all.isEmpty() && now - all.peekFirst().created >= lifetime) {
            detach(all.pollFirst());
        }

        boolean night = isNight(overworld);
        if (!nightKnown || night != lastNight) {
            nightKnown = true;
            lastNight = night;
            if (night) {
                for (Footprint fp : all) {
                    if (fp.world.equals(overworld.getName())) {
                        despawn(fp);
                    }
                }
            } else {
                renderAll();
            }
        }
    }

    // ---------------------------------------------------------------
    // 표시 (리소스팩이 준비되어 render.enabled 가 true일 때만)
    // ---------------------------------------------------------------

    public void renderAll() {
        for (Footprint fp : all) {
            render(fp);
        }
    }

    private void render(Footprint fp) {
        if (!cfgBool("footprints.render.enabled", false) || fp.entity != null) {
            return;
        }
        World world = Bukkit.getWorld(fp.world);
        if (world == null || !world.isChunkLoaded(fp.chunkX(), fp.chunkZ())) {
            return;
        }
        if (world.getEnvironment() == World.Environment.NORMAL && nightKnown && lastNight) {
            return;
        }

        ItemStack item = buildItem();
        float scale = (float) cfgDouble("footprints.render.scale", 0.5);
        Quaternionf rotation = new Quaternionf()
                .rotateY((float) Math.toRadians(180.0 - fp.yaw))
                .rotateX((float) Math.toRadians(-90.0));
        Transformation transformation = new Transformation(
                new Vector3f(0f, 0f, 0f),
                rotation,
                new Vector3f(scale, scale, scale),
                new Quaternionf());

        Location location = new Location(world, fp.x, fp.y, fp.z);
        fp.entity = world.spawn(location, ItemDisplay.class, display -> {
            display.setItemStack(item);
            display.setBillboard(Display.Billboard.FIXED);
            display.setTransformation(transformation);
            display.setPersistent(false);
        });
    }

    private ItemStack buildItem() {
        ItemStack item = new ItemStack(Material.PAPER);
        String model = plugin.getConfig().getString("footprints.render.item-model", "dragoneggsurvivor:footprint");
        NamespacedKey key = model == null ? null : NamespacedKey.fromString(model);
        if (key != null) {
            ItemMeta meta = item.getItemMeta();
            meta.setItemModel(key);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ---------------------------------------------------------------
    // 청크 로드/언로드에 맞춰 표시 엔티티 생성/제거
    // ---------------------------------------------------------------

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        final String worldName = event.getWorld().getName();
        final int cx = event.getChunk().getX();
        final int cz = event.getChunk().getZ();
        // 청크 로딩이 끝난 다음 틱에 엔티티를 만듭니다.
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<Footprint> list = byChunk.get(chunkKey(worldName, cx, cz));
            if (list != null) {
                for (Footprint fp : new ArrayList<>(list)) {
                    render(fp);
                }
            }
        });
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        List<Footprint> list = byChunk.get(chunkKey(event.getWorld().getName(),
                event.getChunk().getX(), event.getChunk().getZ()));
        if (list != null) {
            for (Footprint fp : list) {
                despawn(fp);
            }
        }
    }

    /** 관리자용: 저장된 발자국을 모두 지웁니다. */
    public void clear() {
        for (Footprint fp : all) {
            despawn(fp);
        }
        all.clear();
        byChunk.clear();
        lastLocation = null;
        dirty = true;
        save();
    }
}