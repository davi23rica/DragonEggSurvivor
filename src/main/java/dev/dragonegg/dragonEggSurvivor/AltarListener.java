package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * 보유자 사망 시 제단 생성, 그리고 제단 블록 보호.
 */
public final class AltarListener implements Listener {

    private final DragonEggSurvivor plugin;
    private final AltarManager altars;
    private final EggManager eggs;

    public AltarListener(DragonEggSurvivor plugin, AltarManager altars, EggManager eggs) {
        this.plugin = plugin;
        this.altars = altars;
        this.eggs = eggs;
    }

    // ---------------------------------------------------------------
    // 보유자 사망 -> 제단 생성 (EggListener의 임시 처리보다 나중에 실행됩니다)
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player dead = event.getPlayer();
        if (!eggs.isHolder(dead)) {
            return;
        }

        Block eggBlock = null;
        try {
            eggBlock = altars.build(dead.getLocation());
        } catch (Exception e) {
            plugin.getLogger().severe("제단 생성 중 예외: " + e);
        }

        if (eggBlock == null) {
            // 실패: EggListener의 임시 처리 덕분에 알은 부활 후에도 보유자에게 남습니다.
            plugin.getLogger().severe("제단을 만들지 못했습니다. 알은 " + dead.getName() + " 님이 부활 후에도 유지합니다.");
            return;
        }

        // 성공: 알이 아이템으로 남지 않도록 모두 제거하고, 소유권을 제단으로 넘깁니다.
        event.getDrops().removeIf(eggs::isAnyEgg);
        event.getItemsToKeep().removeIf(eggs::isAnyEgg);
        if (event.getKeepInventory()) {
            PlayerInventory inventory = dead.getInventory();
            ItemStack[] contents = inventory.getContents();
            for (int slot = 0; slot < contents.length; slot++) {
                if (eggs.isAnyEgg(contents[slot])) {
                    inventory.setItem(slot, null);
                }
            }
        }
        eggs.placeOnAltar(eggBlock);
        plugin.getLogger().info("드래곤 알이 제단으로 옮겨졌습니다: " + eggs.describeBlockLocation());
    }

    // ---------------------------------------------------------------
    // 제단 블록 보호
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (altars.isProtected(event.getBlock())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("제단은 파괴할 수 없습니다.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(altars::isProtected);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(altars::isProtected);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (altars.isProtected(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (altars.isProtected(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** 위더, 엔더맨 등이 블록을 바꾸는 것 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (altars.isProtected(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    /** 제단의 신호기 창은 열 수 없습니다. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (block.getType() == Material.BEACON && altars.isProtected(block)) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }
    }
}