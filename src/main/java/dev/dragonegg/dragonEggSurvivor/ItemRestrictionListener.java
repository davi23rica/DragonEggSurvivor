package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashMap;
import java.util.Map;

/**
 * 사용 금지 아이템 처리. 아이템을 삭제하지 않고 "사용"만 막습니다.
 */
public final class ItemRestrictionListener implements Listener {

    private final DragonEggSurvivor plugin;
    private final Map<String, Long> lastWarnTime = new HashMap<>();
    private int tickCounter = 0;

    public ItemRestrictionListener(DragonEggSurvivor plugin) {
        this.plugin = plugin;
    }

    private boolean enabled(String key) {
        return plugin.getConfig().getBoolean("banned-items." + key, true);
    }

    /** 같은 안내 메시지가 도배되지 않도록 2초에 한 번만 보냅니다. */
    private void warn(Player player, String key, String text) {
        String mapKey = player.getUniqueId() + ":" + key;
        long now = System.currentTimeMillis();
        Long last = lastWarnTime.get(mapKey);
        if (last != null && now - last < 2000L) {
            return;
        }
        lastWarnTime.put(mapKey, now);
        player.sendMessage(Component.text(text, NamedTextColor.RED));
    }

    // ---------------------------------------------------------------
    // 매 틱: 방패 해제, 겉날개 벗기기
    // ---------------------------------------------------------------

    public void tick() {
        tickCounter++;
        boolean checkShield = enabled("shield");
        boolean checkElytra = enabled("elytra") && tickCounter % 5 == 0;
        if (!checkShield && !checkElytra) {
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (checkShield && player.isHandRaised()) {
                ItemStack active = player.getActiveItem();
                if (active != null && active.getType() == Material.SHIELD) {
                    player.clearActiveItem();
                    warn(player, "shield", "방패는 사용할 수 없습니다.");
                }
            }
            if (checkElytra) {
                removeWornElytra(player);
            }
        }
    }

    private void removeWornElytra(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack chestplate = inventory.getChestplate();
        if (chestplate == null || chestplate.getType() != Material.ELYTRA) {
            return;
        }
        inventory.setChestplate(null);
        Map<Integer, ItemStack> leftover = inventory.addItem(chestplate);
        for (ItemStack rest : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
        warn(player, "elytra", "겉날개는 착용할 수 없습니다. 인벤토리로 돌려놓았습니다.");
    }

    // ---------------------------------------------------------------
    // 우클릭 사용 차단: 엔더 진주 / 방패 / 겉날개(우클릭 착용)
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null) {
            return;
        }

        Material type = item.getType();
        Player player = event.getPlayer();

        if (type == Material.ENDER_PEARL && enabled("ender-pearl")) {
            event.setUseItemInHand(Event.Result.DENY);
            warn(player, "ender-pearl", "엔더 진주는 던질 수 없습니다.");
        } else if (type == Material.SHIELD && enabled("shield")) {
            event.setUseItemInHand(Event.Result.DENY);
            warn(player, "shield", "방패는 사용할 수 없습니다.");
        } else if (type == Material.ELYTRA && enabled("elytra")) {
            event.setUseItemInHand(Event.Result.DENY);
            warn(player, "elytra", "겉날개는 착용할 수 없습니다.");
        }
    }

    /** 진주가 어떤 경로로든 플레이어에게서 발사되면 막습니다(예비 안전장치). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!enabled("ender-pearl")) {
            return;
        }
        if (event.getEntity() instanceof EnderPearl pearl && pearl.getShooter() instanceof Player player) {
            event.setCancelled(true);
            warn(player, "ender-pearl", "엔더 진주는 던질 수 없습니다.");
        }
    }

    // ---------------------------------------------------------------
    // 겉날개 비행 차단
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (!enabled("elytra")) {
            return;
        }
        if (event.getEntity() instanceof Player player && event.isGliding()) {
            event.setCancelled(true);
            warn(player, "elytra", "겉날개는 사용할 수 없습니다.");
        }
    }

    // ---------------------------------------------------------------
    // 셜커 상자: 설치 / 열기 / 발사기 설치 차단
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!enabled("shulker-box")) {
            return;
        }
        if (Tag.SHULKER_BOXES.isTagged(event.getBlockPlaced().getType())) {
            event.setCancelled(true);
            warn(event.getPlayer(), "shulker-box", "셜커 상자는 설치할 수 없습니다.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (!enabled("shulker-box")) {
            return;
        }
        if (Tag.SHULKER_BOXES.isTagged(event.getItem().getType())) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------
    // 셜커 상자 / 엔더 상자 열기 차단
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        InventoryType type = event.getInventory().getType();

        if (type == InventoryType.SHULKER_BOX && enabled("shulker-box")) {
            event.setCancelled(true);
            if (event.getPlayer() instanceof Player player) {
                warn(player, "shulker-box", "셜커 상자는 사용할 수 없습니다.");
            }
        } else if (type == InventoryType.ENDER_CHEST && enabled("ender-chest")) {
            event.setCancelled(true);
            if (event.getPlayer() instanceof Player player) {
                warn(player, "ender-chest", "엔더 상자는 사용할 수 없습니다.");
            }
        }
    }

    // ---------------------------------------------------------------
    // 불사의 토템 발동 차단
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent event) {
        if (!enabled("totem")) {
            return;
        }
        if (event.getEntity() instanceof Player player) {
            event.setCancelled(true);
            warn(player, "totem", "불사의 토템은 사용할 수 없습니다.");
        }
    }

    // ---------------------------------------------------------------
    // 정리
    // ---------------------------------------------------------------

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        String prefix = event.getPlayer().getUniqueId() + ":";
        lastWarnTime.keySet().removeIf(key -> key.startsWith(prefix));
    }
}