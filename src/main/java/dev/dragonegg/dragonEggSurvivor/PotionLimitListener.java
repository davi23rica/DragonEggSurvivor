package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 포션(일반/투척/잔류)을 "칸 수" 기준으로 최대 N칸까지만 휴대하게 합니다.
 * 초과분은 삭제하지 않고 바닥에 떨어뜨립니다.
 */
public final class PotionLimitListener implements Listener {

    private static final Set<Material> POTIONS = EnumSet.of(
            Material.POTION,
            Material.SPLASH_POTION,
            Material.LINGERING_POTION
    );

    private final DragonEggSurvivor plugin;
    private final Map<UUID, Long> lastWarnTime = new HashMap<>();

    public PotionLimitListener(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("potion-limit.enabled", true);
    }

    private int max() {
        return Math.max(0, plugin.getConfig().getInt("potion-limit.max-slots", 2));
    }

    private static boolean isPotion(ItemStack item) {
        return item != null && item.getAmount() > 0 && POTIONS.contains(item.getType());
    }

    private int countPotions(Player player) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (isPotion(item)) {
                count++;
            }
        }
        return count;
    }

    private void warn(Player player, String text) {
        long now = System.currentTimeMillis();
        Long last = lastWarnTime.get(player.getUniqueId());
        if (last != null && now - last < 2000L) {
            return;
        }
        lastWarnTime.put(player.getUniqueId(), now);
        player.sendMessage(Component.text(text, NamedTextColor.RED));
    }

    private String limitMessage() {
        return "포션은 최대 " + max() + "개까지만 휴대할 수 있습니다.";
    }

    // ---------------------------------------------------------------
    // 줍기
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!enabled()) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!isPotion(event.getItem().getItemStack())) {
            return;
        }
        if (countPotions(player) >= max()) {
            event.setCancelled(true);
            warn(player, limitMessage());
        }
    }

    // ---------------------------------------------------------------
    // 인벤토리 클릭 (상자/양조기/거래창 등에서 옮기기)
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!enabled()) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        // 한도에 여유가 있으면 검사할 필요가 없습니다.
        if (countPotions(player) < max()) {
            return;
        }

        Inventory clicked = event.getClickedInventory();
        if (clicked == null) {
            return;
        }
        boolean clickedIsPlayer = clicked.equals(player.getInventory());
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean block = false;

        switch (event.getAction()) {
            case PLACE_ALL, PLACE_ONE, PLACE_SOME, SWAP_WITH_CURSOR -> {
                // 커서의 포션을 내 인벤토리에 새로 놓는 경우
                if (clickedIsPlayer && isPotion(cursor) && !isPotion(current)) {
                    block = true;
                }
            }
            case MOVE_TO_OTHER_INVENTORY -> {
                // 상자 등에서 시프트클릭으로 내 인벤토리로 가져오는 경우
                if (!clickedIsPlayer && isPotion(current)) {
                    block = true;
                }
            }
            case HOTBAR_SWAP -> {
                // 숫자키/보조 손 교체로 가져오는 경우
                if (!clickedIsPlayer && isPotion(current)) {
                    int button = event.getHotbarButton();
                    ItemStack target = button >= 0
                            ? player.getInventory().getItem(button)
                            : player.getInventory().getItemInOffHand();
                    if (!isPotion(target)) {
                        block = true;
                    }
                }
            }
            default -> {
            }
        }

        if (block) {
            event.setCancelled(true);
            warn(player, limitMessage());
        }
    }

    // ---------------------------------------------------------------
    // 드래그로 나눠 놓기
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!enabled()) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!isPotion(event.getOldCursor())) {
            return;
        }
        if (countPotions(player) < max()) {
            return;
        }
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= topSize) {
                event.setCancelled(true);
                warn(player, limitMessage());
                return;
            }
        }
    }

    // ---------------------------------------------------------------
    // 0.5초마다 점검: 놓친 경로로 초과된 포션은 바닥에 떨어뜨립니다.
    // ---------------------------------------------------------------

    public void tick() {
        if (!enabled()) {
            return;
        }
        int max = max();
        for (Player player : Bukkit.getOnlinePlayers()) {
            int count = countPotions(player);
            if (count <= max) {
                continue;
            }
            PlayerInventory inventory = player.getInventory();
            ItemStack[] contents = inventory.getContents();
            boolean dropped = false;
            for (int slot = contents.length - 1; slot >= 0 && count > max; slot--) {
                ItemStack item = contents[slot];
                if (!isPotion(item)) {
                    continue;
                }
                inventory.setItem(slot, null);
                Item droppedItem = player.getWorld().dropItemNaturally(player.getLocation(), item);
                droppedItem.setPickupDelay(40);
                count--;
                dropped = true;
            }
            if (dropped) {
                warn(player, limitMessage() + " 초과분은 바닥에 떨어뜨렸습니다.");
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastWarnTime.remove(event.getPlayer().getUniqueId());
    }
}