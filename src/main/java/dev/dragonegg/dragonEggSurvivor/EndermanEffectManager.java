package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 드래곤 알 보유자에게 적용되는 "엔더맨 관련 효과"의 틀입니다.
 * 아직 확정된 효과가 없으므로 등록된 효과는 0개이고, config에서도 꺼져 있습니다.
 * 효과가 확정되면 EggEffect 구현을 추가하고 register()로 등록하면 됩니다.
 */
public final class EndermanEffectManager {

    public interface EggEffect {
        /** config의 enderman-effects.active 목록에 쓰는 이름 */
        String id();

        /** 보유자가 온라인일 때 1초마다 호출됩니다. */
        void tick(Player holder);
    }

    private final DragonEggSurvivor plugin;
    private final EggManager eggs;
    private final Map<String, EggEffect> registry = new LinkedHashMap<>();

    public EndermanEffectManager(DragonEggSurvivor plugin, EggManager eggs) {
        this.plugin = plugin;
        this.eggs = eggs;
    }

    public void register(EggEffect effect) {
        registry.put(effect.id(), effect);
    }

    public Set<String> registeredIds() {
        return registry.keySet();
    }

    public void tick() {
        if (!plugin.getConfig().getBoolean("enderman-effects.enabled", false)) {
            return;
        }
        UUID holderId = eggs.getHolder();
        if (eggs.getState() != EggManager.EggState.HELD || holderId == null) {
            return;
        }
        Player holder = Bukkit.getPlayer(holderId);
        if (holder == null || holder.isDead()) {
            return;
        }
        List<String> active = plugin.getConfig().getStringList("enderman-effects.active");
        for (String id : active) {
            EggEffect effect = registry.get(id);
            if (effect != null) {
                effect.tick(holder);
            }
        }
    }
}