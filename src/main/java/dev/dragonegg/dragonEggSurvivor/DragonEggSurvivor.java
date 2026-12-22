package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class DragonEggSurvivor extends JavaPlugin {

    private GameManager gameManager;
    private TradeLimitManager tradeLimitManager;
    private RecipeManager recipeManager;
    private EggManager eggManager;
    private FootprintManager footprintManager;
    private AltarManager altarManager;
    private VictoryManager victoryManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        gameManager = new GameManager(this);
        gameManager.load();
        gameManager.onEnable();

        eggManager = new EggManager(this);
        eggManager.load();

        footprintManager = new FootprintManager(this, eggManager);
        footprintManager.load();

        altarManager = new AltarManager(this);
        altarManager.load();

        victoryManager = new VictoryManager(this, gameManager, eggManager, altarManager);
        victoryManager.load();

        PluginCommand pluginCommand = getCommand("dragoneggsurvivor");
        if (pluginCommand == null) {
            getLogger().severe("plugin.yml에서 명령어를 찾을 수 없습니다. 플러그인을 비활성화합니다.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        DragonEggCommand commandHandler =
                new DragonEggCommand(this, gameManager, eggManager, footprintManager, altarManager, victoryManager);
        pluginCommand.setExecutor(commandHandler);
        pluginCommand.setTabCompleter(commandHandler);

        Bukkit.getPluginManager().registerEvents(new PlayerJoinListener(gameManager), this);

        // 3단계: 서버 공통 규칙
        tradeLimitManager = new TradeLimitManager(this);
        tradeLimitManager.load();
        Bukkit.getPluginManager().registerEvents(tradeLimitManager, this);
        Bukkit.getPluginManager().registerEvents(new EndGatewayListener(this), this);
        Bukkit.getPluginManager().registerEvents(new SystemMessageListener(this), this);
        Bukkit.getPluginManager().registerEvents(new ExplosionDamageListener(this), this);

        ItemRestrictionListener itemRestrictions = new ItemRestrictionListener(this);
        Bukkit.getPluginManager().registerEvents(itemRestrictions, this);
        // 방패/겉날개 감시: 매 틱 실행
        Bukkit.getScheduler().runTaskTimer(this, itemRestrictions::tick, 1L, 1L);

        Bukkit.getPluginManager().registerEvents(new GoldenAppleListener(this), this);

        PotionLimitListener potionLimit = new PotionLimitListener(this);
        Bukkit.getPluginManager().registerEvents(potionLimit, this);
        // 포션 초과분 점검: 0.5초마다
        Bukkit.getScheduler().runTaskTimer(this, potionLimit::tick, 10L, 10L);

        recipeManager = new RecipeManager(this);
        recipeManager.register();

        // 4단계: 드래곤 알 시스템
        Bukkit.getPluginManager().registerEvents(new EggListener(this, eggManager), this);
        // 알 무결성 점검(가짜/중복 제거, 사라진 알 복구): 1초마다
        Bukkit.getScheduler().runTaskTimer(this, eggManager::tick, 20L, 20L);

        // 5단계: 보유자 페널티
        Bukkit.getPluginManager().registerEvents(new DimensionLockListener(this, eggManager), this);

        Bukkit.getPluginManager().registerEvents(footprintManager, this);
        Bukkit.getScheduler().runTaskTimer(this, footprintManager::recordTick, 5L, 5L);
        Bukkit.getScheduler().runTaskTimer(this, footprintManager::tick, 20L, 20L);
        // 발자국 저장: 30초마다(변경이 있을 때만)
        Bukkit.getScheduler().runTaskTimer(this, footprintManager::save, 600L, 600L);
        // 서버 시작 직후 이미 로드된 청크의 발자국 표시
        Bukkit.getScheduler().runTask(this, footprintManager::renderAll);

        // 엔더맨 관련 효과 (현재: 파티클)
        EndermanEffectManager endermanEffects = new EndermanEffectManager(this, eggManager);
        endermanEffects.register(new EndermanParticleEffect(this));
        Bukkit.getScheduler().runTaskTimer(this, endermanEffects::tick, 20L, 20L);

        // 6단계: 사망 시 제단
        Bukkit.getPluginManager().registerEvents(new AltarListener(this, altarManager, eggManager), this);
        // 빛 시간 계산: 1초마다
        Bukkit.getScheduler().runTaskTimer(this, altarManager::tick, 20L, 20L);
        // 사라진 제단 블록 복구: 5초마다
        Bukkit.getScheduler().runTaskTimer(this, altarManager::verify, 100L, 100L);
        // 남은 빛 시간 저장: 30초마다
        Bukkit.getScheduler().runTaskTimer(this, altarManager::save, 600L, 600L);

        // 7단계: 100일 승리 이벤트
        Bukkit.getPluginManager().registerEvents(new VictoryListener(victoryManager), this);
        Bukkit.getScheduler().runTaskTimer(this, victoryManager::tick, 1L, 1L);

        // 8단계: 안정성
        IntegrityChecker integrityChecker = new IntegrityChecker(this, eggManager, altarManager);
        Bukkit.getScheduler().runTaskTimer(this, integrityChecker::check, 100L, 100L);

        CoordinateGuard coordinateGuard = new CoordinateGuard(this);
        Bukkit.getPluginManager().registerEvents(coordinateGuard, this);
        Bukkit.getScheduler().runTask(this, coordinateGuard::apply);
        Bukkit.getScheduler().runTaskTimer(this, coordinateGuard::apply, 1200L, 1200L);

        // 5분마다 모든 데이터를 한 번 더 저장합니다.
        Bukkit.getScheduler().runTaskTimer(this, this::saveAll, 6000L, 6000L);

        // 1초(20틱)마다 날짜를 확인합니다.
        Bukkit.getScheduler().runTaskTimer(this, gameManager::tick, 20L, 20L);

        getLogger().info("DragonEggSurvivor enabled!");
    }

    private void saveAll() {
        if (gameManager != null) {
            gameManager.save();
        }
        if (eggManager != null) {
            eggManager.save();
        }
        if (victoryManager != null) {
            victoryManager.save();
        }
        if (tradeLimitManager != null) {
            tradeLimitManager.save();
        }
        if (footprintManager != null) {
            footprintManager.save();
        }
        if (altarManager != null) {
            altarManager.save();
        }
    }

    @Override
    public void onDisable() {
        saveAll();
        if (recipeManager != null) {
            recipeManager.unregister();
        }
        getLogger().info("DragonEggSurvivor disabled!");
    }
}