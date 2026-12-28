package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Inventory (chest) menus: every button is a real item in a 27-slot inventory.
 * The only clickable chat text left in the plugin is the server-wide wild-table invite.
 */
public class Menus {

    private final UnoPlugin plugin;

    public Menus(UnoPlugin plugin) {
        this.plugin = plugin;
    }

    public enum Kind {TABLE, RULES, COLOR, SWAP, DOUBT, VOTE}

    /** Marks our inventories and carries the table / card / action mapping. */
    public static final class Holder implements InventoryHolder {
        public final Kind kind;
        public final UUID tableId;
        public final int cardIndex;
        final Map<Integer, String> actions = new HashMap<>();
        private Inventory inventory;

        Holder(Kind kind, UUID tableId, int cardIndex) {
            this.kind = kind;
            this.tableId = tableId;
            this.cardIndex = cardIndex;
        }

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int SIZE = 27;

    private static String cardTag(Card card) {
        if (card == null) return "<gray>无</gray>";
        return "<color:" + card.displaySuit().hex() + "><bold>" + card.displayName() + "</bold></color>";
    }

    private static String stripTags(String s) {
        return s.replaceAll("<[^>]+>", "");
    }

    private Inventory create(Holder holder, String title) {
        Inventory inv = Bukkit.createInventory(holder, SIZE, Ui.mm(title));
        holder.setInventory(inv);
        return inv;
    }

    private static void put(Inventory inv, Holder holder, int slot, Material material, String name,
                            List<String> lore, String action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Ui.mm(name));
            if (lore != null && !lore.isEmpty()) {
                List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
                for (String line : lore) lines.add(Ui.mm(line));
                meta.lore(lines);
            }
            item.setItemMeta(meta);
        }
        inv.setItem(slot, item);
        if (action != null) holder.actions.put(slot, action);
    }

    private static void info(Inventory inv, int slot, Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Ui.mm(name));
            if (lore != null && !lore.isEmpty()) {
                List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
                for (String line : lore) lines.add(Ui.mm(line));
                meta.lore(lines);
            }
            item.setItemMeta(meta);
        }
        inv.setItem(slot, item);
    }

    public void openHelp(CommandSender sender) {
        String s = "<gold><bold>UNO 帮助</bold></gold> <dark_gray>UNO 牌桌插件</dark_gray>\n"
                + "<gray>游戏开始时，你的背包会被暂存并清空，换发 4 件 UNO 物品；牌局结束或主动退出时，你的背包会自动原样恢复。中途掉线会立刻恢复背包，并由 AI 接管你的手牌；重新上线后由你接着打。</gray>\n"
                + "<gold>快捷物品</gold>\n"
                + "<white>UNO 手牌</white> <dark_gray>—</dark_gray> 显示当前选中的牌面；<white>左键</white> 切到下一张，<white>右键</white> 打出；动作栏上方并排显示你的整手牌（金色边框为当前选中）\n"
                + "<white>摸牌</white> <dark_gray>—</dark_gray> 摸一张牌 / 过牌 / 承受罚抽\n"
                + "<white>喊 UNO</white> <dark_gray>—</dark_gray> 手牌只剩 1 张时喊出 UNO\n"
                + "<white>退出</white> <dark_gray>—</dark_gray> 退出游戏并恢复背包（若牌局进行中，本局会结束）\n"
                + "<gold>开始游戏</gold>\n"
                + "<gray>右键牌桌方块即可入座，再右键一次打开物品栏菜单——普通玩家的菜单里只有一个「开始游戏」按钮：牌桌上只有你一个真人时，会自动补齐 3 个机器人直接开局；还有别的真人时不能直接开，需要大家在物品栏菜单里投票，过半同意才会开局。</gray>\n"
                + "<gold>自动匹配 / 野外 UNO</gold>\n"
                + "<gray>第一位真人入座后，空位自动补满 3 个机器人，并向全服广播（点击可直接传送到牌桌并入座），<white>60 秒</white>后自动开局。用 <white>/uno wild</white> 可以在任意地点摆一桌野外 UNO，同样全服广播邀请，打完自动收摊。一局结束后机器人自动离场。</gray>\n"
                + "<gold>常用命令</gold>\n"
                + "<white>/uno wild</white> <dark_gray>—</dark_gray> 随地开一桌野外 UNO（不用牌桌，全服邀请，打完自动收摊）\n"
                + "<white>/uno vote &lt;yes|no&gt;</white> <dark_gray>—</dark_gray> 同意 / 拒绝对局开局投票\n"
                + "<white>/uno join [北|东|南|西]</white> <dark_gray>—</dark_gray> 入座\n"
                + "<white>/uno leave</white> <dark_gray>—</dark_gray> 离座 / 退出游戏\n"
                + "<white>/uno tp [牌桌编号]</white> <dark_gray>—</dark_gray> 传送到牌桌旁边并直接入座\n"
                + "<white>/uno menu</white> <dark_gray>—</dark_gray> 打开牌桌菜单 / 开始游戏\n"
                + "<white>/uno play &lt;序号&gt; [红|黄|绿|蓝]</white> <dark_gray>—</dark_gray> 打出第 N 张手牌\n"
                + "<white>/uno doubt [座位]</white> <dark_gray>—</dark_gray> 质疑没喊 UNO 的玩家\n"
                + "<white>/uno info</white> <dark_gray>—</dark_gray> 查看牌桌信息\n"
                + "<white>/uno list</white> <dark_gray>—</dark_gray> 列出全部牌桌\n"
                + "<gold>管理员命令</gold> <gray>（权限 uno.admin；规则只有管理员可以修改）</gray>\n"
                + "<white>/uno create</white> <dark_gray>—</dark_gray> 在面前放一张固定牌桌\n"
                + "<white>/uno start|stop|reset</white> <dark_gray>—</dark_gray> 开始 / 终止 / 重置牌局\n"
                + "<white>/uno rules</white>、<white>/uno rule &lt;1-7&gt;</white>、<white>/uno lock</white> <dark_gray>—</dark_gray> 规则设置\n"
                + "<white>/uno bot [名字]</white>、<white>/uno removebot &lt;座位&gt;</white>、<white>/uno remove</white>、<white>/uno award [clear]</white>\n"
                + "<gray>多数子命令可以带牌桌编号前缀，例如 /uno play ab12 3；不带时自动使用你所在的牌桌。</gray>";
        sender.sendMessage(Ui.mm(s));
    }

    // ------------------------------------------------------------------ table

    public void openTableMenu(Player player, UnoTable table) {
        CardGame game = table.game;
        boolean admin = player.hasPermission("uno.admin");
        boolean seated = table.seatOf(player.getUniqueId()) != null;
        Holder holder = new Holder(Kind.TABLE, table.id, -1);
        Inventory inv = create(holder, "UNO 牌桌 #" + table.shortId());

        List<String> infoLore = new ArrayList<>();
        if (game == null) {
            if (table.lobbyDeadline > 0) {
                long sec = Math.max(1, (table.lobbyDeadline - System.currentTimeMillis() + 999) / 1000);
                infoLore.add("<green>匹配中，" + sec + " 秒后自动开局</green>");
            } else {
                infoLore.add("<gray>等待开局</gray>");
            }
        } else {
            CardPlayer current = game.getCurrentPlayer();
            infoLore.add("<green>游戏进行中</green>");
            infoLore.add("<gray>顶牌：</gray>" + cardTag(game.topCard));
            if (current != null) infoLore.add("<gray>轮到：</gray><gold>" + current.name + "</gold>");
            infoLore.add("<gray>牌堆：</gray><white>" + game.deck.size() + "</white> 张");
            if (game.drawCount > 0) infoLore.add("<red>罚抽 " + game.drawCount + " 张</red>");
            infoLore.add("<gray>方向：</gray>" + (game.isAntiClockwise ? "逆时针" : "顺时针"));
        }
        if (table.temporary) infoLore.add("<aqua>野外牌桌：本局结束后自动收摊</aqua>");
        if (admin) infoLore.add("<dark_gray>管理员视图</dark_gray>");
        info(inv, 4, Material.PAPER, "<gold><bold>UNO 牌桌</bold></gold> <dark_gray>#" + table.shortId() + "</dark_gray>", infoLore);

        if (game == null) {
            if (seated) {
                if (table.startVoteDeadline > 0) {
                    long sec = Math.max(1, (table.startVoteDeadline - System.currentTimeMillis() + 999) / 1000);
                    put(inv, holder, 11, Material.LIME_WOOL, "<green><bold>同意</bold></green>",
                            List.of("同意现在开局", "开局投票剩余 " + sec + " 秒"), "vote_yes");
                    put(inv, holder, 15, Material.RED_WOOL, "<red><bold>拒绝</bold></red>",
                            List.of("拒绝现在开局"), "vote_no");
                } else {
                    put(inv, holder, 11, Material.LIME_CONCRETE, "<green><bold>开始游戏</bold></green>",
                            List.of("牌桌上只有你一个真人时：自动补齐 3 个机器人直接开局", "还有其他真人时：发起开局投票"), "start");
                }
                put(inv, holder, 15, Material.OAK_DOOR, "<gray>离开座位</gray>", List.of("退出本桌"), "leave");
            } else {
                put(inv, holder, 11, Material.LIME_CONCRETE, "<green><bold>入座</bold></green>", List.of("加入这张牌桌"), "join");
            }
            if (admin) {
                put(inv, holder, 9, Material.PLAYER_HEAD, "<aqua>添加电脑</aqua>", List.of("添加一个 AI 对手"), "bot");
                put(inv, holder, 13, Material.BOOK, "<yellow>规则设置</yellow>", List.of("查看和修改规则"), "rules");
                if (admin || player.getUniqueId().equals(table.owner)) {
                    put(inv, holder, 17, Material.TNT, "<red>拆除牌桌</red>", List.of("拆除这张牌桌"), "remove");
                }
            }
        } else {
            if (seated) {
                put(inv, holder, 11, Material.OAK_DOOR, "<red><bold>退出游戏</bold></red>", List.of("退出本局并恢复背包；本局会结束"), "leave");
                put(inv, holder, 15, Material.ENDER_EYE, "<yellow><bold>质疑 UNO</bold></yellow>", List.of("怀疑没喊 UNO 的玩家"), "doubt");
            } else if (table.hasReplaceableBot()) {
                put(inv, holder, 11, Material.PLAYER_HEAD, "<green>顶替机器人加入</green>", List.of("入座并接手机器人的手牌，立刻开始打牌"), "join");
            }
            if (admin) {
                put(inv, holder, 17, Material.BOOK, "<yellow>规则设置</yellow>", List.of("查看和修改规则"), "rules");
            }
        }
        player.openInventory(inv);
    }

    private List<String> seatLore(UnoTable table, Seat seat) {
        List<String> lore = new ArrayList<>();
        CardPlayer cp = table.seats.get(seat);
        if (cp == null) {
            lore.add("<dark_gray>空位</dark_gray>");
            return lore;
        }
        boolean current = table.game != null && table.game.getCurrentPlayer() != null
                && table.game.getCurrentPlayer().uuid.equals(cp.uuid);
        lore.add("<yellow>" + seat.cn + "</yellow> <white>" + cp.name + "</white>" + (current ? " <gold>(当前回合)</gold>" : ""));
        if (cp.takeover) lore.add("<green>AI 托管中</green>");
        else if (cp.isBot()) lore.add("<green>机器人</green>");
        if (table.game != null) lore.add("<gray>手牌 " + cp.hand.size() + " 张</gray>");
        if (cp.hasShoutedUno) lore.add("<red><bold>已喊 UNO!</bold></red>");
        return lore;
    }

    public static boolean canPlayNow(CardGame game, CardPlayer cp, Card card, TableRuleConfig rules, boolean myTurn) {
        if (game.topCard == null || card == null) return false;
        boolean cut = !myTurn && rules.jumpInEnabled() && game.drawCount == 0 && game.topCard.equals(card)
                && game.topCard.suit != Card.Suit.WILD;
        if (!myTurn && !cut) return false;
        if (game.drawCount > 0) {
            // A draw penalty is pending; only stacking another draw card is legal (and only
            // when stacking is enabled). The victim may always choose to draw instead.
            return rules.stackingEnabled() && card.family == Card.Family.DRAW && card.canPlayOn(game.topCard);
        }
        if (!card.canPlayOn(game.topCard)) return false;
        if (game.currentPlayerPhase == CardGame.PlayerPhase.DISCARD_DRAWN && game.forcePlayCard != null
                && !card.equals(game.forcePlayCard)) return false;
        if (card.isWildDrawFour() && !game.wildDrawFourLegal(cp, card, rules)) return false;
        return true;
    }

    // ------------------------------------------------------------------ rules

    public void openRulesMenu(Player player, UnoTable table) {
        Holder holder = new Holder(Kind.RULES, table.id, -1);
        Inventory inv = create(holder, "规则设置 #" + table.shortId());
        info(inv, 4, Material.BOOK, "<gold><bold>规则设置</bold></gold> <dark_gray>#" + table.shortId() + "</dark_gray>",
                List.of("<gray>点击下面的染料切换规则</gray>"));
        for (int i = 0; i < 7; i++) {
            boolean on = table.rules.get(i);
            put(inv, holder, 10 + i, on ? Material.LIME_DYE : Material.GRAY_DYE,
                    "<gold>" + (i + 1) + ". " + TableRuleConfig.LABELS[i] + "</gold>",
                    List.of(on ? "<green>已开启</green>" : "<dark_gray>已关闭</dark_gray>", "<yellow>点击切换这条规则</yellow>"),
                    "rule:" + i);
        }
        put(inv, holder, 20, Material.IRON_BARS, table.rulesLocked ? "<green>解锁规则</green>" : "<red>锁定规则</red>",
                List.of(table.rulesLocked ? "点击解锁规则" : "点击锁定规则"), "lock");
        put(inv, holder, 22, Material.ARROW, "<gold>返回牌桌</gold>", List.of("回到牌桌菜单"), "back");
        if (table.rulesLocked) info(inv, 8, Material.REDSTONE_TORCH, "<red>规则已锁定</red>", List.of("<red>解锁前只有管理员可以修改。</red>"));
        player.openInventory(inv);
    }

    private void toggleRule(Player p, UnoTable table, int idx) {
        if (!p.hasPermission("uno.admin")) {
            p.sendMessage(Ui.mm("<red>规则只有管理员可以修改。</red>"));
            return;
        }
        if (idx < 0 || idx > 6) return;
        table.rules = table.rules.withToggle(idx);
        boolean on = table.rules.get(idx);
        table.broadcastSeated(Ui.mm("<yellow>规则「" + TableRuleConfig.SHORT_LABELS[idx] + "」已" + (on ? "<green>开启</green>" : "<red>关闭</red>") + "。</yellow>"));
        plugin.tables.save();
        openRulesMenu(p, table);
    }

    private void toggleLock(Player p, UnoTable table) {
        if (!p.hasPermission("uno.admin")) {
            p.sendMessage(Ui.mm("<red>规则只有管理员可以修改。</red>"));
            return;
        }
        table.rulesLocked = !table.rulesLocked;
        table.broadcastSeated(Ui.mm("<yellow>" + (table.rulesLocked ? "规则已被锁定。" : "规则已解锁。") + "</yellow>"));
        plugin.tables.save();
        openRulesMenu(p, table);
    }

    // ------------------------------------------------------------------ color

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
        Holder holder = new Holder(Kind.COLOR, table.id, cardIndex);
        Inventory inv = create(holder, "选择转色后的颜色");
        info(inv, 4, Material.PAPER, "<gold><bold>选择转色后的颜色</bold></gold>",
                List.of("打出的牌：" + cardTag(card), "<gray>点击颜色后会立即打出这张牌</gray>"));
        Card.Suit[] suits = {Card.Suit.RED, Card.Suit.YELLOW, Card.Suit.GREEN, Card.Suit.BLUE};
        Material[] wool = {Material.RED_WOOL, Material.YELLOW_WOOL, Material.GREEN_WOOL, Material.BLUE_WOOL};
        int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < suits.length; i++) {
            Card.Suit s = suits[i];
            put(inv, holder, slots[i], wool[i], "<color:" + s.hex() + "><bold>" + s.cn + "色</bold></color>",
                    List.of("把这张牌当作该颜色打出"), "color:" + s.name());
        }
        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ seven swap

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
        Holder holder = new Holder(Kind.SWAP, table.id, cardIndex);
        Inventory inv = create(holder, "选择交换手牌的玩家");
        info(inv, 4, Material.PAPER, "<gold><bold>选择要交换手牌的玩家</bold></gold>",
                List.of("打出的牌：" + cardTag(card), "<gray>点击后将立即打出这张 7，并与所选玩家交换手牌</gray>"));
        int slot = 10;
        boolean any = false;
        for (Seat seat : Seat.values()) {
            CardPlayer other = table.seats.get(seat);
            if (other == null || other.uuid.equals(cp.uuid)) continue;
            any = true;
            put(inv, holder, slot++, Material.PLAYER_HEAD, "<gold>" + seat.cn + " · " + other.name + "</gold>",
                    List.of("<gray>手牌 " + other.hand.size() + " 张</gray>", "<yellow>点击与这名玩家交换手牌</yellow>"), "swap:" + seat.name());
        }
        if (!any) info(inv, 13, Material.BARRIER, "<red>没有可以交换手牌的其他玩家。</red>", List.of());
        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ doubt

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
        Holder holder = new Holder(Kind.DOUBT, table.id, -1);
        Inventory inv = create(holder, "质疑 UNO");
        info(inv, 4, Material.ENDER_EYE, "<gold><bold>质疑 UNO</bold></gold>",
                List.of("<gray>选择你怀疑没有喊 UNO 的玩家</gray>", "<gray>质疑成功时，对方罚抽 2 张并记为已喊 UNO。</gray>"));
        int slot = 10;
        boolean any = false;
        for (Seat seat : Seat.values()) {
            CardPlayer other = table.seats.get(seat);
            if (other == null || other.uuid.equals(cp.uuid)) continue;
            if (game.getCurrentPlayer() != null && game.getCurrentPlayer().uuid.equals(other.uuid)) continue;
            any = true;
            List<String> lore = new ArrayList<>();
            lore.add("<gray>手牌 " + other.hand.size() + " 张</gray>");
            if (other.hand.size() == 1 && !other.hasShoutedUno) lore.add("<red>只剩 1 张却没喊 UNO！</red>");
            lore.add("<yellow>点击质疑这名玩家</yellow>");
            put(inv, holder, slot++, Material.PLAYER_HEAD, "<yellow>" + seat.cn + " · " + other.name + "</yellow>", lore, "doubt:" + seat.name());
        }
        if (!any) info(inv, 13, Material.BARRIER, "<red>没有可以质疑的其他玩家。</red>", List.of());
        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ vote

    public void openVoteMenu(Player player, UnoTable table) {
        if (table.game != null || table.startVoteDeadline <= 0) return;
        if (table.seatOf(player.getUniqueId()) == null) return;
        Holder holder = new Holder(Kind.VOTE, table.id, -1);
        Inventory inv = create(holder, "UNO #" + table.shortId() + " 开局投票");
        int humans = table.humanSeatCount();
        int yes = table.voteYesCount();
        int no = table.voteNoCount();
        long sec = Math.max(1, (table.startVoteDeadline - System.currentTimeMillis() + 999) / 1000);
        info(inv, 4, Material.PAPER, "<gold><bold>开局投票</bold></gold> <dark_gray>#" + table.shortId() + "</dark_gray>",
                List.of("<gray>共 " + humans + " 名真人，过半同意即开局</gray>",
                        "<green>同意 " + yes + "</green> <gray>·</gray> <red>拒绝 " + no + "</red>",
                        "<yellow>剩余 " + sec + " 秒</yellow>",
                        "<gray>只有入座的真人玩家可以投票</gray>"));
        put(inv, holder, 11, Material.LIME_WOOL, "<green><bold>同意</bold></green>", List.of("同意现在开局"), "vote_yes");
        put(inv, holder, 15, Material.RED_WOOL, "<red><bold>拒绝</bold></red>", List.of("拒绝现在开局"), "vote_no");
        player.openInventory(inv);
    }

    /** Re-renders the vote inventory for every seated human that still has it open. */
    public void refreshVoteMenus(UnoTable table) {
        if (table.startVoteDeadline <= 0) return;
        for (CardPlayer cp : table.seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p == null) continue;
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h
                    && h.kind == Kind.VOTE && table.id.equals(h.tableId)) {
                openVoteMenu(p, table);
            }
        }
    }

    /** Closes any open vote inventory of this table. */
    public void closeVoteMenus(UnoTable table) {
        for (CardPlayer cp : table.seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p == null) continue;
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder h
                    && h.kind == Kind.VOTE && table.id.equals(h.tableId)) {
                p.closeInventory();
            }
        }
    }

    // ------------------------------------------------------------------ click dispatch

    public void handleClick(Player player, Holder holder, int rawSlot) {
        if (rawSlot < 0 || rawSlot >= SIZE) return;
        String action = holder.actions.get(rawSlot);
        if (action == null) return;
        UnoTable table = plugin.tables.get(holder.tableId);
        if (table == null) {
            player.closeInventory();
            return;
        }
        switch (holder.kind) {
            case TABLE -> {
                switch (action) {
                    case "start" -> {
                        player.closeInventory();
                        table.requestStart(player);
                    }
                    case "vote_yes" -> table.voteStart(player, true);
                    case "vote_no" -> table.voteStart(player, false);
                    case "join" -> {
                        player.closeInventory();
                        if (!table.join(player, null)) plugin.menus.openTableMenu(player, table);
                    }
                    case "leave" -> {
                        player.closeInventory();
                        plugin.commands.leaveFor(player);
                    }
                    case "doubt" -> plugin.menus.openDoubtMenu(player, table);
                    case "bot" -> {
                        if (table.game != null) {
                            send(player, "<red>游戏进行中，不能添加机器人。</red>");
                        } else {
                            table.addBot(null, player);
                        }
                    }
                    case "rules" -> plugin.menus.openRulesMenu(player, table);
                    case "remove" -> {
                        player.closeInventory();
                        if (!table.owner.equals(player.getUniqueId()) && !player.hasPermission("uno.admin")) {
                            send(player, "<red>只有房主或管理员可以拆除牌桌。</red>");
                        } else {
                            plugin.tables.removeTable(table);
                            send(player, "<green>已拆除牌桌 " + table.shortId() + "。</green>");
                        }
                    }
                    default -> {
                    }
                }
            }
            case RULES -> {
                if (action.startsWith("rule:")) toggleRule(player, table, Integer.parseInt(action.substring(5)));
                else if (action.equals("lock")) toggleLock(player, table);
                else if (action.equals("back")) openTableMenu(player, table);
            }
            case COLOR -> {
                if (action.startsWith("color:")) {
                    player.closeInventory();
                    plugin.commands.playIndex(player, table, holder.cardIndex, Card.Suit.valueOf(action.substring(6)));
                }
            }
            case SWAP -> {
                if (action.startsWith("swap:")) {
                    player.closeInventory();
                    plugin.commands.swap7Menu(player, table, holder.cardIndex, Seat.valueOf(action.substring(5)));
                }
            }
            case DOUBT -> {
                if (action.startsWith("doubt:")) {
                    player.closeInventory();
                    CardPlayer target = table.seats.get(Seat.valueOf(action.substring(6)));
                    if (target != null) plugin.commands.doubtFor(player, table, target);
                }
            }
            case VOTE -> {
                if (action.equals("vote_yes")) table.voteStart(player, true);
                else if (action.equals("vote_no")) table.voteStart(player, false);
            }
        }
    }

    private static void send(Player p, String miniMessage) {
        p.sendMessage(Ui.mm(miniMessage));
    }
}
