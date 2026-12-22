package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;

/**
 * 드래곤 알의 "아이템화"와 "보관"을 막고, 우클릭 획득/설치를 처리합니다.
 */
public final class EggListener implements Listener {

    private final DragonEggSurvivor plugin;
    private final EggManager eggs;

    public EggListener(DragonEggSurvivor plugin, EggManager eggs) {
        this.plugin = plugin;
        this.eggs = eggs;
    }

    private void tell(Player player, String text) {
        player.sendMessage(Component.text(text, NamedTextColor.RED));
    }

    private boolean holdingEgg(Player player) {
        return eggs.isAnyEgg(player.getInventory().getItemInMainHand())
                || eggs.isAnyEgg(player.getInventory().getItemInOffHand());
    }

    // ---------------------------------------------------------------
    // 우클릭 획득 / 좌클릭 순간이동 방지
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        Action action = event.getAction();
        Player player = event.getPlayer();

        if (block != null && block.getType() == Material.DRAGON_EGG) {
            if (action == Action.LEFT_CLICK_BLOCK) {
                event.setCancelled(true);
                return;
            }
            if (action == Action.RIGHT_CLICK_BLOCK) {
                event.setCancelled(true);
                if (event.getHand() != EquipmentSlot.HAND) {
                    return;
                }
                EggManager.AcquireResult result = eggs.tryAcquire(player, block);
                switch (result) {
                    case SUCCESS -> player.sendMessage(Component.text("드래곤 알을 획득했습니다!", NamedTextColor.LIGHT_PURPLE));
                    case ALREADY_HELD -> tell(player, "이미 다른 플레이어가 드래곤 알을 가지고 있습니다.");
                    case NO_ROOM -> tell(player, "인벤토리에 빈 칸이 필요합니다.");
                    case NOT_ALLOWED -> tell(player, "이 드래곤 알은 획득할 수 없습니다.");
                }
                return;
            }
        }

        // 알을 들고 있을 때 아이템을 "넣을 수 있는" 블록 상호작용 차단
        if (action == Action.RIGHT_CLICK_BLOCK && block != null && holdingEgg(player) && isStorageLike(block)) {
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);
            tell(player, "드래곤 알은 보관할 수 없습니다.");
        }
    }

    private boolean isStorageLike(Block block) {
        Material type = block.getType();
        return type == Material.DECORATED_POT
                || type == Material.LECTERN
                || type == Material.JUKEBOX
                || type == Material.CHISELED_BOOKSHELF
                || type.name().contains("SHELF");
    }

    // ---------------------------------------------------------------
    // 알 블록 보호 (아이템화 원인 차단)
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (event.getBlock().getType() == Material.DRAGON_EGG) {
            event.setCancelled(true);
            tell(event.getPlayer(), "드래곤 알은 부술 수 없습니다. 우클릭으로 획득하세요.");
        }
    }

    /** 알 블록의 순간이동 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFromTo(BlockFromToEvent event) {
        if (event.getBlock().getType() == Material.DRAGON_EGG) {
            event.setCancelled(true);
        }
    }

    /** 알 블록이 낙하 블록으로 변하는 것 (횃불 등 위에 떨어져 아이템이 되는 것 방지) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        if (event.getBlock().getType() == Material.DRAGON_EGG && event.getEntity() instanceof FallingBlock) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> block.getType() == Material.DRAGON_EGG);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> block.getType() == Material.DRAGON_EGG);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (block.getType() == Material.DRAGON_EGG) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (block.getType() == Material.DRAGON_EGG) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ---------------------------------------------------------------
    // 알 아이템: 설치 / 버리기 / 줍기
    // ---------------------------------------------------------------

    /** 설치 가능 여부 검사: 보유자의 진짜 알만, 단단한 블록 위에만 놓을 수 있습니다. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!eggs.isAnyEgg(event.getItemInHand())) {
            return;
        }
        Player player = event.getPlayer();
        if (!eggs.isHolder(player) || !eggs.isTrueEgg(event.getItemInHand())) {
            event.setCancelled(true);
            tell(player, "이 드래곤 알은 설치할 수 없습니다.");
            return;
        }
        // 알은 중력 블록이라 받침이 없으면 떨어지므로 막습니다.
        if (!event.getBlockPlaced().getRelative(0, -1, 0).getType().isSolid()) {
            event.setCancelled(true);
            tell(player, "드래곤 알은 단단한 블록 위에만 설치할 수 있습니다.");
        }
    }

    /** 다른 플러그인까지 모두 허용한 설치만 기록합니다. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaced(BlockPlaceEvent event) {
        if (!event.canBuild() || !eggs.isTrueEgg(event.getItemInHand())) {
            return;
        }
        Player player = event.getPlayer();
        // 위치 기록 + 보유 해제 후, 일반 알 블록 상태로 바꿉니다.
        eggs.placeOnAltar(event.getBlockPlaced());
        eggs.convertAltarToPlainBlock();
        // 크리에이티브는 아이템이 줄지 않으므로 직접 비웁니다.
        if (player.getGameMode() == GameMode.CREATIVE) {
            EquipmentSlot hand = event.getHand();
            Bukkit.getScheduler().runTask(plugin, () -> player.getInventory().setItem(hand, null));
        }
        plugin.getLogger().info(player.getName() + " 님이 드래곤 알을 설치했습니다: " + eggs.describeBlockLocation());
        player.sendMessage(Component.text("드래곤 알을 설치했습니다. 우클릭하면 다시 획득합니다.", NamedTextColor.LIGHT_PURPLE));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (eggs.isAnyEgg(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            tell(event.getPlayer(), "드래곤 알은 버릴 수 없습니다.");
        }
    }

    /** 누가 줍든(플레이어, 알레이 등) 알 아이템은 줍지 못하게 합니다. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (eggs.isAnyEgg(event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (eggs.isAnyEgg(event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent event) {
        if (eggs.isAnyEgg(event.getItem())) {
            event.setCancelled(true);
        }
    }

    /**
     * 최후의 방어선: 알이 어떤 경로로든 "바닥 아이템"으로 생성되려 하면 취소하고 복구를 요청합니다.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (!eggs.isAnyEgg(event.getEntity().getItemStack())) {
            return;
        }
        event.setCancelled(true);
        plugin.getLogger().warning("드래곤 알이 바닥 아이템으로 생성되려 해서 취소했습니다. 위치: "
                + event.getLocation().getBlockX() + ", "
                + event.getLocation().getBlockY() + ", "
                + event.getLocation().getBlockZ());

        if (eggs.getState() == EggManager.EggState.NONE) {
            eggs.trackRecoveredBlock(event.getLocation());
        } else {
            eggs.requestIntegrityCheck();
        }
    }

    // ---------------------------------------------------------------
    // 사망 (6단계 제단 구현 전까지의 임시 처리: 알은 부활 후에도 유지)
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player dead = event.getPlayer();
        Iterator<ItemStack> iterator = event.getDrops().iterator();
        while (iterator.hasNext()) {
            ItemStack drop = iterator.next();
            if (!eggs.isAnyEgg(drop)) {
                continue;
            }
            iterator.remove();
            if (eggs.isHolder(dead) && eggs.isTrueEgg(drop)) {
                event.getItemsToKeep().add(drop);
            }
        }
    }

    // ---------------------------------------------------------------
    // 인벤토리: 다른 컨테이너로 이동 차단
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        ClickType click = event.getClick();

        ItemStack swapItem = null;
        if (click == ClickType.NUMBER_KEY) {
            swapItem = player.getInventory().getItem(event.getHotbarButton());
        } else if (click == ClickType.SWAP_OFFHAND) {
            swapItem = player.getInventory().getItemInOffHand();
        }

        boolean currentEgg = eggs.isAnyEgg(current);
        boolean cursorEgg = eggs.isAnyEgg(cursor);
        boolean swapEgg = eggs.isAnyEgg(swapItem);
        if (!currentEgg && !cursorEgg && !swapEgg) {
            return;
        }

        Inventory clicked = event.getClickedInventory();
        Inventory top = event.getView().getTopInventory();
        boolean clickedIsPlayer = clicked != null && clicked.equals(player.getInventory());
        boolean block = false;

        // Q키로 버리기
        if ((click == ClickType.DROP || click == ClickType.CONTROL_DROP) && currentEgg) {
            block = true;
        }
        // 창 밖을 클릭해서 커서의 알 버리기
        if (event.getSlotType() == InventoryType.SlotType.OUTSIDE && cursorEgg) {
            block = true;
        }
        // 내 인벤토리가 아닌 칸(상자, 제작대, 양조기 등)에 알 넣기
        if (clicked != null && !clickedIsPlayer) {
            if (swapEgg) {
                block = true;
            }
            if (cursorEgg) {
                switch (event.getAction()) {
                    case PLACE_ALL, PLACE_ONE, PLACE_SOME, SWAP_WITH_CURSOR -> block = true;
                    default -> {
                    }
                }
            }
        }
        // 시프트클릭으로 다른 인벤토리(상자 등)로 보내기
        if (clickedIsPlayer && click.isShiftClick() && currentEgg && top.getType() != InventoryType.CRAFTING) {
            block = true;
        }

        if (block) {
            event.setCancelled(true);
            tell(player, "드래곤 알은 내 인벤토리 밖으로 옮기거나 버릴 수 없습니다.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!eggs.isAnyEgg(event.getOldCursor())) {
            return;
        }
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                tell(player, "드래곤 알은 내 인벤토리 밖으로 옮길 수 없습니다.");
                return;
            }
        }
    }

    // ---------------------------------------------------------------
    // 엔티티: 액자, 갑옷 거치대, 알레이에게 주기 차단
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        ItemStack inHand = player.getInventory().getItem(event.getHand());
        if (!eggs.isAnyEgg(inHand)) {
            return;
        }
        Entity target = event.getRightClicked();
        if (target instanceof ItemFrame || target instanceof ArmorStand || target instanceof Allay) {
            event.setCancelled(true);
            tell(player, "드래곤 알은 보관하거나 줄 수 없습니다.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (eggs.isAnyEgg(event.getPlayerItem())) {
            event.setCancelled(true);
            tell(event.getPlayer(), "드래곤 알은 보관할 수 없습니다.");
        }
    }
}