package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.World;

import java.lang.reflect.Method;

/**
 * 게임룰 클래스 이름/형태가 버전마다 달라서, 실행 중에 이름으로 찾아 설정합니다.
 */
public final class GameRuleHelper {

    private GameRuleHelper() {
    }

    /** constantName 예: "REDUCED_DEBUG_INFO", "LOCATOR_BAR". 성공하면 true. */
    public static boolean setBoolean(World world, String constantName, boolean value) {
        for (String className : new String[]{"org.bukkit.GameRules", "org.bukkit.GameRule"}) {
            Object rule;
            try {
                Class<?> ruleClass = Class.forName(className);
                rule = ruleClass.getField(constantName).get(null);
            } catch (ReflectiveOperationException | RuntimeException e) {
                continue;
            }
            for (Method method : World.class.getMethods()) {
                if (!method.getName().equals("setGameRule") || method.getParameterCount() != 2) {
                    continue;
                }
                try {
                    Object result = method.invoke(world, rule, value);
                    return !(result instanceof Boolean flag) || flag;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // 다음 후보를 시도합니다.
                }
            }
        }
        return false;
    }
}