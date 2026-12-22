package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.util.Map;
import java.util.UUID;

/**
 * 드래곤 알의 소유권/위치를 관리합니다. 알은 항상 다음 중 정확히 한 상태입니다.
 *  - NONE : 아직 추적 중이 아님 (엔드 분수대의 알 블록 등)
 *  - HELD : 한 플레이어가 소지 중
 *  - BLOCK / ALTAR : 월드에 블록으로 놓여 있음 (6단계 제단에서 사용)
 */
public final class EggManager {

    public enum EggState { NONE, HELD, BLOCK, ALTAR }

    public enum AcquireResult { SUCCESS, ALREADY_HELD, NO_ROOM, NOT_ALLOWED }

    private final DragonEggSurvivor plugin;
    private final File dataFile;
    private final NamespacedKey idKey;

    private EggState state = EggState.NONE;
    private UUID eggId;
    private UUID holder;
    private UUID firstHolder;
    private String blockWorld;
    private int blockX;
    private int blockY;
    private int blockZ;

    private final Map<UUID, Long> lastWarnTime = new java.util.HashMap<>();

    public EggManager(DragonEggSurvivor plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "egg.yml");
        this.idKey = new NamespacedKey(plugin, "dragon_egg_id");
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
            state = EggState.valueOf(yml.getString("state", "NONE"));
        } catch (IllegalArgumentException e) {
            state = EggState.NONE;
        }
        eggId = parseUuid(yml.getString("egg-id"));
        holder = parseUuid(yml.getString("holder"));
        firstHolder = parseUuid(yml.getString("first-holder"));
        blockWorld = yml.getString("block.world");
        blockX = yml.getInt("block.x", 0);
        blockY = yml.getInt("block.y", 0);
        blockZ = yml.getInt("block.z", 0);
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("state", state.name());
        yml.set("egg-id", eggId == null ? null : eggId.toString());
        yml.set("holder", holder == null ? null : holder.toString());
        yml.set("first-holder", firstHolder == null ? null : firstHolder.toString());
        yml.set("block.world", blockWorld);
        yml.set("block.x", blockX);
        yml.set("block.y", blockY);
        yml.set("block.z", blockZ);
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

    // ---------------------------------------------------------------
    // 아이템 판별
    // ---------------------------------------------------------------

    private void ensureEggId() {
        if (eggId == null) {
            eggId = UUID.randomUUID();
            save();
        }
    }

    public ItemStack createEggItem() {
        ensureEggId();
        ItemStack item = new ItemStack(Material.DRAGON_EGG, 1);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, eggId.toString());
        item.setItemMeta(meta);
        return item;
    }

    /** 종류가 드래곤 알인 모든 아이템(진짜/가짜 구분 없이). */
    public boolean isAnyEgg(ItemStack item) {
        return item != null && item.getType() == Material.DRAGON_EGG && item.getAmount() > 0;
    }

    /** 현재 게임의 진짜 알(고유 번호가 일치)인지. */
    public boolean isTrueEgg(ItemStack item) {
        if (!isAnyEgg(item) || eggId == null || !item.hasItemMeta()) {
            return false;
        }
        String tag = item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        return eggId.toString().equals(tag);
    }

    // ---------------------------------------------------------------
    // 조회
    // ---------------------------------------------------------------

    public EggState getState() {
        return state;
    }

    public UUID getHolder() {
        return holder;
    }

    public UUID getFirstHolder() {
        return firstHolder;
    }

    public boolean isHolder(Player player) {
        return state == EggState.HELD && holder != null && holder.equals(player.getUniqueId());
    }

    public String describeBlockLocation() {
        if (blockWorld == null) {
            return "없음";
        }
        return blockWorld + " " + blockX + ", " + blockY + ", " + blockZ;
    }

    private boolean isTrackedBlock(Block block) {
        return blockWorld != null
                && block.getWorld().getName().equals(blockWorld)
                && block.getX() == blockX
                && block.getY() == blockY
                && block.getZ() == blockZ;
    }

    // ---------------------------------------------------------------
    // 획득 (알 블록 우클릭)
    // ---------------------------------------------------------------

    public AcquireResult tryAcquire(Player player, Block eggBlock) {
        if (state == EggState.HELD) {
            return AcquireResult.ALREADY_HELD;
        }
        if ((state == EggState.BLOCK || state == EggState.ALTAR) && !isTrackedBlock(eggBlock)) {
            return AcquireResult.NOT_ALLOWED;
        }
        if (player.getInventory().firstEmpty() == -1) {
            return AcquireResult.NO_ROOM;
        }

        ItemStack egg = createEggItem();
        eggBlock.setType(Material.AIR, false);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(egg);
        if (!leftover.isEmpty()) {
            // 지급 실패: 블록을 되돌리고 아무것도 바꾸지 않습니다.
            eggBlock.setType(Material.DRAGON_EGG, false);
            return AcquireResult.NO_ROOM;
        }

        state = EggState.HELD;
        holder = player.getUniqueId();
        if (firstHolder == null) {
            firstHolder = holder;
        }
        blockWorld = null;
        blockX = 0;
        blockY = 0;
        blockZ = 0;
        save();
        plugin.getLogger().info(player.getName() + " 님이 드래곤 알을 획득했습니다.");
        return AcquireResult.SUCCESS;
    }

    // ---------------------------------------------------------------
    // 무결성 점검 (1초마다 + 필요할 때 즉시)
    // ---------------------------------------------------------------

    public void requestIntegrityCheck() {
        Bukkit.getScheduler().runTask(plugin, this::tick);
    }

    public void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isDead()) {
                continue;
            }
            boolean hasTrueEgg = cleanIllegalEggs(player);
            if (isHolder(player) && !hasTrueEgg) {
                giveBack(player);
            }
        }
        verifyBlock();
    }

    /**
     * 플레이어의 가짜/중복 알을 제거하고, 보유자라면 진짜 알 1개만 남깁니다.
     * @return 이 플레이어가 합법적인 진짜 알을 가지고 있으면 true
     */
    private boolean cleanIllegalEggs(Player player) {
        boolean legit = isHolder(player);
        boolean kept = false;
        int removed = 0;

        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!isAnyEgg(item)) {
                continue;
            }
            if (legit && !kept && isTrueEgg(item)) {
                kept = true;
                if (item.getAmount() > 1) {
                    item.setAmount(1);
                    inventory.setItem(slot, item);
                }
                continue;
            }
            inventory.setItem(slot, null);
            removed++;
        }

        ItemStack cursor = player.getItemOnCursor();
        if (isAnyEgg(cursor)) {
            if (legit && !kept && isTrueEgg(cursor)) {
                kept = true;
                if (cursor.getAmount() > 1) {
                    cursor.setAmount(1);
                    player.setItemOnCursor(cursor);
                }
            } else {
                player.setItemOnCursor(null);
                removed++;
            }
        }

        if (removed > 0) {
            plugin.getLogger().warning(player.getName() + " 님의 가짜/중복 드래곤 알 " + removed + "개를 제거했습니다.");
            player.sendMessage(Component.text("유효하지 않은 드래곤 알이 제거되었습니다.", NamedTextColor.RED));
        }
        return kept;
    }

    /** 보유자의 알이 사라진 경우 다시 지급합니다. */
    private void giveBack(Player player) {
        ItemStack egg = createEggItem();
        PlayerInventory inventory = player.getInventory();
        Map<Integer, ItemStack> leftover = inventory.addItem(egg);
        if (leftover.isEmpty()) {
            warnPlayer(player, "드래곤 알이 인벤토리에서 사라져 다시 지급했습니다.");
            plugin.getLogger().warning(player.getName() + " 님의 사라진 드래곤 알을 다시 지급했습니다.");
            return;
        }
        // 빈 칸이 없으면 마지막 칸의 아이템을 발밑에 떨어뜨리고 그 자리에 알을 넣습니다.
        ItemStack displaced = inventory.getItem(35);
        if (displaced != null) {
            Item dropped = player.getWorld().dropItemNaturally(player.getLocation(), displaced);
            dropped.setPickupDelay(40);
        }
        inventory.setItem(35, egg);
        warnPlayer(player, "드래곤 알을 복구하기 위해 마지막 칸의 아이템을 발밑에 떨어뜨렸습니다.");
        plugin.getLogger().warning(player.getName() + " 님의 드래곤 알을 복구했습니다. (인벤토리 가득 참)");
    }

    /** 월드에 놓여 있어야 할 알 블록이 사라졌다면 되돌립니다. */
    private void verifyBlock() {
        if ((state != EggState.BLOCK && state != EggState.ALTAR) || blockWorld == null) {
            return;
        }
        World world = Bukkit.getWorld(blockWorld);
        if (world == null || !world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
            return;
        }
        Block block = world.getBlockAt(blockX, blockY, blockZ);
        if (block.getType() != Material.DRAGON_EGG) {
            block.setType(Material.DRAGON_EGG, false);
            plugin.getLogger().warning("사라진 드래곤 알 블록을 복구했습니다: " + describeBlockLocation());
        }
    }

    /**
     * 추적되지 않던 알 블록이 아이템으로 변하려 할 때(피스톤 파괴 등) 그 근처에 블록으로 되돌리고 추적을 시작합니다.
     */
    public void trackRecoveredBlock(Location nearLocation) {
        Block start = nearLocation.getBlock();
        for (int dy = 0; dy <= 3; dy++) {
            Block candidate = start.getRelative(0, dy, 0);
            if (candidate.getType().isAir()) {
                candidate.setType(Material.DRAGON_EGG, false);
                state = EggState.BLOCK;
                blockWorld = candidate.getWorld().getName();
                blockX = candidate.getX();
                blockY = candidate.getY();
                blockZ = candidate.getZ();
                save();
                plugin.getLogger().warning("추적되지 않던 드래곤 알 블록을 복구했습니다: " + describeBlockLocation());
                return;
            }
        }
        plugin.getLogger().severe("드래곤 알 블록을 복구할 빈 공간을 찾지 못했습니다: "
                + nearLocation.getBlockX() + ", " + nearLocation.getBlockY() + ", " + nearLocation.getBlockZ());
    }

    private void warnPlayer(Player player, String text) {
        long now = System.currentTimeMillis();
        Long last = lastWarnTime.get(player.getUniqueId());
        if (last != null && now - last < 3000L) {
            return;
        }
        lastWarnTime.put(player.getUniqueId(), now);
        player.sendMessage(Component.text(text, NamedTextColor.RED));
    }

    /** 제단 위에 알 블록이 놓였을 때 호출: 보유 상태를 해제하고 제단 위치를 새 위치로 기록합니다. */
    public void placeOnAltar(Block eggBlock) {
        state = EggState.ALTAR;
        holder = null;
        blockWorld = eggBlock.getWorld().getName();
        blockX = eggBlock.getX();
        blockY = eggBlock.getY();
        blockZ = eggBlock.getZ();
        save();
    }

    /** 제단 구조가 제거되었지만 알 블록은 그 자리에 남겨 둘 때 호출합니다. */
    public void convertAltarToPlainBlock() {
        if (state == EggState.ALTAR) {
            state = EggState.BLOCK;
            save();
        }
    }

    /** 클릭한 블록이 추적 중인 알 블록 위치와 같은지 */
    public boolean isTracked(Block block) {
        return isTrackedBlock(block);
    }

    /** 관리자용: 해당 블록에 알 블록을 놓고 추적을 시작합니다. 보유자가 있으면 실패합니다. */
    public boolean adminSpawnBlock(Block block) {
        if (state == EggState.HELD) {
            return false;
        }
        removeTrackedBlock();
        block.setType(Material.DRAGON_EGG, false);
        state = EggState.BLOCK;
        holder = null;
        blockWorld = block.getWorld().getName();
        blockX = block.getX();
        blockY = block.getY();
        blockZ = block.getZ();
        save();
        return true;
    }

    private void removeTrackedBlock() {
        if ((state == EggState.BLOCK || state == EggState.ALTAR) && blockWorld != null) {
            World world = Bukkit.getWorld(blockWorld);
            if (world != null) {
                Block block = world.getBlockAt(blockX, blockY, blockZ);
                if (block.getType() == Material.DRAGON_EGG) {
                    block.setType(Material.AIR, false);
                }
            }
        }
    }

    /**
     * 관리자용: 알 상태를 완전히 초기화합니다.
     * 새 고유 번호가 생기므로 기존에 있던 알 아이템은 모두 가짜가 되어 1초 안에 제거됩니다.
     */
    public void resetAll() {
        removeTrackedBlock();
        state = EggState.NONE;
        holder = null;
        firstHolder = null;
        blockWorld = null;
        blockX = 0;
        blockY = 0;
        blockZ = 0;
        eggId = UUID.randomUUID();
        save();
    }
}