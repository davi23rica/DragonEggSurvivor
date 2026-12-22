package dev.dragonegg.dragonEggSurvivor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class DragonEggCommand implements TabExecutor {

    private static final String ADMIN_PERMISSION = "dragoneggsurvivor.admin";
    private static final List<String> SUBCOMMANDS =
            List.of("start", "stop", "status", "day", "egg", "altar", "victory", "reset", "reload");
    private static final String USAGE = "<start|stop|status|day|egg|altar|victory|reset|reload>";

    private final DragonEggSurvivor plugin;
    private final GameManager game;
    private final EggManager eggs;
    private final FootprintManager footprints;
    private final AltarManager altars;
    private final VictoryManager victory;

    public DragonEggCommand(DragonEggSurvivor plugin, GameManager game, EggManager eggs,
                            FootprintManager footprints, AltarManager altars, VictoryManager victory) {
        this.plugin = plugin;
        this.game = game;
        this.eggs = eggs;
        this.footprints = footprints;
        this.altars = altars;
        this.victory = victory;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            send(sender, "사용법: /" + label + " " + USAGE, NamedTextColor.YELLOW);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        // day는 누구나 사용할 수 있습니다.
        if (sub.equals("day")) {
            if (game.isRunning()) {
                send(sender, "현재 " + game.getCurrentDay() + "/" + game.getTotalDays() + "일 차입니다.", NamedTextColor.GOLD);
            } else {
                send(sender, "게임이 아직 시작되지 않았습니다.", NamedTextColor.GRAY);
            }
            return true;
        }

        if (!SUBCOMMANDS.contains(sub)) {
            send(sender, "알 수 없는 명령어입니다. 사용법: /" + label + " " + USAGE, NamedTextColor.RED);
            return true;
        }

        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            send(sender, "이 명령어를 사용할 권한이 없습니다.", NamedTextColor.RED);
            return true;
        }

        switch (sub) {
            case "start" -> game.startGame(sender);
            case "stop" -> {
                game.reset(sender);
                send(sender, "게임을 종료했습니다. (알, 제단, 승리 이벤트 상태는 그대로 유지됩니다. 전부 지우려면 /" + label + " reset)",
                        NamedTextColor.YELLOW);
            }
            case "reset" -> fullReset(sender);
            case "reload" -> {
                game.reload();
                send(sender, "설정을 다시 불러왔습니다. (진행 중인 게임의 날짜/보더 값은 바뀌지 않습니다)", NamedTextColor.GREEN);
            }
            case "status" -> sendStatus(sender);
            case "egg" -> handleEgg(sender, args);
            case "altar" -> handleAltar(sender, args);
            case "victory" -> handleVictory(sender, args);
            default -> send(sender, "알 수 없는 명령어입니다.", NamedTextColor.RED);
        }
        return true;
    }

    /** 게임, 승리 이벤트, 제단, 알, 발자국을 모두 초기화합니다. */
    private void fullReset(CommandSender sender) {
        game.reset(sender);
        victory.reset();
        altars.removeAll();
        eggs.resetAll();
        footprints.clear();
        send(sender, "모든 게임 데이터(게임, 승리 이벤트, 제단, 알, 발자국)를 초기화했습니다.", NamedTextColor.YELLOW);
        send(sender, "월드에 알이 없으므로, 테스트하려면 /dragoneggsurvivor egg spawn 으로 알 블록을 놓으세요.", NamedTextColor.GRAY);
    }

    private void handleEgg(CommandSender sender, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("spawn")) {
            if (!(sender instanceof Player player)) {
                send(sender, "플레이어만 사용할 수 있습니다.", NamedTextColor.RED);
                return;
            }
            Vector forward = player.getLocation().getDirection().setY(0);
            if (forward.lengthSquared() < 1.0E-6) {
                forward = new Vector(0, 0, 1);
            }
            Block target = player.getLocation().add(forward.normalize().multiply(2)).getBlock();
            if (!target.getType().isAir()) {
                send(sender, "바라보는 앞 2칸이 비어 있어야 합니다. 빈 곳을 보고 다시 시도하세요.", NamedTextColor.RED);
                return;
            }
            if (!eggs.adminSpawnBlock(target)) {
                send(sender, "이미 보유자가 있어서 알 블록을 놓을 수 없습니다.", NamedTextColor.RED);
                return;
            }
            send(sender, "알 블록을 놓았습니다. 우클릭으로 획득할 수 있습니다.", NamedTextColor.GREEN);
            return;
        }
        sendEggStatus(sender);
        send(sender, "테스트용 알 놓기: /dragoneggsurvivor egg spawn", NamedTextColor.GRAY);
    }

    private void handleVictory(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (action) {
            case "start" -> {
                if (victory.getPhase() != VictoryManager.Phase.NONE) {
                    send(sender, "이미 승리 이벤트가 진행되었거나 진행 중입니다. (/des victory reset 으로 초기화)", NamedTextColor.RED);
                    return;
                }
                UUID holderId = eggs.getHolder();
                Player holder = (eggs.getState() == EggManager.EggState.HELD && holderId != null)
                        ? Bukkit.getPlayer(holderId) : null;
                if (holder == null) {
                    send(sender, "드래곤 알 보유자가 온라인이어야 시작할 수 있습니다.", NamedTextColor.RED);
                    return;
                }
                victory.start(holder);
                send(sender, "승리 이벤트를 시작했습니다.", NamedTextColor.GREEN);
            }
            case "reset" -> {
                victory.reset();
                send(sender, "승리 이벤트를 초기화했습니다. (탈락자는 서바이벌로 돌아갑니다)", NamedTextColor.YELLOW);
            }
            default -> {
                for (String line : victory.describe()) {
                    send(sender, line, NamedTextColor.WHITE);
                }
            }
        }
    }

    private void handleAltar(CommandSender sender, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("remove")) {
            int removed = altars.removeAll();
            eggs.convertAltarToPlainBlock();
            send(sender, removed + "개의 제단을 제거했습니다. (알 블록이 있었다면 그 자리에 그대로 남습니다)", NamedTextColor.YELLOW);
            return;
        }
        send(sender, "제단 개수: " + altars.count(), NamedTextColor.LIGHT_PURPLE);
        for (String line : altars.describe()) {
            send(sender, " - " + line, NamedTextColor.WHITE);
        }
        send(sender, "모든 제단 제거: /dragoneggsurvivor altar remove", NamedTextColor.GRAY);
    }

    private void sendStatus(CommandSender sender) {
        if (game.isStarting()) {
            send(sender, "상태: 시작 준비 중 (포탈 탐색)", NamedTextColor.YELLOW);
            return;
        }
        if (!game.isRunning()) {
            send(sender, "상태: 시작 전", NamedTextColor.GRAY);
            return;
        }
        send(sender, "상태: 진행 중", NamedTextColor.GREEN);
        send(sender, "날짜: " + game.getCurrentDay() + "/" + game.getTotalDays(), NamedTextColor.WHITE);
        send(sender, "월드 중심: " + String.format("%.1f, %.1f", game.getPortalX(), game.getPortalZ()), NamedTextColor.WHITE);
        send(sender, "보더 크기: 오버월드 " + (int) game.getOverworldSize()
                + " / 네더 " + (int) game.getNetherSize()
                + " / 엔드 " + (int) game.getEndSize(), NamedTextColor.WHITE);
        send(sender, "시작 시각: " + new java.util.Date(game.getStartedAtMillis()), NamedTextColor.WHITE);
    }

    private void sendEggStatus(CommandSender sender) {
        send(sender, "알 상태: " + eggs.getState(), NamedTextColor.LIGHT_PURPLE);
        send(sender, "현재 보유자: " + nameOf(eggs.getHolder()), NamedTextColor.WHITE);
        send(sender, "최초 획득자: " + nameOf(eggs.getFirstHolder()), NamedTextColor.WHITE);
        send(sender, "블록 위치: " + eggs.describeBlockLocation(), NamedTextColor.WHITE);
        send(sender, "저장된 발자국: " + footprints.count() + "개", NamedTextColor.WHITE);
    }

    private String nameOf(UUID uuid) {
        if (uuid == null) {
            return "없음";
        }
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return (name == null ? "알 수 없음" : name) + " (" + uuid + ")";
    }

    private void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            String typed = args[0].toLowerCase(Locale.ROOT);
            for (String sub : SUBCOMMANDS) {
                if (sub.startsWith(typed)) {
                    result.add(sub);
                }
            }
        } else if (args.length == 2) {
            String typed = args[1].toLowerCase(Locale.ROOT);
            List<String> options = new ArrayList<>();
            if (args[0].equalsIgnoreCase("altar")) {
                options = List.of("remove");
            } else if (args[0].equalsIgnoreCase("victory")) {
                options = List.of("start", "status", "reset");
            } else if (args[0].equalsIgnoreCase("egg")) {
                options = List.of("spawn");
            }
            for (String option : options) {
                if (option.startsWith(typed)) {
                    result.add(option);
                }
            }
        }
        return result;
    }
}