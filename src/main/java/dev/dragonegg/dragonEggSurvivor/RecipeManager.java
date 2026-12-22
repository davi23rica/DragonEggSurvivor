package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;

/**
 * 네더라이트 강화 형판 조합법 추가 (바닐라 복제 조합법은 그대로 둡니다).
 *
 * 배치 (바닐라 복제법의 '형판' 자리를 설정한 재료로 교체):
 *   D X D
 *   D N D
 *   D D D
 * D = 다이아몬드, N = 네더랙, X = config의 center-material
 */
public final class RecipeManager {

    private final DragonEggSurvivor plugin;
    private final NamespacedKey key;

    public RecipeManager(DragonEggSurvivor plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "netherite_template_from_netherite");
    }

    public void register() {
        // 중복 등록 방지
        Bukkit.removeRecipe(key);

        if (!plugin.getConfig().getBoolean("recipes.netherite-template.enabled", true)) {
            return;
        }

        String materialName = plugin.getConfig().getString("recipes.netherite-template.center-material", "NETHERITE_INGOT");
        Material center = materialName == null ? null : Material.matchMaterial(materialName);
        if (center == null || !center.isItem()) {
            plugin.getLogger().warning("recipes.netherite-template.center-material 값이 올바르지 않습니다: " + materialName
                    + " (조합법을 등록하지 않았습니다)");
            return;
        }

        int amount = Math.max(1, plugin.getConfig().getInt("recipes.netherite-template.result-amount", 2));

        ShapedRecipe recipe = new ShapedRecipe(key, new ItemStack(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, amount));
        recipe.shape("DXD", "DND", "DDD");
        recipe.setIngredient('D', Material.DIAMOND);
        recipe.setIngredient('X', center);
        recipe.setIngredient('N', Material.NETHERRACK);

        boolean added = Bukkit.addRecipe(recipe);
        if (added) {
            plugin.getLogger().info("네더라이트 형판 조합법을 등록했습니다. (중앙 재료: " + center + ", 결과 " + amount + "개)");
        } else {
            plugin.getLogger().warning("네더라이트 형판 조합법 등록에 실패했습니다.");
        }
    }

    public void unregister() {
        Bukkit.removeRecipe(key);
    }
}