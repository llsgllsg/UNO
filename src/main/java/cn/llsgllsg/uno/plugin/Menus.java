package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Locale;

/**
 * Clickable chat menus built from MiniMessage commands.
 */
public class Menus {

    private final UnoPlugin plugin;

    public Menus(UnoPlugin plugin) {
        this.plugin = plugin;
    }

    private static String btn(String label, String command, String hover) {
        return "<click:run_command:'" + command + "'><hover:show_text:'" + hover + "'><bold>" + label + "</bold></hover></click>";
    }

    private static String cardTag(Card card) {
        if (card == null) return "<gray>无</gray>";
        return "<color:" + card.displaySuit().hex() + "><bold>" + card.displayName() + "</bold></color>";
    }

    public void openHelp(CommandSender sender) {
        String s = "<gold><bold>🃏 UNO 帮助</bold></gold> <dark_gray>UNO 牌桌插件</dark_gray>\n"
                + "<gray>游戏开始时，你的背包会被暂存并清空，换发 4 件 UNO 物品；牌局结束、主动退出或中途掉线时，你的背包会自动原样恢复。</gray>\n"
                + "<gold>快捷物品</gold>\n"
                + "<white>UNO 手牌</white> <dark_gray>—</dark_gray> 显示当前选中的牌面；<white>左键</white> 切到下一张，<white>右键</white> 打出；动作栏上方并排显示你的整手牌（金色边框为当前选中）\n"
                + "<white>摸牌</white> <dark_gray>—</dark_gray> 摸一张牌 / 过牌 / 承受罚抽（左键或右键都可以）\n"
                + "<white>喊 UNO</white> <dark_gray>—</dark_gray> 手牌只剩 1 张时喊出 UNO\n"
                + "<white>退出</white> <dark_gray>—</dark_gray> 退出游戏并恢复背包（若牌局进行中，本局会结束）\n"
                + "<gray>右键牌桌方块可以入座并打开牌桌菜单。掉线的玩家会立刻恢复背包，并由 AI 临时接管其手牌；重新上线后可继续亲手打。</gray>\n"
                + "<gold>自动匹配大厅</gold>\n"
                + "<gray>第一位真人入座时，空位会自动补满 3 个机器人，并发出全服可点击的广播；<white>60 秒</white>倒计时结束后自动开局。其他真人入座（或点广播传送）会顶替一个机器人，直接接手它的手牌。一局结束后机器人会自动离场；如果大厅里没有真人了，倒计时会取消、机器人也会清掉。</gray>\n"
                + "<gold>基础命令</gold>\n"
                + "<white>/uno create</white> <dark_gray>—</dark_gray> 在面前放一张牌桌并自动入座\n"
                + "<white>/uno menu</white> <dark_gray>—</dark_gray> 打开牌桌菜单\n"
                + "<white>/uno join [北|东|南|西]</white> <dark_gray>—</dark_gray> 入座\n"
                + "<white>/uno tp [牌桌编号]</white> <dark_gray>—</dark_gray> 传送到牌桌旁边并直接入座\n"
                + "<white>/uno leave</white> <dark_gray>—</dark_gray> 离座 / 退出游戏\n"
                + "<white>/uno start</white> <dark_gray>—</dark_gray> 开始游戏（至少 2 人）\n"
                + "<white>/uno bot [名字]</white> <dark_gray>—</dark_gray> 添加一个电脑玩家\n"
                + "<white>/uno play &lt;序号&gt; [红|黄|绿|蓝]</white> <dark_gray>—</dark_gray> 打出第 N 张手牌\n"
                + "<white>/uno doubt</white> <dark_gray>—</dark_gray> 质疑没喊 UNO 的玩家\n"
                + "<white>/uno rules</white> <dark_gray>—</dark_gray> 规则设置与锁定\n"
                + "<white>/uno rule &lt;1-7&gt;</white> <dark_gray>—</dark_gray> 切换某条规则\n"
                + "<white>/uno info</white> <dark_gray>—</dark_gray> 查看牌桌信息\n"
                + "<white>/uno list</white> <dark_gray>—</dark_gray> 列出全部牌桌\n"
                + "<white>/uno award [clear]</white> <dark_gray>—</dark_gray> 把手中物品设为本桌胜利奖励\n"
                + "<gold>管理员命令</gold> <gray>（权限 uno.admin）</gray>\n"
                + "<white>/uno stop</white> <dark_gray>—</dark_gray> 终止当前牌局\n"
                + "<white>/uno reset</white> <dark_gray>—</dark_gray> 重置牌桌（清空座位）\n"
                + "<white>/uno remove</white> <dark_gray>—</dark_gray> 拆除牌桌\n"
                + "<white>/uno removebot &lt;座位&gt;</white> <dark_gray>—</dark_gray> 移除电脑玩家\n"
                + "<white>/uno lock</white> <dark_gray>—</dark_gray> 锁定 / 解锁规则\n"
                + "<gray>多数子命令可以带牌桌编号前缀，例如 /uno play ab12 3；不带时自动使用你所在的牌桌。</gray>";
        sender.sendMessage(Ui.mm(s));
    }

    public void openTableMenu(Player player, UnoTable table) {
        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>🃏 UNO 牌桌</bold></gold> <dark_gray>#").append(table.shortId()).append("</dark_gray>");
        CardGame game = table.game;
        if (game == null) {
            if (table.lobbyDeadline > 0) {
                long sec = Math.max(1, (table.lobbyDeadline - System.currentTimeMillis() + 999) / 1000);
                sb.append(" <green>· ⏳ 匹配中，<yellow>").append(sec).append(" 秒</yellow>后自动开局</green>\n");
                sb.append("<gray>真人玩家加入会顶替机器人并接手它的手牌；倒计时结束时自动开始。</gray>\n");
            } else {
                sb.append(" <gray>· 等待开局</gray>\n");
            }
            sb.append("<gray>规则：</gray>");
            for (int i = 0; i < 7; i++) {
                boolean on = table.rules.get(i);
                sb.append(i == 0 ? " " : " <dark_gray>·</dark_gray> ");
                sb.append(on ? "<green>" : "<dark_gray><strike>").append(TableRuleConfig.SHORT_LABELS[i])
                        .append(on ? "</green>" : "</strike></dark_gray>");
            }
            if (table.rulesLocked) sb.append(" <gray>🔒</gray>");
            sb.append("\n");
            for (Seat seat : Seat.values()) sb.append(seatLine(table, seat)).append("\n");
            sb.append("\n");
            sb.append(btn("<gold>[ ▶ 开始游戏 ]</gold>", "/uno start", "至少 2 人即可开局"));
            sb.append("  ").append(btn("<aqua>[ 🤖 添加电脑 ]</aqua>", "/uno bot", "添加一个 AI 对手"));
            sb.append("  ").append(btn("<yellow>[ ⚙ 规则设置 ]</yellow>", "/uno rules", "查看和修改规则"));
            sb.append("\n");
            sb.append(btn("<gray>[ 🚪 离开座位 ]</gray>", "/uno leave", "退出本桌"));
            sb.append("  ").append(btn("<gray>[ 🔄 刷新 ]</gray>", "/uno menu", "刷新菜单"));
            sb.append("\n<gray>开局时会备份并清空你的背包、换发 UNO 物品；结束后自动恢复。</gray>");
            if (player.hasPermission("uno.admin") || player.getUniqueId().equals(table.owner)) {
                sb.append("\n<dark_gray>房主/管理员：</dark_gray> ").append(btn("<red>[ 🗑 拆除牌桌 ]</red>", "/uno remove", "拆除这张牌桌"));
            }
        } else {
            sb.append(" <green>· 游戏进行中</green>\n");
            sb.append("<gray>桌面顶牌：</gray>").append(cardTag(game.topCard));
            sb.append(" <gray>· 牌堆</gray> <white>").append(game.deck.size()).append("</white>");
            if (game.drawCount > 0) sb.append(" <red>· 罚抽 ").append(game.drawCount).append("</red>");
            sb.append("\n<gray>方向：</gray>").append(game.isAntiClockwise ? "逆时针" : "顺时针");
            CardPlayer current = game.getCurrentPlayer();
            if (current != null) {
                sb.append(" <gray>· 轮到：</gray><gold>").append(current.name).append("</gold>");
                if (current.uuid.equals(player.getUniqueId())) sb.append(" <green><bold>（你）</bold></green>");
            }
            sb.append("\n");
            for (Seat seat : Seat.values()) sb.append(seatLine(table, seat)).append("\n");
            sb.append("\n");
            boolean seated = table.seatOf(player.getUniqueId()) != null;
            if (seated) {
                sb.append(btn("<red>[ 🚪 退出游戏 ]</red>", "/uno leave", "退出本局并恢复背包；本局会结束"));
                sb.append("  ").append(btn("<yellow>[ 👀 质疑 UNO ]</yellow>", "/uno doubt", "怀疑没喊 UNO 的玩家"));
                sb.append("\n<gray>出牌请用快捷栏的「UNO 手牌」：左键切换选中的牌，右键打出；摸牌、喊 UNO、退出 都有对应的快捷物品。动作栏上方会并排显示你的整手牌。</gray>");
            } else {
                if (table.hasReplaceableBot()) {
                    sb.append(btn("<green>[ 🎮 顶替机器人加入 ]</green>", "/uno join", "入座并接手机器人的手牌，立刻开始打牌"));
                    sb.append("\n<gray>你正在观战。点击上面的按钮顶替一个机器人；否则等本局结束后再入座。</gray>");
                } else {
                    sb.append("<gray>你正在观战。游戏结束后可以由座位加入。</gray>");
                }
            }
            sb.append("\n").append(btn("<gray>[ 🔄 刷新 ]</gray>", "/uno menu", "刷新菜单"));
        }
        if (table.award != null) {
            sb.append("\n<gray>本桌奖励：</gray><white>").append(Ui.itemName(table.award)).append("</white>");
        }
        player.sendMessage(Ui.mm(sb.toString()));
    }

    private String seatLine(UnoTable table, Seat seat) {
        CardPlayer cp = table.seats.get(seat);
        if (cp == null) return "<dark_gray>" + seat.cn + "：空位</dark_gray>";
        StringBuilder sb = new StringBuilder();
        boolean current = table.game != null && table.game.getCurrentPlayer() != null
                && table.game.getCurrentPlayer().uuid.equals(cp.uuid);
        sb.append(current ? "<gold>▶ " : "<dark_gray> ").append("<yellow>").append(seat.cn).append("</yellow> <white>")
                .append(cp.name).append("</white>");
        if (cp.takeover) sb.append(" <green>[AI 托管]</green>");
        else if (cp.isBot()) sb.append(" <green>[AI]</green>");
        if (table.game != null) sb.append(" <gray>").append(cp.hand.size()).append(" 张</gray>");
        if (cp.hasShoutedUno) sb.append(" <red><bold>UNO!</bold></red>");
        return sb.toString();
    }

    public static boolean canPlayNow(CardGame game, CardPlayer cp, Card card, TableRuleConfig rules, boolean myTurn) {
        if (game.topCard == null || card == null) return false;
        boolean cut = !myTurn && rules.jumpInEnabled() && game.topCard.equals(card)
                && game.topCard.suit != Card.Suit.WILD;
        if (!myTurn && !cut) return false;
        if (!card.canPlayOn(game.topCard)) return false;
        if (game.drawCount > 0) {
            // A draw penalty is pending; only stacking is legal (and only when enabled).
            return rules.stackingEnabled();
        }
        if (game.currentPlayerPhase == CardGame.PlayerPhase.DISCARD_DRAWN && game.forcePlayCard != null
                && !card.equals(game.forcePlayCard)) return false;
        if (card.isWildDrawFour() && !game.wildDrawFourLegal(cp, card, rules)) return false;
        return true;
    }

    public void openRulesMenu(Player player, UnoTable table) {
        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>⚙ 规则设置</bold></gold> <dark_gray>#").append(table.shortId()).append("</dark_gray>\n");
        for (int i = 0; i < 7; i++) {
            boolean on = table.rules.get(i);
            sb.append("<gold>").append(i + 1).append(".</gold> ").append(TableRuleConfig.LABELS[i]).append(" — ")
                    .append(on ? "<green>已开启</green>" : "<dark_gray>已关闭</dark_gray>")
                    .append(" <click:run_command:'/uno rule ").append(i + 1).append("'><hover:show_text:'点击切换这条规则'><yellow>[ 切换 ]</yellow></hover></click>\n");
        }
        if (table.rulesLocked) {
            sb.append("<red>🔒 规则已锁定：解锁前只有管理员可以修改。</red>\n");
        } else {
            sb.append("<gray>点条目右侧〔切换〕修改；锁定后牌局中玩家无法再改规则。</gray>\n");
        }
        sb.append("\n").append(btn("<gold>[ 🔙 返回牌桌 ]</gold>", "/uno menu", "回到牌桌菜单"));
        sb.append("  ").append(btn(table.rulesLocked ? "<green>[ 🔓 解锁规则 ]</green>" : "<red>[ 🔒 锁定规则 ]</red>", "/uno lock", "锁定或解锁规则（需要权限）"));
        player.sendMessage(Ui.mm(sb.toString()));
    }

    public void openColorMenu(Player player, UnoTable table, int cardIndex) {
        CardPlayer cp = table.playerOf(player.getUniqueId());
        if (cp == null) {
            player.sendMessage(Ui.mm("<red>你不在该牌桌上。</red>"));
            return;
        }
        Card card = table.cardAtIndex(cp, cardIndex);
        if (card == null) {
            player.sendMessage(Ui.mm("<red>手牌序号无效，请用快捷栏的「UNO 手牌」确认要打出的牌。</red>"));
            return;
        }
        if (card.suit != Card.Suit.WILD) {
            player.sendMessage(Ui.mm("<red>这张牌不需要选择颜色。</red>"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>🎨 选择转色后的颜色</bold></gold> <dark_gray>·</dark_gray> ").append(cardTag(card)).append("\n");
        for (Card.Suit s : new Card.Suit[]{Card.Suit.RED, Card.Suit.YELLOW, Card.Suit.GREEN, Card.Suit.BLUE}) {
            sb.append("<click:run_command:'/uno play ").append(cardIndex).append(" ").append(s.name().toLowerCase(Locale.ROOT))
                    .append("'><hover:show_text:'把这张牌当作该颜色打出'><color:").append(s.hex()).append("><bold>[ ").append(s.cn)
                    .append(" 色 ]</bold></color></hover></click> ");
        }
        sb.append("\n<gray>点击颜色后会立即打出这张牌。</gray>");
        player.sendMessage(Ui.mm(sb.toString()));
    }

    public void openSwapMenu(Player player, UnoTable table, int cardIndex) {
        CardPlayer cp = table.playerOf(player.getUniqueId());
        if (cp == null) {
            player.sendMessage(Ui.mm("<red>你不在该牌桌上。</red>"));
            return;
        }
        Card card = table.cardAtIndex(cp, cardIndex);
        if (card == null) {
            player.sendMessage(Ui.mm("<red>手牌序号无效，请用快捷栏的「UNO 手牌」确认要打出的牌。</red>"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>🔁 选择要交换手牌的玩家</bold></gold> <dark_gray>·</dark_gray> 打出 ").append(cardTag(card)).append("\n");
        boolean any = false;
        for (Seat seat : Seat.values()) {
            CardPlayer other = table.seats.get(seat);
            if (other == null || other.uuid.equals(cp.uuid)) continue;
            any = true;
            sb.append("<click:run_command:'/uno swap7 ").append(cardIndex).append(" ").append(seat.name())
                    .append("'><hover:show_text:'与这名玩家交换手牌'><gold>[ ").append(seat.cn).append(" · ").append(other.name)
                    .append("（").append(other.hand.size()).append(" 张） ]</gold></hover></click> ");
        }
        if (!any) {
            sb.append("<red>没有可以交换手牌的其他玩家。</red>\n");
        } else {
            sb.append("\n<gray>点击后将立即打出这张 7，并与所选玩家交换手牌。</gray>");
        }
        player.sendMessage(Ui.mm(sb.toString()));
    }

    public void openDoubtMenu(Player player, UnoTable table) {
        CardGame game = table.game;
        if (game == null) {
            player.sendMessage(Ui.mm("<red>当前没有进行中的游戏。</red>"));
            return;
        }
        CardPlayer cp = table.playerOf(player.getUniqueId());
        if (cp == null) {
            player.sendMessage(Ui.mm("<red>你不在该牌桌上。</red>"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>👀 质疑 UNO</bold></gold> <dark_gray>·</dark_gray> <gray>选择你怀疑没有喊 UNO 的玩家</gray>\n");
        boolean any = false;
        for (Seat seat : Seat.values()) {
            CardPlayer other = table.seats.get(seat);
            if (other == null || other.uuid.equals(cp.uuid)) continue;
            if (game.getCurrentPlayer() != null && game.getCurrentPlayer().uuid.equals(other.uuid)) continue;
            any = true;
            sb.append("<click:run_command:'/uno doubt ").append(seat.name()).append("'><hover:show_text:'质疑这名玩家'><yellow>[ ")
                    .append(seat.cn).append(" · ").append(other.name).append(" · ").append(other.hand.size()).append(" 张");
            if (other.hand.size() == 1 && !other.hasShoutedUno) sb.append(" <red>← 只剩 1 张却没喊 UNO！</red>");
            sb.append(" ]</yellow></hover></click>\n");
        }
        if (!any) sb.append("<red>没有可以质疑的其他玩家。</red>\n");
        sb.append("<gray>质疑成功（对方手牌只剩 1 张却没喊 UNO）时，对方罚抽 2 张并记为已喊 UNO。</gray>");
        player.sendMessage(Ui.mm(sb.toString()));
    }
}
