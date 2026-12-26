package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.ActionReport;
import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.Shard;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The single {@code /uno} command with all sub-actions.
 */
public class UnoCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of("help", "wild", "vote", "create", "remove", "list", "info", "join", "tp",
            "leave", "menu", "start", "stop", "reset", "bot", "removebot", "play", "doubt", "rules",
            "rule", "lock", "award", "debug");

    private final UnoPlugin plugin;

    public UnoCommand(UnoPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------ resolution

    private UnoTable resolveForPlayer(Player p) {
        for (UnoTable t : plugin.tables.all()) {
            if (t.seatOf(p.getUniqueId()) != null) return t;
        }
        return plugin.tables.findNearest(p, 20.0);
    }

    private UnoTable resolve(CommandSender sender, String token) {
        if (token != null && !token.isEmpty()) return plugin.tables.getByPrefix(token);
        return sender instanceof Player p ? resolveForPlayer(p) : null;
    }

    private UnoTable tableOfSeatedPlayer(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return null;
        }
        UnoTable t = resolveForPlayer(p);
        if (t == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌：请先入座（/uno join）、靠近一张牌桌，或用 /uno create 创建。</red>"));
            return null;
        }
        return t;
    }

    private boolean canManage(CommandSender sender, UnoTable table) {
        if (sender.hasPermission("uno.admin")) return true;
        return sender instanceof Player p && table.owner != null && table.owner.equals(p.getUniqueId());
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------ entry point

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        if (Sched.isFolia()) {
            // Folia: commands arrive on the global region thread. Hop to the thread that owns
            // the player / the addressed table before touching anything.
            if (sender instanceof Player p) {
                Sched.player(plugin, p, () -> dispatchFolia(p, args));
            } else {
                UnoTable t = args.length > 1 ? resolve(sender, args[1]) : null;
                if (t != null) Sched.region(plugin, t.center(), () -> execute(sender, args));
                else Sched.global(plugin, () -> execute(sender, args));
            }
            return true;
        }
        execute(sender, args);
        return true;
    }

    /**
     * Folia: we are on the player's region thread. If the addressed table lives in another
     * region, continue on that table's thread (so its displays and seats are touched there).
     */
    private void dispatchFolia(Player p, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("create") || sub.equals("wild")) {
            execute(p, args);
            return;
        }
        UnoTable t = resolve(p, args.length > 1 ? args[1] : null);
        if (t != null && t.center() != null && !Bukkit.isOwnedByCurrentRegion(t.center())) {
            Sched.region(plugin, t.center(), () -> execute(p, args));
        } else {
            execute(p, args);
        }
    }

    private void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) {
                UnoTable t = resolveForPlayer(p);
                if (t != null) {
                    plugin.menus.openTableMenu(p, t);
                    return;
                }
            }
            plugin.menus.openHelp(sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        try {
            switch (sub) {
                case "help", "?" -> plugin.menus.openHelp(sender);
                case "wild" -> cmdWild(sender);
                case "vote" -> cmdVote(sender, args);
                case "create" -> cmdCreate(sender);
                case "remove" -> cmdRemove(sender, args);
                case "list" -> cmdList(sender);
                case "info" -> cmdInfo(sender, args);
                case "join" -> cmdJoin(sender, args);
                case "tp" -> cmdTp(sender, args);
                case "leave" -> cmdLeave(sender);
                case "menu" -> cmdMenu(sender);
                case "start" -> cmdStart(sender, args);
                case "stop" -> cmdStop(sender, args);
                case "reset" -> cmdReset(sender, args);
                case "bot" -> cmdBot(sender, args);
                case "removebot" -> cmdRemoveBot(sender, args);
                case "play" -> cmdPlay(sender, args);
                case "swap7" -> cmdSwap7(sender, args);
                case "doubt" -> cmdDoubt(sender, args);
                case "rules" -> cmdRules(sender, args);
                case "rule" -> cmdRule(sender, args);
                case "lock" -> cmdLock(sender, args);
                case "award" -> cmdAward(sender, args);
                case "debug" -> cmdDebug(sender, args);
                default -> sender.sendMessage(Ui.mm("<red>未知子命令：</red><white>" + sub + "</white> <gray>输入 /uno help 查看帮助。</gray>"));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("/uno " + sub + " failed: " + ex);
            sender.sendMessage(Ui.mm("<red>命令执行出错，请查看服务器日志。</red>"));
        }
    }

    // -------------------------------------------------------------- commands

    private void cmdCreate(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>只有玩家可以在世界里创建牌桌。</red>"));
            return;
        }
        Location loc = p.getLocation();
        double yaw = Math.toRadians(loc.getYaw());
        double dx = -Math.sin(yaw), dz = Math.cos(yaw);
        if (Math.abs(dx) + Math.abs(dz) < 0.01) {
            dx = 0;
            dz = 1;
        }
        double cx = loc.getX() + dx * 2.5;
        double cz = loc.getZ() + dz * 2.5;
        int bx = (int) Math.floor(cx);
        int bz = (int) Math.floor(cz);
        int by = loc.getBlockY();
        // player standing inside footprint?
        int px = loc.getBlockX(), pz = loc.getBlockZ();
        if (px >= bx && px <= bx + 1 && pz >= bz && pz <= bz + 1 && (by + 1 == loc.getBlockY() || by + 1 == loc.getBlockY() + 1)) {
            p.sendMessage(Ui.mm("<red>站得太近了，请后退一点再创建牌桌。</red>"));
            return;
        }
        for (int ix = 0; ix <= 1; ix++) {
            for (int iz = 0; iz <= 1; iz++) {
                Block upper = p.getWorld().getBlockAt(bx + ix, by + 1, bz + iz);
                if (upper.getType().isSolid()) {
                    p.sendMessage(Ui.mm("<red>前方空间不足，无法放置牌桌。请面向一片空地。</red>"));
                    return;
                }
            }
        }
        UnoTable existing = plugin.tables.getByBlock(new Location(p.getWorld(), bx, by, bz));
        if (existing != null) {
            p.sendMessage(Ui.mm("<gray>这里已经有一张牌桌了。</gray>"));
            plugin.menus.openTableMenu(p, existing);
            return;
        }
        UnoTable table = plugin.tables.create(p.getWorld(), bx, by, bz, p.getUniqueId());
        if (table == null) {
            p.sendMessage(Ui.mm("<red>这里放不下牌桌（与已有牌桌重叠）。</red>"));
            return;
        }
        p.sendMessage(Ui.mm("<green>已创建牌桌 <gold>#" + table.shortId() + "</gold>。右键牌桌即可入座并打开菜单。</green>"));
        table.join(p, null);
    }

    private void cmdRemove(CommandSender sender, String[] args) {
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno remove [牌桌编号]</red>"));
            return;
        }
        if (!canManage(sender, table)) {
            sender.sendMessage(Ui.mm("<red>只有房主或管理员可以拆除牌桌。</red>"));
            return;
        }
        String id = "#" + table.shortId();
        plugin.tables.removeTable(table);
        sender.sendMessage(Ui.mm("<green>已拆除牌桌 " + id + "。</green>"));
    }

    private void cmdList(CommandSender sender) {
        if (plugin.tables.count() == 0) {
            sender.sendMessage(Ui.mm("<gray>当前没有任何牌桌。使用 /uno create 创建一张。</gray>"));
            return;
        }
        StringBuilder sb = new StringBuilder("<gold><bold>牌桌列表</bold></gold>（共 " + plugin.tables.count() + " 张）\n");
        for (UnoTable t : plugin.tables.all()) {
            sb.append("<yellow>#").append(t.shortId()).append("</yellow> <gray>").append(t.worldName).append(" ")
                    .append(t.x).append(", ").append(t.y).append(", ").append(t.z).append("</gray> <gray>·</gray> ")
                    .append(t.seats.size()).append("/4 人 <gray>·</gray> ")
                    .append(t.game == null ? "<green>空闲</green>" : "<red>游戏中</red>").append("\n");
        }
        sender.sendMessage(Ui.mm(sb.toString()));
    }

    private void cmdInfo(CommandSender sender, String[] args) {
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。</red>"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>牌桌 #").append(table.shortId()).append("</bold></gold>\n");
        sb.append("<gray>位置：</gray>").append(table.worldName).append(" ").append(table.x).append(", ").append(table.y)
                .append(", ").append(table.z).append(" <gray>·</gray> <gray>房主：</gray>")
                .append(table.owner == null ? "无" : table.nameOf(table.owner)).append("\n");
        if (sender.hasPermission("uno.admin")) {
            sb.append("<gray>规则：</gray>");
            for (int i = 0; i < 7; i++) {
                sb.append(i == 0 ? " " : " <dark_gray>·</dark_gray> ");
                sb.append(table.rules.get(i) ? "<green>" : "<dark_gray>").append(TableRuleConfig.SHORT_LABELS[i])
                        .append(table.rules.get(i) ? "</green>" : "</dark_gray>");
            }
            sb.append(table.rulesLocked ? " <gray>已锁定</gray>" : "").append("\n");
        }
        for (Seat seat : Seat.values()) {
            CardPlayer cp = table.seats.get(seat);
            sb.append("<yellow>").append(seat.cn).append("</yellow>：");
            if (cp == null) {
                sb.append("<dark_gray>空位</dark_gray>\n");
            } else {
                sb.append("<white>").append(cp.name).append("</white>");
                if (cp.takeover) sb.append(" <green>[AI 托管]</green>");
                else if (cp.isBot()) sb.append(" <green>[AI]</green>");
                if (table.game != null) sb.append(" <gray>· ").append(cp.hand.size()).append(" 张</gray>");
                if (cp.hasShoutedUno) sb.append(" <red>UNO!</red>");
                sb.append("\n");
            }
        }
        if (table.game != null) {
            CardGame g = table.game;
            sb.append("<gray>牌局：</gray>顶牌 ").append(g.topCard == null ? "无" : g.topCard.displayName())
                    .append(" <gray>· 牌堆 ").append(g.deck.size()).append(" <gray>· 罚抽 ").append(g.drawCount);
            if (g.getCurrentPlayer() != null) sb.append(" <gray>· 轮到 ").append(g.getCurrentPlayer().name);
            sb.append(" <gray>· ").append(g.isAntiClockwise ? "逆时针" : "顺时针").append("</gray>");
        } else {
            sb.append("<gray>牌局：</gray>等待开局");
        }
        if (table.award != null) sb.append("\n<gray>奖励：</gray>").append(Ui.itemName(table.award));
        sender.sendMessage(Ui.mm(sb.toString()));
    }

    private void cmdJoin(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable table;
        Seat pref = null;
        if (args.length > 1) {
            Seat maybeSeat = Seat.parse(args[1]);
            if (maybeSeat != null) {
                pref = maybeSeat;
                table = resolveForPlayer(p);
            } else {
                table = plugin.tables.getByPrefix(args[1]);
                if (args.length > 2) pref = Seat.parse(args[2]);
                if (pref == null && args.length > 2) {
                    p.sendMessage(Ui.mm("<red>座位无效，请使用：北/东/南/西。</red>"));
                    return;
                }
            }
        } else {
            table = resolveForPlayer(p);
        }
        if (table == null) {
            p.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno join [牌桌编号] [北|东|南|西]</red>"));
            return;
        }
        table.join(p, pref);
    }

    /**
     * Teleports the player next to an UNO table and seats them (taking a robot's place when
     * possible). Used by the clickable lobby broadcast and by {@code /uno tp [id]}.
     */
    private void cmdTp(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable table;
        if (args.length > 1) {
            table = plugin.tables.getByPrefix(args[1]);
        } else {
            table = resolveForPlayer(p);
            if (table == null) {
                var all = plugin.tables.all();
                if (!all.isEmpty()) table = all.iterator().next();
            }
        }
        if (table == null) {
            p.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno tp [牌桌编号]</red>"));
            return;
        }
        if (table.world() == null) {
            p.sendMessage(Ui.mm("<red>牌桌所在的世界未加载，无法传送。</red>"));
            return;
        }
        Location dest = table.teleportSpot();
        if (dest == null) {
            p.sendMessage(Ui.mm("<red>牌桌周围没有安全的落脚点，无法传送。</red>"));
            return;
        }
        if (Sched.isFolia()) {
            final UnoTable target = table;
            if (Bukkit.isOwnedByCurrentRegion(p)) {
                Sched.player(plugin, p, () -> p.teleportAsync(dest).thenAccept(ok -> {
                    if (ok) Sched.player(plugin, p, () -> afterTeleport(p, target));
                }));
            } else {
                p.teleportAsync(dest).thenAccept(ok -> {
                    if (ok) Sched.player(plugin, p, () -> afterTeleport(p, target));
                });
            }
            return;
        }
        p.teleport(dest);
        afterTeleport(p, table);
    }

    private void afterTeleport(Player p, UnoTable table) {
        p.sendMessage(Ui.mm("<green>已传送到 UNO 牌桌 <gold>#" + table.shortId() + "</gold>。</green>"));
        if (table.seatOf(p.getUniqueId()) == null) {
            if (!table.join(p, null)) plugin.menus.openTableMenu(p, table);
        } else {
            plugin.menus.openTableMenu(p, table);
        }
    }

    private void cmdLeave(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        leaveFor(p);
    }

    /**
     * Leaves the player's current table. If a round is running it is ended first, so that every
     * participant gets their backed-up inventory back; the leaving player's stuff is restored too.
     */
    public void leaveFor(Player p) {
        UnoTable table = null;
        for (UnoTable t : plugin.tables.all()) {
            if (t.seatOf(p.getUniqueId()) != null) {
                table = t;
                break;
            }
        }
        if (table == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return;
        }
        if (table.game != null) {
            ActionReport report = ActionReport.builder();
            report.shard(Shard.system(p.getName() + " 退出了游戏，本局结束。"));
            report.shouldDestroyGame = true;
            table.handleReport(report, null);
        }
        table.leave(p, true);
    }

    private void cmdMenu(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null) {
            p.sendMessage(Ui.mm("<red>附近没有牌桌。使用 /uno create 创建一张。</red>"));
            return;
        }
        plugin.menus.openTableMenu(p, table);
    }

    private void cmdStart(CommandSender sender, String[] args) {
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno start [牌桌编号]</red>"));
            return;
        }
        if (sender instanceof Player p) {
            table.requestStart(p);
        } else {
            table.startGame(sender);
        }
    }

    /** {@code /uno wild}: a temporary UNO table right in front of the player, no blocks needed. */
    private void cmdWild(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable t = plugin.tables.createWild(p);
        if (t == null) {
            p.sendMessage(Ui.mm("<red>这里无法创建野外牌桌。</red>"));
            return;
        }
        p.sendMessage(Ui.mm("<green>已在你面前摆起野外 UNO 牌桌 <gold>#" + t.shortId()
                + "</gold>，正在全服广播邀请…</green>"));
        t.join(p, null);
    }

    /** {@code /uno vote <yes|no>}: clickable vote for starting the round at a multi-human table. */
    private void cmdVote(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(Ui.mm("<red>用法：/uno vote <yes|no></red>"));
            return;
        }
        String v = args[1].toLowerCase(Locale.ROOT);
        if (!v.equals("yes") && !v.equals("no") && !v.equals("y") && !v.equals("n")) {
            p.sendMessage(Ui.mm("<red>用法：/uno vote <yes|no></red>"));
            return;
        }
        UnoTable t = resolveForPlayer(p);
        if (t == null) {
            p.sendMessage(Ui.mm("<red>附近没有牌桌。</red>"));
            return;
        }
        t.voteStart(p, v.startsWith("y"));
    }

    private void cmdStop(CommandSender sender, String[] args) {
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno stop [牌桌编号]</red>"));
            return;
        }
        if (!canManage(sender, table)) {
            sender.sendMessage(Ui.mm("<red>只有房主或管理员可以终止游戏。</red>"));
            return;
        }
        table.stopGame(sender);
    }

    private void cmdReset(CommandSender sender, String[] args) {
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno reset [牌桌编号]</red>"));
            return;
        }
        if (!canManage(sender, table)) {
            sender.sendMessage(Ui.mm("<red>只有房主或管理员可以重置牌桌。</red>"));
            return;
        }
        table.resetTable();
        sender.sendMessage(Ui.mm("<green>已重置牌桌 #" + table.shortId() + "。</green>"));
    }

    private void cmdBot(CommandSender sender, String[] args) {
        UnoTable table;
        String name = null;
        if (sender instanceof Player p) {
            table = resolveForPlayer(p);
            if (args.length > 1) name = args[1];
        } else {
            if (args.length < 2) {
                sender.sendMessage(Ui.mm("<red>控制台用法：/uno bot <牌桌编号> [名字]</red>"));
                return;
            }
            table = plugin.tables.getByPrefix(args[1]);
            if (args.length > 2) name = args[2];
        }
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno bot [名字]</red>"));
            return;
        }
        if (table.addBot(name, sender)) {
            sender.sendMessage(Ui.mm("<green>已添加电脑玩家到牌桌 #" + table.shortId() + "。</green>"));
        }
    }

    private void cmdRemoveBot(CommandSender sender, String[] args) {
        UnoTable table;
        Seat seat = null;
        if (args.length >= 3) {
            table = plugin.tables.getByPrefix(args[1]);
            seat = Seat.parse(args[2]);
        } else if (args.length == 2) {
            seat = Seat.parse(args[1]);
            if (seat != null) {
                table = sender instanceof Player p ? resolveForPlayer(p) : null;
            } else {
                table = plugin.tables.getByPrefix(args[1]);
            }
        } else {
            table = sender instanceof Player p ? resolveForPlayer(p) : null;
        }
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。用法：/uno removebot [牌桌编号] <北|东|南|西></red>"));
            return;
        }
        if (seat == null) {
            sender.sendMessage(Ui.mm("<red>请指定座位：北 / 东 / 南 / 西。用法：/uno removebot <座位></red>"));
            return;
        }
        if (!canManage(sender, table)) {
            sender.sendMessage(Ui.mm("<red>只有房主或管理员可以移除电脑玩家。</red>"));
            return;
        }
        table.removeBot(seat, sender);
    }

    private static String describeCardList(List<Card> cards) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cards.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append(cards.get(i).displayName());
        }
        return sb.toString();
    }

    private void cmdPlay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(Ui.mm("<red>用法：/uno play <手牌序号> [红|黄|绿|蓝]</red>"));
            return;
        }
        Integer index = parseInt(args[1]);
        if (index == null) {
            p.sendMessage(Ui.mm("<red>手牌序号必须是数字，例如 /uno play 1。</red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return;
        }
        Card.Suit color = null;
        if (args.length > 2) {
            color = Card.Suit.parse(args[2]);
            if (color == null) {
                p.sendMessage(Ui.mm("<red>颜色无效，请使用：红 / 黄 / 绿 / 蓝（或 red / yellow / green / blue）。</red>"));
                return;
            }
        }
        playIndex(p, table, index, color);
    }

    /**
     * Shared "play the card at this 1-based sorted-hand index" entry point used by /uno play
     * and by right-clicking the hand item. Wild cards without a color open the color picker;
     * sevens open the swap-target picker when the seven rule is enabled.
     *
     * @return true when the play was actually attempted
     */
    public boolean playIndex(Player p, UnoTable table, int index, Card.Suit color) {
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return false;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        CardGame game = table.game;
        if (game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return false;
        }
        Card card = table.cardAtIndex(cp, index);
        if (card == null) {
            p.sendMessage(Ui.mm("<red>手牌序号无效：请用快捷栏的「UNO 手牌」物品确认要打出的牌。</red>"));
            return false;
        }
        if (card.suit == Card.Suit.WILD) {
            if (color == null || color == Card.Suit.WILD) {
                plugin.menus.openColorMenu(p, table, index);
                return false;
            }
        } else {
            color = null;
        }
        if (card.family == Card.Family.NUMBER && card.number == 7 && card.suit != Card.Suit.WILD
                && table.rules.sevenRuleEnabled()) {
            // swap target is passed via /uno swap7 <index> <seat>; reopen the picker here
            plugin.menus.openSwapMenu(p, table, index);
            return false;
        }
        performPlay(p, table, cp, card, color, null);
        return true;
    }

    private void cmdSwap7(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        if (args.length < 3) {
            p.sendMessage(Ui.mm("<red>用法：/uno swap7 <手牌序号> <北|东|南|西></red>"));
            return;
        }
        Integer index = parseInt(args[1]);
        Seat seat = Seat.parse(args[2]);
        if (index == null || seat == null) {
            p.sendMessage(Ui.mm("<red>用法：/uno swap7 <手牌序号> <北|东|南|西></red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        if (table.game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return;
        }
        Card card = table.cardAtIndex(cp, index);
        if (card == null) {
            p.sendMessage(Ui.mm("<red>手牌序号无效：请用快捷栏的「UNO 手牌」物品确认要打出的牌。</red>"));
            return;
        }
        if (!(card.family == Card.Family.NUMBER && card.number == 7 && card.suit != Card.Suit.WILD)) {
            p.sendMessage(Ui.mm("<red>这张牌不是 7，不能用来交换手牌。</red>"));
            return;
        }
        swap7Menu(p, table, index, seat);
    }

    /**
     * Plays the 7 at {@code index} and swaps hands with the player sitting in {@code seat}.
     * Used by the inventory swap picker, and by the /uno swap7 command.
     */
    public boolean swap7Menu(Player p, UnoTable table, int index, Seat seat) {
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return false;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        if (table.game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return false;
        }
        Card card = table.cardAtIndex(cp, index);
        if (card == null) {
            p.sendMessage(Ui.mm("<red>手牌序号无效：请用快捷栏的「UNO 手牌」物品确认要打出的牌。</red>"));
            return false;
        }
        if (!(card.family == Card.Family.NUMBER && card.number == 7 && card.suit != Card.Suit.WILD)) {
            p.sendMessage(Ui.mm("<red>这张牌不是 7，不能用来交换手牌。</red>"));
            return false;
        }
        CardPlayer target = seat == null ? null : table.seats.get(seat);
        if (target == null) {
            p.sendMessage(Ui.mm("<red>该座位是空的，请选择另一名玩家。</red>"));
            return false;
        }
        if (target.uuid.equals(cp.uuid)) {
            p.sendMessage(Ui.mm("<red>不能和自己交换手牌。</red>"));
            return false;
        }
        performPlay(p, table, cp, card, null, target.uuid);
        return true;
    }

    private void performPlay(Player p, UnoTable table, CardPlayer cp, Card card, Card.Suit color, java.util.UUID swapTarget) {
        CardGame game = table.game;
        if (game == null) return;
        ActionReport report = game.playCard(cp, card, color, false, table.rules, swapTarget);
        table.handleReport(report, cp);
        if (table.game != null) {
            if (table.game.isPlayerInGame(p.getUniqueId())) {
                if (cp.hand.size() == 1 && !cp.hasShoutedUno) {
                    p.sendMessage(Ui.mm("<yellow>你只剩 1 张牌了！快用快捷栏的「喊 UNO」物品，否则可能被质疑罚抽 2 张。</yellow>"));
                }
            }
        }
    }

    /** Draw / pass / take the stacked penalty; used by the "摸牌" quick item. */
    public void drawFor(Player p) {
        UnoTable table = resolveForPlayer(p);
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        CardGame game = table.game;
        if (game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return;
        }
        ActionReport report = game.playNoCard(cp, table.rules);
        table.handleReport(report, cp);
    }

    /** Shouts UNO; used by the "喊 UNO" quick item. */
    public void shoutFor(Player p) {
        UnoTable table = resolveForPlayer(p);
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        CardGame game = table.game;
        if (game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return;
        }
        ActionReport report = game.shoutUno(cp);
        table.handleReport(report, cp);
    }

    private void cmdDoubt(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        CardGame game = table.game;
        if (game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return;
        }
        CardPlayer target = null;
        if (args.length > 1) {
            Seat seat = Seat.parse(args[1]);
            if (seat != null) target = table.seats.get(seat);
            if (target == null) {
                for (CardPlayer other : table.seats.values()) {
                    if (other.name.equalsIgnoreCase(args[1])) target = other;
                }
            }
        }
        if (target == null) {
            plugin.menus.openDoubtMenu(p, table);
            return;
        }
        ActionReport report = game.doubtUno(cp, target.uuid);
        table.handleReport(report, cp);
    }

    /** Doubts {@code target} from the inventory doubt picker. */
    public boolean doubtFor(Player p, UnoTable table, CardPlayer target) {
        if (table == null || table.playerOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>你不在任何牌桌上。</red>"));
            return false;
        }
        CardPlayer cp = table.playerOf(p.getUniqueId());
        CardGame game = table.game;
        if (game == null) {
            p.sendMessage(Ui.mm("<red>游戏尚未开始。</red>"));
            return false;
        }
        if (target == null || !table.seats.containsValue(target)) {
            p.sendMessage(Ui.mm("<red>请选择要质疑的玩家。</red>"));
            return false;
        }
        ActionReport report = game.doubtUno(cp, target.uuid);
        table.handleReport(report, cp);
        return true;
    }

    private void cmdRules(CommandSender sender, String[] args) {
        if (!sender.hasPermission("uno.admin")) {
            sender.sendMessage(Ui.mm("<red>规则只有管理员可以查看和修改。</red>"));
            return;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null) {
            p.sendMessage(Ui.mm("<red>附近没有牌桌。</red>"));
            return;
        }
        plugin.menus.openRulesMenu(p, table);
    }

    private void cmdRule(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        if (!p.hasPermission("uno.admin")) {
            p.sendMessage(Ui.mm("<red>规则只有管理员可以修改。</red>"));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(Ui.mm("<red>用法：/uno rule <1-7></red>"));
            return;
        }
        Integer n = parseInt(args[1]);
        if (n == null || n < 1 || n > 7) {
            p.sendMessage(Ui.mm("<red>规则序号必须是 1 到 7。</red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null) {
            p.sendMessage(Ui.mm("<red>附近没有牌桌。</red>"));
            return;
        }
        int idx = n - 1;
        table.rules = table.rules.withToggle(idx);
        boolean on = table.rules.get(idx);
        table.broadcastSeated(Ui.mm("<yellow>规则「" + TableRuleConfig.SHORT_LABELS[idx] + "」已" + (on ? "<green>开启</green>" : "<red>关闭</red>") + "。</yellow>"));
        plugin.tables.save();
        plugin.menus.openRulesMenu(p, table);
    }

    private void cmdLock(CommandSender sender, String[] args) {
        if (!sender.hasPermission("uno.admin")) {
            sender.sendMessage(Ui.mm("<red>规则只有管理员可以修改。</red>"));
            return;
        }
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。</red>"));
            return;
        }
        if (!canManage(sender, table)) {
            sender.sendMessage(Ui.mm("<red>只有房主或管理员可以锁定/解锁规则。</red>"));
            return;
        }
        table.rulesLocked = !table.rulesLocked;
        table.broadcastSeated(Ui.mm("<yellow>" + (table.rulesLocked ? "规则已被锁定。" : "规则已解锁。") + "</yellow>"));
        plugin.tables.save();
        sender.sendMessage(Ui.mm("<green>牌桌 #" + table.shortId() + " 的规则" + (table.rulesLocked ? "已锁定" : "已解锁") + "。</green>"));
        if (sender instanceof Player p) plugin.menus.openRulesMenu(p, table);
    }

    private void cmdAward(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Ui.mm("<red>该命令只能由玩家执行。</red>"));
            return;
        }
        UnoTable table = resolveForPlayer(p);
        if (table == null) {
            p.sendMessage(Ui.mm("<red>附近没有牌桌。</red>"));
            return;
        }
        if (!canManage(sender, table) && table.seatOf(p.getUniqueId()) == null) {
            p.sendMessage(Ui.mm("<red>只有房主、管理员或入座的玩家可以设置奖励。</red>"));
            return;
        }
        if (args.length > 1 && args[1].equalsIgnoreCase("clear")) {
            table.award = null;
            plugin.tables.save();
            p.sendMessage(Ui.mm("<green>已清除牌桌 #" + table.shortId() + " 的奖励。</green>"));
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand == null || hand.getType().isAir()) {
            p.sendMessage(Ui.mm("<red>请把要作为奖励的物品拿在主手，再执行 /uno award。</red>"));
            return;
        }
        table.award = hand.clone();
        plugin.tables.save();
        p.sendMessage(Ui.mm("<green>已把 <white>" + Ui.itemName(table.award) + "</white> 设为牌桌 #" + table.shortId() + " 的胜利奖励。</green>"));
    }

    private void cmdDebug(CommandSender sender, String[] args) {
        if (!sender.hasPermission("uno.admin")) {
            sender.sendMessage(Ui.mm("<red>只有管理员可以使用该命令。</red>"));
            return;
        }
        UnoTable table = resolve(sender, args.length > 1 ? args[1] : null);
        if (table == null) {
            sender.sendMessage(Ui.mm("<red>没有找到牌桌。</red>"));
            return;
        }
        StringBuilder sb = new StringBuilder("== UNO debug table " + table.id + " ==\n");
        sb.append("players=").append(table.seats.size()).append(" game=").append(table.game != null).append('\n');
        CardGame g = table.game;
        if (g != null) {
            sb.append("top=").append(g.topCard.displayName()).append(" deck=").append(g.deck.size())
                    .append(" discard=").append(g.discardDeck.size()).append(" drawCount=").append(g.drawCount)
                    .append(" phase=").append(g.currentPlayerPhase).append(" antiClockwise=").append(g.isAntiClockwise)
                    .append(" current=").append(g.getCurrentPlayer().name).append('\n');
        }
        for (Seat seat : Seat.values()) {
            CardPlayer cp = table.seats.get(seat);
            if (cp == null) {
                sb.append(seat.name()).append(": (empty)\n");
                continue;
            }
            sb.append(seat.name()).append(": ").append(cp.name)
                    .append(cp.takeover ? " [BOT takeover]" : cp.isBot() ? " [BOT]" : "").append(" hand(")
                    .append(cp.hand.size()).append(")=").append(describeCardList(cp.hand)).append(" shouted=")
                    .append(cp.hasShoutedUno).append('\n');
        }
        for (String line : sb.toString().split("\n")) {
            sender.sendMessage(Ui.mm("<gray>" + line.replace("<", "&lt;") + "</gray>"));
        }
    }

    // -------------------------------------------------------------- tab complete

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias,
                                      @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            String pref = args.length == 1 ? args[0].toLowerCase(Locale.ROOT) : "";
            for (String s : SUBS) {
                if (s.startsWith(pref)) out.add(s);
            }
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String pref = args[1].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "join", "doubt", "removebot" -> {
                    for (Seat s : Seat.values()) {
                        if (s.name().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(s.name().toLowerCase(Locale.ROOT));
                    }
                }
                case "vote" -> {
                    for (String v : new String[]{"yes", "no"}) {
                        if (v.startsWith(pref)) out.add(v);
                    }
                }
                case "rule" -> {
                    for (int i = 1; i <= 7; i++) out.add(String.valueOf(i));
                }
                case "play", "swap7" -> {
                    for (int i = 1; i <= 12; i++) out.add(String.valueOf(i));
                }
                case "remove", "info", "start", "stop", "reset", "lock", "debug", "bot", "award", "tp" -> {
                    for (UnoTable t : plugin.tables.all()) {
                        String id = t.shortId();
                        if (id.startsWith(pref)) out.add(id);
                    }
                }
                default -> {
                }
            }
        } else if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String pref = args[2].toLowerCase(Locale.ROOT);
            if (sub.equals("play")) {
                for (String c : new String[]{"red", "yellow", "green", "blue"}) {
                    if (c.startsWith(pref)) out.add(c);
                }
            } else if (sub.equals("swap7") || sub.equals("removebot")) {
                for (Seat s : Seat.values()) {
                    if (s.name().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(s.name().toLowerCase(Locale.ROOT));
                }
            } else if (sub.equals("join")) {
                for (Seat s : Seat.values()) {
                    if (s.name().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(s.name().toLowerCase(Locale.ROOT));
                }
            }
        }
        return out;
    }
}
