package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.ActionReport;
import cn.llsgllsg.uno.plugin.game.AutoPlayer;
import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.Effect;
import cn.llsgllsg.uno.plugin.game.Shard;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.joml.AxisAngle4f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Level;

/**
 * One UNO table: seats, a running {@link CardGame}, text/item displays and all
 * player-facing actions. Ported from the UNO table block entity.
 */
public class UnoTable {

    public static final double OFFLINE_DISTANCE = 20.0;
    public static final double SOUND_RADIUS = 24.0;
    public static final int INITIAL_CARDS = 7;

    /**
     * The mod's logical sound ids (see uno assets/minecraft/sounds.json) are not
     * vanilla sound events, so map every one of them to an existing vanilla sound.
     * (The mod's own audio assets are all-rights-reserved and are not shipped here.)
     */
    private static final Map<String, String> SOUND_MAP = Map.ofEntries(
            Map.entry("game.play", "minecraft:entity.painting.place"),
            Map.entry("game.draw", "minecraft:block.sand.break"),
            Map.entry("game.draw_multi", "minecraft:entity.villager.no"),
            Map.entry("game.pass", "minecraft:entity.player.attack.weak"),
            Map.entry("game.swap_hand", "minecraft:ui.stonecutter.cut"),
            Map.entry("game.hand_swap", "minecraft:item.book.put"),
            Map.entry("game.turn_notice", "minecraft:block.amethyst_block.resonate"),
            Map.entry("game.turn_notice_again", "minecraft:block.amethyst_cluster.break"),
            Map.entry("game.win", "minecraft:ui.toast.challenge_complete"),
            Map.entry("game.uno_shout", "minecraft:entity.villager.celebrate"),
            Map.entry("game.uno_shout_invalid", "minecraft:block.bell.use"),
            Map.entry("game.doubt_success", "minecraft:block.bell.use")
    );

    private static String vanillaSound(String modSoundId) {
        if (modSoundId == null) return null;
        if (SOUND_MAP.containsKey(modSoundId)) return SOUND_MAP.get(modSoundId);
        // Already a vanilla sound id (or a namespaced one) is played unchanged.
        return modSoundId.indexOf(':') >= 0 ? modSoundId : "minecraft:" + modSoundId;
    }

    public final UnoPlugin plugin;
    public final UUID id;
    public final String worldName;
    /** Base (plank) block coordinates; the table occupies x..x+1, z..z+1. */
    public final int x;
    public final int y;
    public final int z;

    public UUID owner;
    public TableRuleConfig rules = TableRuleConfig.DEFAULT;
    public boolean rulesLocked = false;
    public final EnumMap<Seat, CardPlayer> seats = new EnumMap<>(Seat.class);

    public CardGame game = null;
    public List<Shard> stateShards = new ArrayList<>();
    public long stateChangedAt = 0;
    public ItemStack award = null;

    public long autoActAt = 0;
    public long botStartAt = 0;
    public boolean suppressAutoStart = false;
    public int botCounter = 0;
    /** Epoch ms at which the current auto lobby countdown expires; 0 when no lobby is waiting. */
    public long lobbyDeadline = 0;
    public long lobbyStartedAt = 0;
    public static final long LOBBY_WAIT_MS = 60_000L;
    private long lastLobbySyncSecond = -1;
    /** True for an improvised "/uno wild" table: no blocks, not persisted, removed after the round. */
    public boolean temporary = false;
    /** Start-vote state for tables with several humans; 0 means no vote is running. */
    public long startVoteDeadline = 0;
    public static final long START_VOTE_MS = 30_000L;
    private final Map<UUID, Boolean> startVotes = new HashMap<>();
    private UUID voteInitiator = null;
    /** Names of players / robots that already left their seat, so the final score board can still show them. */
    private final Map<UUID, String> knownNames = new HashMap<>();

    // --- visual entities: texts are shared, cards are spawned privately per nearby viewer ---
    private final List<Entity> displays = new ArrayList<>();
    private TextDisplay stateDisplay;
    private final EnumMap<Seat, TextDisplay> seatLabels = new EnumMap<>(Seat.class);
    // --- logical card slots on the table ---
    private static final int DISCARD_SLOTS = 8;
    private static final float DISCARD_SCALE = 0.25f;
    private static final int DECK_SLOTS = 3;
    private static final int SLOT_TOP = 0;
    private static final int SLOT_DECK_START = 1;
    private static final int SLOT_DISCARD_START = SLOT_DECK_START + DECK_SLOTS;
    private static final int SLOT_COUNT = SLOT_DISCARD_START + DISCARD_SLOTS;
    /** Scale applied on top of the 16px-per-block item model space. */
    private static final float CARD_SCALE = 0.375f;
    /** Horizontal range within which players get their own copy of the card displays. */
    private static final double CARD_FACING_RANGE = 24.0;
    private static final double CARD_FACING_RANGE2 = CARD_FACING_RANGE * CARD_FACING_RANGE;
    // --- sync caches ---
    private String lastStateText = null;
    private final EnumMap<Seat, String> lastSeatText = new EnumMap<>(Seat.class);

    private final Random random = new Random();

    /** One logical card position on the table (shared by every viewer's display copy). */
    private static final class CardSlot {
        final double cx;
        final double bottomY;
        final double cz;
        final float scale;
        /** Extra rotation, used to fan the deck pile slightly. */
        final float yawOffset;

        CardSlot(double cx, double bottomY, double cz, float scale, float yawOffset) {
            this.cx = cx;
            this.bottomY = bottomY;
            this.cz = cz;
            this.scale = scale;
            this.yawOffset = yawOffset;
        }
    }

    private final CardSlot[] cardSlots = new CardSlot[SLOT_COUNT];
    /** Model id per slot; 0 means the slot is empty (shows nothing). */
    private final int[] slotModels = new int[SLOT_COUNT];

    /**
     * Card display copies for one viewer. Every viewer gets a private set of ItemDisplays
     * (hidden from everybody else) so that each card can be oriented to face that viewer:
     * a single shared ItemDisplay can only face one direction.
     */
    private static final class ViewerCards {
        final UUID viewerId;
        final ItemDisplay[] items = new ItemDisplay[SLOT_COUNT];
        final float[] facing = new float[SLOT_COUNT];

        ViewerCards(UUID viewerId) {
            this.viewerId = viewerId;
            java.util.Arrays.fill(facing, Float.NaN);
        }
    }

    private final Map<UUID, ViewerCards> viewerCards = new HashMap<>();

    public UnoTable(UnoPlugin plugin, UUID id, String worldName, int x, int y, int z) {
        this.plugin = plugin;
        this.id = id;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    // ------------------------------------------------------------- geometry

    public World world() {
        return Bukkit.getWorld(worldName);
    }

    public Location center() {
        World w = world();
        return w == null ? null : new Location(w, x + 1.0, y + 1.0, z + 1.0);
    }

    public double surfaceY() {
        return y + 1.0 + 1.0 / 16.0;
    }

    public String shortId() {
        return id.toString().substring(0, 4);
    }

    public boolean isTableBlock(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equals(worldName)) return false;
        int bx = loc.getBlockX(), by = loc.getBlockY(), bz = loc.getBlockZ();
        if (bz < z || bz > z + 1 || bx < x || bx > x + 1) return false;
        return by == y || by == y + 1;
    }

    // --------------------------------------------------------------- seats

    public Seat seatOf(UUID uuid) {
        if (uuid == null) return null;
        for (Map.Entry<Seat, CardPlayer> e : seats.entrySet()) {
            if (e.getValue().uuid.equals(uuid)) return e.getKey();
        }
        return null;
    }

    public CardPlayer playerOf(UUID uuid) {
        if (uuid == null) return null;
        for (CardPlayer cp : seats.values()) {
            if (cp.uuid.equals(uuid)) return cp;
        }
        return null;
    }

    public Seat firstFreeSeat() {
        for (Seat s : Seat.values()) {
            if (!seats.containsKey(s)) return s;
        }
        return null;
    }

    public Seat nearestSeat(Location loc) {
        double dx = loc.getX() - (x + 1.0);
        double dz = loc.getZ() - (z + 1.0);
        if (Math.abs(dx) >= Math.abs(dz)) return dx >= 0 ? Seat.EAST : Seat.WEST;
        return dz >= 0 ? Seat.SOUTH : Seat.NORTH;
    }

    public List<CardPlayer> orderedPlayers() {
        List<CardPlayer> list = new ArrayList<>();
        for (Seat s : Seat.values()) {
            CardPlayer cp = seats.get(s);
            if (cp != null) list.add(cp);
        }
        return list;
    }

    public String nameOf(UUID uuid) {
        if (uuid == null) return "？";
        CardPlayer cp = playerOf(uuid);
        if (cp != null) return cp.name;
        String known = knownNames.get(uuid);
        if (known != null) return known;
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        String offlineName = Bukkit.getOfflinePlayer(uuid).getName();
        if (offlineName != null) return offlineName;
        return uuid.toString().substring(0, 8);
    }

    public Map<UUID, String> knownNames() {
        return knownNames;
    }

    public List<Card> sortedHand(CardPlayer cp) {
        List<Card> list = new ArrayList<>(cp.hand);
        list.sort((a, b) -> Integer.compare(a.modelId(), b.modelId()));
        return list;
    }

    /** 1-based index into the sorted hand as displayed in the hand menu. */
    public Card cardAtIndex(CardPlayer cp, int index) {
        List<Card> list = sortedHand(cp);
        if (index < 1 || index > list.size()) return null;
        return list.get(index - 1);
    }

    // ------------------------------------------------------------ join/leave

    public boolean join(Player player) {
        return join(player, null);
    }

    public boolean join(Player player, Seat preferred) {
        UUID uuid = player.getUniqueId();
        if (seatOf(uuid) != null) {
            sendMsg(player, "<gray>你已在这张牌桌入座（" + seatOf(uuid).cn + "）。</gray>");
            plugin.menus.openTableMenu(player, this);
            return true;
        }
        for (UnoTable other : plugin.tables.all()) {
            if (other == this) continue;
            if (other.seatOf(uuid) != null) {
                if (other.game != null) {
                    sendMsg(player, "<red>你正在另一张牌桌上游戏，不能加入新牌桌。</red>");
                    return false;
                }
                other.leave(player, true);
            }
        }
        // A round is running: a real player may take over a robot's seat and its current hand.
        if (game != null) {
            Seat botSeat;
            if (preferred != null) {
                CardPlayer cur = seats.get(preferred);
                if (cur != null && !isReplaceableBot(cur)) {
                    sendMsg(player, "<red>" + preferred.cn + "边的座位已经被占用了。</red>");
                    return false;
                }
                botSeat = preferred;
            } else {
                botSeat = firstBotSeat();
            }
            if (botSeat == null) {
                sendMsg(player, "<red>游戏进行中，暂时不能加入牌桌。</red>");
                return false;
            }
            return replaceBotWithPlayer(player, botSeat);
        }
        // Idle table: sit down on a free seat, or replace a robot when the table is already full.
        Seat seat;
        if (preferred != null) {
            CardPlayer cur = seats.get(preferred);
            if (cur != null && !isReplaceableBot(cur)) {
                sendMsg(player, "<red>" + preferred.cn + "边的座位已经被占用了。</red>");
                return false;
            }
            seat = preferred;
        } else {
            seat = firstFreeSeat();
            if (seat == null) seat = firstBotSeat();
        }
        if (seat == null) {
            sendMsg(player, "<red>牌桌已满（4/4）。</red>");
            return false;
        }
        if (isReplaceableBot(seats.get(seat))) {
            return replaceBotWithPlayer(player, seat);
        }
        CardPlayer cp = new CardPlayer(uuid, player.getName());
        seats.put(seat, cp);
        knownNames.put(uuid, cp.name);
        suppressAutoStart = false;
        botStartAt = 0;
        removeForeignHandItems(player);
        removeHandItems(player);
        broadcastSeated(Ui.mm("<green>" + player.getName() + " 加入了牌桌（" + seat.cn + "）。</green>"));
        plugin.tables.save();
        sync();
        beginLobbyIfNeeded(player);
        plugin.menus.openTableMenu(player, this);
        return true;
    }

    public boolean leave(Player player, boolean force) {
        Seat seat = seatOf(player.getUniqueId());
        if (seat == null) {
            sendMsg(player, "<red>你不在该牌桌的任何座位上。</red>");
            return false;
        }
        if (game != null && !force) {
            sendMsg(player, "<red>游戏进行中，不能离开座位。</red>");
            return false;
        }
        CardPlayer cp = seats.remove(seat);
        if (!cp.isBot() || cp.takeover) knownNames.put(cp.uuid, cp.name);
        cp.hand.clear();
        cp.hasShoutedUno = false;
        removeHandItems(player);
        broadcastSeated(Ui.mm("<gray>" + cp.name + " 离开了牌桌。</gray>"));
        if (game == null && lobbyDeadline > 0) {
            if (hasHumanSeat()) {
                // Keep the lobby full: a robot takes the vacated seat.
                fillLobbyBots();
            } else {
                cancelLobby(true);
            }
        }
        plugin.tables.save();
        sync();
        return true;
    }

    // ------------------------------------------------------------- bot seats

    public boolean addBot(String name, CommandSender sender) {
        if (game != null) {
            sendMsg(sender, "<red>游戏进行中，不能添加机器人。</red>");
            return false;
        }
        Seat seat = firstFreeSeat();
        if (seat == null) {
            sendMsg(sender, "<red>牌桌已满（4/4）。</red>");
            return false;
        }
        CardPlayer cp = createBot(seat, name, true);
        suppressAutoStart = false;
        botStartAt = 0;
        broadcastSeated(Ui.mm("<green>" + cp.name + " 加入了牌桌（" + seat.cn + "）。</green>"));
        plugin.tables.save();
        sync();
        return true;
    }

    /** Creates a robot (or lobby robot when {@code autoStart} is false) and puts it on the seat. */
    private CardPlayer createBot(Seat seat, String name, boolean autoStart) {
        botCounter++;
        String botName = name == null || name.isBlank() ? "电脑" + botCounter : sanitizeName(name.trim());
        CardPlayer cp = new CardPlayer(UUID.randomUUID(), botName);
        cp.bot = new AutoPlayer(false, false, 0.2f, (byte) 0, autoStart, AutoPlayer.SevenZeroStrategy.SMART);
        seats.put(seat, cp);
        knownNames.put(cp.uuid, botName);
        return cp;
    }

    /** A pure robot seat can be replaced by a real player; AI-taken-over human seats cannot. */
    public boolean isReplaceableBot(CardPlayer cp) {
        return cp != null && cp.isBot() && !cp.takeover;
    }

    public boolean hasReplaceableBot() {
        for (CardPlayer cp : seats.values()) if (isReplaceableBot(cp)) return true;
        return false;
    }

    public boolean hasHumanSeat() {
        for (CardPlayer cp : seats.values()) if (!cp.isBot()) return true;
        return false;
    }

    public Seat firstBotSeat() {
        for (Seat s : Seat.values()) {
            if (isReplaceableBot(seats.get(s))) return s;
        }
        return null;
    }

    /** Fills every free seat with a quiet lobby robot; returns true when at least one was added. */
    private boolean fillLobbyBots() {
        boolean added = false;
        for (Seat s : Seat.values()) {
            if (!seats.containsKey(s)) {
                createBot(s, null, false);
                added = true;
            }
        }
        return added;
    }

    /**
     * Called when a human takes a seat on an idle table: fills the remaining seats with 3 robots
     * (when they are the first player), starts the 60 second countdown and broadcasts a
     * server-wide clickable invitation to teleport to this table.
     */
    public void beginLobbyIfNeeded(Player trigger) {
        if (game != null || lobbyDeadline > 0 || !hasHumanSeat()) return;
        fillLobbyBots();
        long now = System.currentTimeMillis();
        lobbyStartedAt = now;
        lobbyDeadline = now + LOBBY_WAIT_MS;
        lastLobbySyncSecond = -1;
        botStartAt = 0;
        suppressAutoStart = false;
        announceLobby(trigger);
        plugin.tables.save();
        sync();
    }

    private void announceLobby(Player trigger) {
        String who = trigger == null ? "有玩家" : trigger.getName();
        int bots = 0;
        for (CardPlayer cp : seats.values()) if (isReplaceableBot(cp)) bots++;
        String title = temporary
                ? "<gold><bold>野外 UNO 开局啦！</bold></gold> <yellow>" + who + " 随手摆了一桌野外 UNO"
                : "<gold><bold>UNO 牌桌 #" + shortId() + " 开始匹配！</bold></gold> <yellow>" + who + " 已入座";
        String text = title + "，#" + shortId() + "，" + bots + " 个机器人陪玩，<red><bold>60 秒</bold></red>后自动开局。</yellow>\n"
                + "<click:run_command:'/uno tp " + shortId() + "'><hover:show_text:'点击传送到这桌 UNO 并入座；真人会顶替一个机器人！'><aqua><bold>[ 点击传送并加入 ]</bold></aqua></hover></click>"
                + " <gray>· 真人加入可直接顶替机器人，快来抢座！</gray>";
        Component msg = Ui.mm(text);
        for (Player online : Bukkit.getOnlinePlayers()) online.sendMessage(msg);
        plugin.getLogger().info("UNO lobby #" + shortId() + " started by " + who + "; " + bots
                + " robot(s) filled in, auto-start in 60s.");
    }

    /** Stops the countdown; with {@code removeBots} every pure robot seat is removed as well. */
    private void cancelLobby(boolean removeBots) {
        lobbyDeadline = 0;
        lobbyStartedAt = 0;
        lastLobbySyncSecond = -1;
        botStartAt = 0;
        if (removeBots) {
            Iterator<Map.Entry<Seat, CardPlayer>> it = seats.entrySet().iterator();
            while (it.hasNext()) {
                CardPlayer cp = it.next().getValue();
                if (isReplaceableBot(cp)) {
                    knownNames.put(cp.uuid, cp.name);
                    it.remove();
                }
            }
        }
        plugin.tables.save();
        sync();
    }

    /**
     * Seats a real player in place of a robot. During a lobby this simply swaps the seat owner;
     * during a running round the player inherits the robot's hand, gets a backed-up inventory and
     * can play immediately.
     */
    private boolean replaceBotWithPlayer(Player player, Seat seat) {
        CardPlayer cp = seats.get(seat);
        if (!isReplaceableBot(cp)) return false;
        String oldName = cp.name;
        knownNames.put(cp.uuid, cp.name);
        cp.uuid = player.getUniqueId();
        cp.name = player.getName();
        cp.bot = null;
        cp.takeover = false;
        knownNames.put(cp.uuid, cp.name);
        boolean midGame = game != null;
        if (midGame) {
            if (plugin.backups.has(player.getUniqueId())) plugin.backups.restore(player);
            plugin.backups.capture(player);
            player.getInventory().clear();
            giveUnoItems(player);
            autoActAt = 0;
        } else {
            removeForeignHandItems(player);
            removeHandItems(player);
        }
        suppressAutoStart = false;
        botStartAt = 0;
        broadcastSeated(Ui.mm("<green>" + player.getName() + " 加入了牌桌（" + seat.cn + "），顶替了机器人 "
                + oldName + "。</green>"));
        plugin.tables.save();
        sync();
        if (midGame) ensureHandItem(player);
        beginLobbyIfNeeded(player);
        plugin.menus.openTableMenu(player, this);
        return true;
    }

    public boolean removeBot(Seat seat, CommandSender sender) {
        CardPlayer cp = seats.get(seat);
        if (cp == null) {
            sendMsg(sender, "<red>该座位是空的。</red>");
            return false;
        }
        if (!cp.isBot()) {
            sendMsg(sender, "<red>该座位上是玩家，不是机器人。</red>");
            return false;
        }
        if (game != null) {
            sendMsg(sender, "<red>游戏进行中，不能移除机器人。</red>");
            return false;
        }
        seats.remove(seat);
        broadcastSeated(Ui.mm("<gray>" + cp.name + " 离开了牌桌。</gray>"));
        plugin.tables.save();
        sync();
        return true;
    }

    private static String sanitizeName(String name) {
        String s = name.replace('<', ' ').replace('>', ' ').trim();
        if (s.length() > 16) s = s.substring(0, 16);
        return s.isEmpty() ? "机器人" : s;
    }

    // -------------------------------------------------------- game lifecycle

    public boolean startGame(CommandSender sender) {
        if (game != null) {
            sendMsg(sender, "<red>游戏已经在进行中了。</red>");
            return false;
        }
        if (seats.size() < 2) {
            sendMsg(sender, "<red>至少需要 2 名玩家才能开始游戏。</red>");
            return false;
        }
        List<CardPlayer> list = orderedPlayers();
        CardPlayer initiator = null;
        if (sender instanceof Player p) initiator = playerOf(p.getUniqueId());
        if (initiator == null) initiator = list.get(0);
        game = new CardGame(list);
        ActionReport report = game.initiate(initiator, INITIAL_CARDS, rules);
        if (report.isFail()) {
            game = null;
            for (Shard s : report.shards) {
                if (s.lifecycle() == Shard.Lifecycle.REJECTION) sendMsg(sender, Ui.describeShard(s, this));
            }
            sync();
            return false;
        }
        autoActAt = 0;
        botStartAt = 0;
        suppressAutoStart = false;
        lobbyDeadline = 0;
        lobbyStartedAt = 0;
        lastLobbySyncSecond = -1;
        cancelStartVote();
        prepareInventories();
        handleReport(report, initiator);
        return true;
    }

    public void stopGame(CommandSender sender) {
        if (game == null) {
            sendMsg(sender, "<red>当前没有进行中的游戏。</red>");
            return;
        }
        ActionReport report = ActionReport.builder();
        report.shard(Shard.system("游戏已被管理员终止。"));
        report.shouldDestroyGame = true;
        handleReport(report, null);
    }

    public void resetTable() {
        if (game != null) {
            ActionReport report = ActionReport.builder();
            report.shard(Shard.system("牌桌已重置。"));
            report.shouldDestroyGame = true;
            handleReport(report, null);
        }
        for (Map.Entry<Seat, CardPlayer> e : seats.entrySet()) {
            CardPlayer cp = e.getValue();
            if (!cp.isBot()) {
                Player online = Bukkit.getPlayer(cp.uuid);
                if (online != null) removeHandItems(online);
            }
        }
        seats.clear();
        botCounter = 0;
        stateShards = new ArrayList<>(List.of(Shard.system("牌桌已重置。")));
        stateChangedAt = System.currentTimeMillis();
        suppressAutoStart = false;
        autoActAt = 0;
        botStartAt = 0;
        lobbyDeadline = 0;
        lobbyStartedAt = 0;
        lastLobbySyncSecond = -1;
        cancelStartVote();
        plugin.tables.save();
        sync();
    }

    /** Called when a report carries shouldDestroyGame. */
    private void cleanupAfterGame() {
        game = null;
        autoActAt = 0;
        botStartAt = 0;
        lobbyDeadline = 0;
        lobbyStartedAt = 0;
        lastLobbySyncSecond = -1;
        cancelStartVote();
        // Do not let bots instantly start the next round; require a human action.
        suppressAutoStart = true;
        for (CardPlayer cp : seats.values()) {
            cp.hand.clear();
            cp.hasShoutedUno = false;
            cp.swapGeneration = 0;
        }
        // Give every online player their backed-up inventory back, then hand AI-taken-over
        // seats back to their owners (or drop the seat when the owner is still offline).
        restoreInventories();
        Iterator<Map.Entry<Seat, CardPlayer>> it = seats.entrySet().iterator();
        while (it.hasNext()) {
            CardPlayer cp = it.next().getValue();
            if (!cp.takeover) continue;
            if (Bukkit.getPlayer(cp.uuid) != null) {
                cp.bot = null;
                cp.takeover = false;
            } else {
                it.remove();
            }
        }
        // The robots were only added for this round: remove every pure AI seat at the end of it.
        boolean removedBots = false;
        it = seats.entrySet().iterator();
        while (it.hasNext()) {
            CardPlayer cp = it.next().getValue();
            if (isReplaceableBot(cp)) {
                knownNames.put(cp.uuid, cp.name);
                it.remove();
                removedBots = true;
            }
        }
        if (removedBots) broadcastSeated(Ui.mm("<gray>机器人已自动离场。</gray>"));
        plugin.tables.save();
        if (temporary) plugin.tables.removeTable(this);
    }

    // ------------------------------------------------------------- main tick

    public void tick() {
        World w = world();
        if (w == null) return;
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return;
        if (displays.isEmpty() || displays.stream().anyMatch(e -> !e.isValid())) {
            spawnDisplays();
            if (displays.isEmpty()) return;
        }
        updateCardFacing(false);
        long now = System.currentTimeMillis();
        if (game == null) {
            tickIdle(now);
            return;
        }
        for (CardPlayer cp : seats.values()) {
            if (!cp.isBot()) {
                Player online = Bukkit.getPlayer(cp.uuid);
                if (online != null) {
                    ensureHandItem(online);
                }
            }
        }
        CardPlayer current = game.getCurrentPlayer();
        if (current == null) return;
        Player onlinePlayer = current.isBot() ? null : Bukkit.getPlayer(current.uuid);
        boolean aiControlled = current.isBot() || onlinePlayer == null;
        if (!aiControlled) {
            autoActAt = 0;
            return;
        }
        if (autoActAt == 0) {
            autoActAt = now + computeDelay(current);
            return;
        }
        if (now < autoActAt) return;
        autoActAt = 0;
        runAi(current);
    }

    private void tickIdle(long now) {
        boolean changed = false;
        Iterator<Map.Entry<Seat, CardPlayer>> it = seats.entrySet().iterator();
        while (it.hasNext()) {
            CardPlayer cp = it.next().getValue();
            if (cp.isBot()) continue;
            Player online = Bukkit.getPlayer(cp.uuid);
            boolean remove = false;
            if (online == null) {
                remove = true;
            } else if (!online.getWorld().getName().equals(worldName)) {
                remove = true;
            } else {
                Location c = center();
                if (c != null && online.getLocation().distanceSquared(c) > OFFLINE_DISTANCE * OFFLINE_DISTANCE) {
                    remove = true;
                    sendMsg(online, "<gray>你离牌桌太远，已自动离开座位。</gray>");
                }
            }
            if (remove) {
                it.remove();
                knownNames.put(cp.uuid, cp.name);
                changed = true;
                continue;
            }
            // Round is not running: nobody should be holding UNO items. Their own inventory
            // (restored after the previous round) is left untouched.
            removeHandItems(online);
        }
        if (changed) {
            broadcastSeated(Ui.mm("<gray>有玩家离开了牌桌。</gray>"));
            plugin.tables.save();
            sync();
        }
        if (temporary && lobbyDeadline <= 0 && !hasHumanSeat()) {
            plugin.tables.removeTable(this);
            return;
        }
        if (startVoteDeadline > 0) {
            checkStartVote(now >= startVoteDeadline);
            if (game != null) return;
        }
        if (lobbyDeadline > 0) {
            if (!hasHumanSeat()) {
                // Nobody is waiting any more: cancel the countdown and clean the robots away.
                cancelLobby(true);
                return;
            }
            if (seats.size() < 4 && fillLobbyBots()) {
                plugin.tables.save();
                sync();
            }
            if (now >= lobbyDeadline) {
                lobbyDeadline = 0;
                lobbyStartedAt = 0;
                lastLobbySyncSecond = -1;
                startGame(Bukkit.getConsoleSender());
                return;
            }
            long sec = (lobbyDeadline - now + 999) / 1000;
            if (sec != lastLobbySyncSecond) {
                lastLobbySyncSecond = sec;
                sync();
                sendLobbyActionBar(sec);
            }
            // The countdown replaces the classic "two bots start immediately" rule.
            return;
        }
        boolean botWantsStart = false;
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot() && cp.bot != null && cp.bot.startGame) botWantsStart = true;
        }
        if (botWantsStart && hasHumanSeat() && seats.size() >= 2 && !suppressAutoStart) {
            if (botStartAt == 0) {
                botStartAt = now + 1500;
            } else if (now >= botStartAt) {
                botStartAt = 0;
                startGame(Bukkit.getConsoleSender());
            }
        } else {
            botStartAt = 0;
        }
    }

    private void sendLobbyActionBar(long sec) {
        Component bar = Ui.mm("<gold>UNO #" + shortId() + "</gold> <gray>·</gray> <yellow>" + sec
                + " 秒后自动开局</yellow> <gray>·</gray> <white>真人加入可顶替机器人</white>");
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p != null) p.sendActionBar(bar);
        }
    }

    // ---------------------------------------------------------- start vote

    /**
     * Called when a player clicks "开始游戏": a lone human gets three robots and starts at once,
     * while a table with several humans has to pass a majority vote first.
     */
    public void requestStart(Player player) {
        if (game != null) {
            sendMsg(player, "<red>游戏已经在进行中了。</red>");
            return;
        }
        if (seatOf(player.getUniqueId()) == null) {
            sendMsg(player, "<red>请先入座再开始游戏。</red>");
            return;
        }
        int humans = humanSeatCount();
        if (player.hasPermission("uno.admin") || humans <= 1) {
            fillLobbyBots();
            startGame(player);
            return;
        }
        if (startVoteDeadline > 0) {
            sendMsg(player, "<yellow>已经开始投票了，请在物品栏的投票界面里选择「同意」或「拒绝」。</yellow>");
            plugin.menus.openVoteMenu(player, this);
            return;
        }
        beginStartVote(player);
    }

    public int humanSeatCount() {
        int n = 0;
        for (CardPlayer cp : seats.values()) {
            if (!cp.isBot()) n++;
        }
        return n;
    }

    private void beginStartVote(Player initiator) {
        startVoteDeadline = System.currentTimeMillis() + START_VOTE_MS;
        startVotes.clear();
        voteInitiator = initiator.getUniqueId();
        startVotes.put(initiator.getUniqueId(), true);
        broadcastSeated(Ui.mm("<gold><bold>UNO #" + shortId() + " 开局投票</bold></gold> <yellow>" + initiator.getName()
                + " 想开始游戏（共 " + humanSeatCount() + " 名真人）。</yellow> <gray>30 秒内过半真人同意即开局，请在物品栏的投票界面中投票。</gray>"));
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p != null) plugin.menus.openVoteMenu(p, this);
        }
        checkStartVote(false);
    }

    /** Number of "yes" votes in the current start vote. */
    public int voteYesCount() {
        int n = 0;
        for (Boolean v : startVotes.values()) if (Boolean.TRUE.equals(v)) n++;
        return n;
    }

    /** Number of "no" votes in the current start vote. */
    public int voteNoCount() {
        int n = 0;
        for (Boolean v : startVotes.values()) if (Boolean.FALSE.equals(v)) n++;
        return n;
    }

    /** Records a vote of a seated human; returns true when the vote was accepted. */
    public boolean voteStart(Player player, boolean yes) {
        if (game != null || startVoteDeadline <= 0) {
            sendMsg(player, "<yellow>当前没有进行中的开局投票。</yellow>");
            return false;
        }
        CardPlayer cp = playerOf(player.getUniqueId());
        if (cp == null || cp.isBot()) {
            sendMsg(player, "<red>只有入座的真人玩家可以投票。</red>");
            return false;
        }
        Boolean previous = startVotes.put(player.getUniqueId(), yes);
        if (previous == null || previous != yes) {
            broadcastSeated(Ui.mm("<gray>" + player.getName() + (yes ? " 同意了开局。</gray>" : " 拒绝了开局。</gray>")));
        }
        checkStartVote(false);
        if (startVoteDeadline > 0) plugin.menus.refreshVoteMenus(this);
        return true;
    }

    private void checkStartVote(boolean timeout) {
        if (startVoteDeadline <= 0 || game != null) return;
        int humans = 0, yes = 0, no = 0;
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot()) continue;
            humans++;
            Boolean v = startVotes.get(cp.uuid);
            if (v == null) continue;
            if (v) yes++;
            else no++;
        }
        if (humans == 0) {
            cancelStartVote();
            return;
        }
        if (yes * 2 > humans) {
            UUID init = voteInitiator;
            cancelStartVote();
            fillLobbyBots();
            Player initiator = init == null ? null : Bukkit.getPlayer(init);
            broadcastSeated(Ui.mm("<green><bold>投票通过（" + yes + "/" + humans + " 同意），牌局开始！</bold></green>"));
            startGame(initiator != null ? initiator : Bukkit.getConsoleSender());
            return;
        }
        if (no * 2 >= humans || yes + no >= humans || timeout) {
            cancelStartVote();
            broadcastSeated(Ui.mm("<yellow>开局投票未通过，牌局继续等待。可以稍后再点「开始游戏」发起投票。</yellow>"));
        }
    }

    private void cancelStartVote() {
        boolean wasVoting = startVoteDeadline > 0;
        startVoteDeadline = 0;
        startVotes.clear();
        voteInitiator = null;
        if (wasVoting) plugin.menus.closeVoteMenus(this);
    }

    private long computeDelay(CardPlayer cp) {
        if (cp.isBot() && cp.bot != null) {
            byte d = cp.bot.noDelay;
            if (d <= 0) return 450 + random.nextInt(450);
            if (d == 1) return 200;
            return 30;
        }
        return 1500;
    }

    private static AutoPlayer fallbackAi() {
        return new AutoPlayer(false, false, 0.2f, (byte) 1, false, AutoPlayer.SevenZeroStrategy.SMART);
    }

    private void runAi(CardPlayer current) {
        if (game == null) return;
        AutoPlayer ai = current.isBot() && current.bot != null ? current.bot : fallbackAi();
        Predicate<UUID> humanOnline = uuid -> Bukkit.getPlayer(uuid) != null;
        ActionReport report = null;
        try {
            report = ai.playAtGame(game, current, humanOnline, rules);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "AI move failed for " + current.name, ex);
        }
        if (report == null || report.isFail()) {
            try {
                report = fallbackAi().playAtGame(game, current, humanOnline, rules);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Fallback AI move failed for " + current.name, ex);
                report = null;
            }
        }
        if (report == null || report.isFail()) {
            report = game.playNoCard(current, rules);
        }
        if (report == null || report.isFail()) {
            ActionReport giveUp = ActionReport.builder();
            giveUp.shard(Shard.system("AI 无法继续行动，游戏已结束。"));
            giveUp.shouldDestroyGame = true;
            handleReport(giveUp, current);
            return;
        }
        handleReport(report, current);
    }

    // ------------------------------------------------------------- reporting

    public void handleReport(ActionReport report, CardPlayer actor) {
        if (report == null) return;
        CardGame currentGame = game;
        boolean destroy = report.shouldDestroyGame;
        List<Shard> newState = new ArrayList<>();
        for (Shard shard : report.shards) {
            switch (shard.lifecycle()) {
                case REJECTION -> {
                    if (actor != null) {
                        Player p = Bukkit.getPlayer(actor.uuid);
                        if (p != null) p.sendMessage(Ui.mm(Ui.describeShard(shard, this)));
                    }
                }
                case STATE -> {
                    newState.add(shard);
                    broadcastSeated(Ui.mm(Ui.describeShard(shard, this)));
                }
                case OUT_OF_BAND -> broadcastSeated(Ui.mm(Ui.describeShard(shard, this)));
            }
        }
        if (!newState.isEmpty()) {
            stateShards = newState;
            stateChangedAt = System.currentTimeMillis();
        }
        handleReportEffects(report, currentGame);
        if (destroy) {
            cleanupAfterGame();
        }
        sync();
    }

    private void handleReportEffects(ActionReport report, CardGame gameAtReport) {
        List<Effect> effects = new ArrayList<>(report.effects);
        // Play sounds at the table for the shards that carry no effect of their own
        // (turn notices, skip notifications) are already added by the game logic.
        for (Effect effect : effects) {
            long delayTicks = Math.max(0, effect.delayMs / 50L);
            Runnable task = () -> {
                try {
                    executeEffect(effect);
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Failed to run effect " + effect.kind, ex);
                }
            };
            if (delayTicks == 0) {
                Sched.region(plugin, center(), task);
            } else {
                Sched.regionLater(plugin, center(), delayTicks, task);
            }
        }
    }

    private void executeEffect(Effect e) {
        World w = world();
        switch (e.kind) {
            case SOUND -> {
                if (e.soundId == null) return;
                String sound = vanillaSound(e.soundId);
                if (e.target != null) {
                    Player p = Bukkit.getPlayer(e.target);
                    if (p != null) p.playSound(p.getLocation(), sound, SoundCategory.PLAYERS, 1.0f, 1.0f);
                } else if (w != null) {
                    Location c = new Location(w, x + 1.0, surfaceY(), z + 1.0);
                    for (Player p : w.getPlayers()) {
                        if (p.getLocation().distanceSquared(c) <= SOUND_RADIUS * SOUND_RADIUS) {
                            p.playSound(c, sound, SoundCategory.PLAYERS, 1.0f, 1.0f);
                        }
                    }
                }
            }
            case GLOW -> {
                Player p = e.target == null ? null : Bukkit.getPlayer(e.target);
                if (p != null) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, Math.max(1, e.durationTicks),
                            0, false, false, false));
                }
            }
            case FIREWORK -> {
                Player p = e.target == null ? null : Bukkit.getPlayer(e.target);
                if (p == null || p.getWorld() == null) return;
                Firework fw = (Firework) p.getWorld().spawnEntity(p.getLocation(), EntityType.FIREWORK_ROCKET);
                FireworkMeta meta = fw.getFireworkMeta();
                int rgb = random.nextInt(4);
                Color color = switch (rgb) {
                    case 0 -> Color.fromRGB(0xD32F2F);
                    case 1 -> Color.fromRGB(0xE0A800);
                    case 2 -> Color.fromRGB(0x2E9B3B);
                    default -> Color.fromRGB(0x2A6FD6);
                };
                meta.addEffect(FireworkEffect.builder()
                        .withColor(color)
                        .withFade(Color.WHITE)
                        .with(FireworkEffect.Type.BALL)
                        .withTrail()
                        .build());
                meta.setPower(1);
                fw.setFireworkMeta(meta);
            }
            case REWARD -> {
                Player p = e.target == null ? null : Bukkit.getPlayer(e.target);
                if (p == null) return;
                if (award != null && !award.getType().isAir()) {
                    Map<Integer, ItemStack> leftover = p.getInventory().addItem(award.clone());
                    for (ItemStack l : leftover.values()) p.getWorld().dropItemNaturally(p.getLocation(), l);
                    p.sendMessage(Ui.mm("<gold>你获得了本桌奖励：</gold><white>" + Ui.itemName(award) + "</white>"));
                }
            }
            case PARTICLE -> {
                Player p = e.target == null ? null : Bukkit.getPlayer(e.target);
                if (p != null) {
                    p.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, p.getLocation().add(0, 1.0, 0),
                            Math.max(1, e.count), 0.4, 0.6, 0.4);
                }
            }
        }
    }

    // ------------------------------------------------------- hand item helpers

    // ------------------------------------------------------- inventory backup

    /** Saves and clears the inventories of all online human players, then hands out the UNO items. */
    private void prepareInventories() {
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p == null) continue;
            plugin.backups.capture(p);
            p.getInventory().clear();
            giveUnoItems(p);
        }
    }

    /** Puts the backed-up original inventory of every online seated player back. */
    private void restoreInventories() {
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot() && !cp.takeover) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p != null) plugin.backups.restore(p);
        }
    }

    /** Gives the hand item plus the three one-click items (draw / shout / leave). */
    private void giveUnoItems(Player player) {
        giveHandItem(player);
        for (HandItem.Action action : HandItem.Action.values()) giveActionItem(player, action);
    }

    private void giveActionItem(Player player, HandItem.Action action) {
        ItemStack item = plugin.handItem.renderAction(id, player.getUniqueId(), action);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        for (ItemStack l : leftover.values()) player.getWorld().dropItemNaturally(player.getLocation(), l);
    }

    /**
     * Called when a seated human disconnects in the middle of a round: restore their inventory
     * immediately and let the built-in AI take over the hand.
     */
    public void handleDisconnect(Player player) {
        handleDisconnect(player, true);
    }

    /**
     * @param restoreInventory false when the caller already restored the player's inventory on
     *                         the player's own thread (Folia cross-region disconnect)
     */
    public void handleDisconnect(Player player, boolean restoreInventory) {
        if (game == null) return;
        CardPlayer cp = playerOf(player.getUniqueId());
        if (cp == null || cp.takeover || cp.isBot()) return;
        if (restoreInventory && plugin.backups.has(player.getUniqueId())) plugin.backups.restore(player);
        cp.bot = fallbackAi();
        cp.takeover = true;
        autoActAt = 0;
        broadcastSeated(Ui.mm("<yellow>" + cp.name + " 掉线了，背包已恢复，由 AI 暂时接管其手牌；重新上线后可由本人继续。</yellow>"));
        plugin.tables.save();
    }

    /** Re-renders the player's UNO items to reflect the current hand and selected card. */
    public void ensureHandItem(Player player) {
        CardPlayer cp = playerOf(player.getUniqueId());
        if (cp == null) return;
        boolean found = false;
        java.util.EnumSet<HandItem.Action> present = java.util.EnumSet.noneOf(HandItem.Action.class);
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (plugin.handItem.isLegacyHandItem(it)) {
                // Hand item from a build using the old "uno" namespace: drop it, a fresh one is given below.
                player.getInventory().setItem(i, null);
                continue;
            }
            if (plugin.handItem.isActionItem(it)) {
                if (!id.equals(plugin.handItem.tableId(it)) || !player.getUniqueId().equals(plugin.handItem.bearer(it))) {
                    player.getInventory().setItem(i, null);
                    continue;
                }
                HandItem.Action kind = plugin.handItem.action(it);
                if (kind == null || !present.add(kind)) {
                    player.getInventory().setItem(i, null);
                }
                continue;
            }
            if (!plugin.handItem.isHandItem(it)) continue;
            if (id.equals(plugin.handItem.tableId(it))
                    && player.getUniqueId().equals(plugin.handItem.bearer(it))) {
                found = true;
                ItemStack updated = renderHandItem(cp, it);
                if (!updated.equals(it)) {
                    player.getInventory().setItem(i, updated);
                }
            }
        }
        if (!found) {
            giveHandItem(player);
        }
        for (HandItem.Action action : HandItem.Action.values()) {
            if (!present.contains(action)) giveActionItem(player, action);
        }
        sendHandActionBar(player, cp);
    }

    /** Builds the hand item showing the currently selected card face, its position and the total count. */
    public ItemStack renderHandItem(CardPlayer cp, ItemStack currentItem) {
        if (game == null || cp.hand.isEmpty()) {
            return plugin.handItem.render(id, cp.uuid, 0, 0, null, false);
        }
        int total = cp.hand.size();
        int index = plugin.handItem.index(currentItem);
        if (index < 1 || index > total) index = 1;
        Card card = cardAtIndex(cp, index);
        if (card == null) {
            index = 1;
            card = cardAtIndex(cp, index);
        }
        boolean myTurn = game.getCurrentPlayer() != null && game.getCurrentPlayer().uuid.equals(cp.uuid);
        boolean playable = card != null && Menus.canPlayNow(game, cp, card, rules, myTurn);
        return plugin.handItem.render(id, cp.uuid, index, total, card, playable);
    }

    /** Left-clicking the hand item cycles the selected card face to the next card in the sorted hand. */
    public void cycleHandItem(Player player) {
        CardPlayer cp = playerOf(player.getUniqueId());
        if (cp == null) return;
        if (game == null) {
            plugin.menus.openTableMenu(player, this);
            return;
        }
        int total = cp.hand.size();
        if (total <= 0) {
            sendMsg(player, "<gray>你现在没有手牌。</gray>");
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isValidHandItem(hand, player.getUniqueId())) {
            sendMsg(player, "<red>请把 UNO 手牌物品拿在主手再切换。</red>");
            return;
        }
        int cur = plugin.handItem.index(hand);
        if (cur < 1 || cur > total) cur = 1;
        int next = cur % total + 1;
        Card card = cardAtIndex(cp, next);
        boolean myTurn = game.getCurrentPlayer() != null && game.getCurrentPlayer().uuid.equals(cp.uuid);
        boolean playable = card != null && Menus.canPlayNow(game, cp, card, rules, myTurn);
        player.getInventory().setItemInMainHand(plugin.handItem.render(id, player.getUniqueId(), next, total, card, playable));
        player.playSound(player.getLocation(), "minecraft:item.book.page_turn", SoundCategory.PLAYERS, 0.6f, 1.25f);
        sendHandActionBar(player, cp);
    }

    /** Shows the selected card, hand count and playability in the action bar while holding the hand item. */
    public void sendHandActionBar(Player player, CardPlayer cp) {
        if (game == null) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isValidHandItem(hand, player.getUniqueId())) return;
        List<Card> sorted = sortedHand(cp);
        if (sorted.isEmpty()) return;
        int total = sorted.size();
        int index = plugin.handItem.index(hand);
        if (index < 1 || index > total) index = 1;
        Card card = sorted.get(index - 1);
        CardPlayer current = game.getCurrentPlayer();
        boolean myTurn = current != null && current.uuid.equals(cp.uuid);
        boolean playable = Menus.canPlayNow(game, cp, card, rules, myTurn);
        String state;
        if (myTurn) {
            state = playable ? "<green>可出</green>" : "<red>不可出</red>";
        } else if (playable) {
            state = "<gold>可抢出</gold>";
        } else {
            state = "<gray>等待 " + (current == null ? "?" : current.name) + "</gray>";
        }
        StringBuilder msg = new StringBuilder();
        msg.append("<color:").append(card.displaySuit().hex()).append("><bold>").append(card.displayName())
                .append("</bold></color> <dark_gray>|</dark_gray> <white>手牌 ").append(index).append("/").append(total)
                .append(" 张</white> ").append(state);
        if (total == 1 && !cp.hasShoutedUno) msg.append(" <bold><red>快喊 UNO！</red></bold>");
        Component bar = Hud.handRow(sorted, index)
                .append(Component.text("  "))
                .append(Ui.mm(msg.toString()));
        player.sendActionBar(bar);
    }

    public void giveHandItem(Player player) {
        ItemStack item = plugin.handItem.create(id, player.getUniqueId());
        CardPlayer cp = playerOf(player.getUniqueId());
        if (cp != null) item = renderHandItem(cp, item);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        for (ItemStack l : leftover.values()) player.getWorld().dropItemNaturally(player.getLocation(), l);
    }

    public void removeHandItems(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (plugin.handItem.isUnoItem(it) && id.equals(plugin.handItem.tableId(it))) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    public boolean isValidHandItem(ItemStack item, UUID bearer) {
        if (!plugin.handItem.isHandItem(item)) return false;
        UUID tid = plugin.handItem.tableId(item);
        UUID b = plugin.handItem.bearer(item);
        if (tid == null || !tid.equals(id)) return false;
        if (b == null || !b.equals(bearer)) return false;
        return seatOf(bearer) != null;
    }

    private void removeForeignHandItems(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (plugin.handItem.isUnoItem(it) && !id.equals(plugin.handItem.tableId(it))) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    // -------------------------------------------------------------- messaging

    public void broadcastSeated(Component message) {
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p != null) p.sendMessage(message);
        }
    }

    public void sendMsg(CommandSender sender, String miniMessage) {
        if (sender == null) return;
        sender.sendMessage(Ui.mm(miniMessage));
    }

    // ----------------------------------------------------------- display sync

    public void spawnDisplays() {
        removeDisplays();
        World w = world();
        if (w == null) return;
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return;
        double cx = x + 1.0, cz = z + 1.0, topY = surfaceY();
        cardSlots[SLOT_TOP] = new CardSlot(cx, topY + 0.012, cz, CARD_SCALE, 0f);
        for (int i = 0; i < DECK_SLOTS; i++) {
            float yaw = i == 0 ? -10f : (i == 1 ? 0f : 10f);
            cardSlots[SLOT_DECK_START + i] = new CardSlot(
                    x + 0.42 + (i - 1) * 0.012, topY + 0.012 + i * 0.012, z + 0.42 + (i - 1) * 0.012,
                    CARD_SCALE, yaw);
        }
        for (int i = 0; i < DISCARD_SLOTS; i++) {
            int col = i / 4, row = i % 4;
            cardSlots[SLOT_DISCARD_START + i] = new CardSlot(
                    x + 1.30 + col * 0.40, topY + 0.004 + col * 0.001, z + 0.38 + row * 0.40,
                    DISCARD_SCALE, 0f);
        }
        java.util.Arrays.fill(slotModels, 0);
        for (int i = 0; i < DECK_SLOTS; i++) slotModels[SLOT_DECK_START + i] = Card.MODEL_BACK;
        stateDisplay = spawnText(w, new Location(w, cx, topY + 1.65, cz), 0.62f);
        seatLabels.clear();
        for (Seat seat : Seat.values()) {
            Location loc = new Location(w, cx + seat.dx * 1.45, topY + 1.25, cz + seat.dz * 1.45);
            seatLabels.put(seat, spawnText(w, loc, 0.8f));
        }
        lastStateText = null;
        lastSeatText.clear();
        updateCardFacing(true);
        sync();
    }

    /**
     * The item model of a 14x19x1 px card sits in x 1..15 / y 0..19 / z 8..9 of the
     * 16px block-model cube. The client centres that cube on the item origin, so in
     * display space the card occupies x -7..7, y -8..11, z 0..1 px (minus the cube
     * centre, scaled by 1/16). Rotating -90 deg about X lays it flat with its top face
     * up: y = 0..1px (bottom resting on the display's own y), z = -11..8px.
     */

    /**
     * Spawns the private card display copies for one viewer: one ItemDisplay per logical
     * slot, hidden from everybody else via {@code setVisibleByDefault(false)} followed by
     * {@code showEntity(plugin, viewer)}.
     */
    private ViewerCards spawnViewerCards(Player viewer) {
        ViewerCards vc = new ViewerCards(viewer.getUniqueId());
        World w = viewer.getWorld();
        for (int s = 0; s < SLOT_COUNT; s++) {
            CardSlot slot = cardSlots[s];
            if (slot == null) continue;
            Location loc = new Location(w, slot.cx, slot.bottomY, slot.cz);
            ItemDisplay d = (ItemDisplay) w.spawnEntity(loc, EntityType.ITEM_DISPLAY);
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBillboard(Display.Billboard.FIXED);
            d.setViewRange(1.0f);
            int model = slotModels[s];
            d.setItemStack(model == 0 ? null : CardModels.displayItem(model));
            d.setVisibleByDefault(false);
            viewer.showEntity(plugin, d);
            displays.add(d);
            vc.items[s] = d;
        }
        return vc;
    }

    private void destroyViewerCards(ViewerCards vc) {
        for (ItemDisplay d : vc.items) {
            if (d == null) continue;
            displays.remove(d);
            try {
                if (d.isValid()) d.remove();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Keeps one private set of flat card displays per nearby player and turns each copy so
     * its top points at its own viewer (within {@link #CARD_FACING_RANGE} blocks), which
     * keeps the face upright in that player's view no matter where the other players stand.
     */
    private void updateCardFacing(boolean force) {
        World w = world();
        if (w == null) return;
        if (cardSlots[SLOT_TOP] == null) return;
        Set<UUID> nearby = new HashSet<>();
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            double dx = p.getX() - (x + 1.0);
            double dz = p.getZ() - (z + 1.0);
            if (dx * dx + dz * dz <= CARD_FACING_RANGE2) nearby.add(p.getUniqueId());
        }
        // Drop the display copies of players who walked away or went offline.
        if (!viewerCards.isEmpty()) {
            Iterator<Map.Entry<UUID, ViewerCards>> it = viewerCards.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, ViewerCards> e = it.next();
                if (!nearby.contains(e.getKey())) {
                    destroyViewerCards(e.getValue());
                    it.remove();
                }
            }
        }
        for (UUID pid : nearby) {
            Player p = Bukkit.getPlayer(pid);
            if (p == null) continue;
            ViewerCards vc = viewerCards.get(pid);
            if (vc == null) {
                vc = spawnViewerCards(p);
                viewerCards.put(pid, vc);
            }
            applyFacing(vc, p, force);
        }
    }

    /** Turns the given viewer's private card copies so every card faces that viewer. */
    private void applyFacing(ViewerCards vc, Player viewer, boolean force) {
        World w = viewer.getWorld();
        for (int s = 0; s < SLOT_COUNT; s++) {
            CardSlot slot = cardSlots[s];
            ItemDisplay entity = vc.items[s];
            if (slot == null || entity == null || !entity.isValid()) continue;
            float target = (float) Math.toDegrees(Math.atan2(viewer.getX() - slot.cx, viewer.getZ() - slot.cz));
            float previous = vc.facing[s];
            if (!force && !Float.isNaN(previous) && Math.abs(wrapDeg(target - previous)) < 2f) continue;
            vc.facing[s] = target;
            float theta = (float) Math.toRadians(target + slot.yawOffset);
            // Card length centre (in block-model px): (0 + 19) / 2 - 8 = 1.5px from the cube centre.
            double centreOffset = 1.5 / 16.0 * slot.scale;
            Location loc = new Location(w, slot.cx + centreOffset * Math.sin(theta), slot.bottomY,
                    slot.cz + centreOffset * Math.cos(theta));
            Sched.teleport(entity, loc);
            Matrix4f m = new Matrix4f()
                    .rotate(new Quaternionf(new AxisAngle4f(theta, 0f, 1f, 0f)))
                    .rotate(new Quaternionf(new AxisAngle4f((float) Math.toRadians(-90f), 1f, 0f, 0f)))
                    .scale(slot.scale);
            entity.setTransformationMatrix(m);
        }
    }

    private static float wrapDeg(float degrees) {
        float d = degrees % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    private TextDisplay spawnText(World w, Location loc, float scale) {
        TextDisplay t = (TextDisplay) w.spawnEntity(loc, EntityType.TEXT_DISPLAY);
        t.setPersistent(false);
        t.setBillboard(Display.Billboard.CENTER);
        t.setAlignment(TextDisplay.TextAlignment.CENTER);
        t.setShadowed(true);
        t.setSeeThrough(false);
        t.setViewRange(0.8f);
        t.setDefaultBackground(false);
        t.setBackgroundColor(Color.fromARGB(110, 10, 10, 14));
        t.setTransformationMatrix(new Matrix4f().scale(scale));
        t.text(Component.empty());
        displays.add(t);
        return t;
    }

    public void removeDisplays() {
        for (Entity e : displays) {
            try {
                if (e != null && e.isValid()) e.remove();
            } catch (Exception ignored) {
            }
        }
        displays.clear();
        viewerCards.clear();
        java.util.Arrays.fill(slotModels, 0);
        java.util.Arrays.fill(cardSlots, null);
        seatLabels.clear();
        stateDisplay = null;
        lastStateText = null;
        lastSeatText.clear();
    }

    /** Sets the model of one logical slot and pushes it to every viewer's display copy. */
    private void setSlotModel(int slot, int model) {
        if (slotModels[slot] == model) return;
        slotModels[slot] = model;
        ItemStack stack = model == 0 ? null : CardModels.displayItem(model);
        for (ViewerCards vc : viewerCards.values()) {
            ItemDisplay d = vc.items[slot];
            if (d != null && d.isValid()) d.setItemStack(stack);
        }
    }

    /** Diagnostics: logical card slots on this table (1 top + 3 deck + 8 discard). */
    public int cardSlotCount() {
        int n = 0;
        for (CardSlot s : cardSlots) if (s != null) n++;
        return n;
    }

    /** Diagnostics: logical slots that currently show a card (the deck backs included). */
    public int visibleSlotCount() {
        int n = 0;
        for (int m : slotModels) if (m != 0) n++;
        return n;
    }

    /** Diagnostics: card display entities that are currently alive across all viewers. */
    public int activeCardDisplayCount() {
        int n = 0;
        for (ViewerCards vc : viewerCards.values()) {
            for (ItemDisplay d : vc.items) if (d != null && d.isValid()) n++;
        }
        return n;
    }

    /** Diagnostics: number of viewers that currently have a private card display set. */
    public int viewerCardCount() {
        return viewerCards.size();
    }

    public void sync() {
        if (displays.isEmpty() || stateDisplay == null) return;
        int topModel = game == null || game.topCard == null ? 0 : game.topCard.modelId();
        setSlotModel(SLOT_TOP, topModel);

        // Discard pile: the most recent up-to-8 played cards, oldest first.
        List<Card> discards = game == null ? List.of() : game.discardDeck;
        int discardCount = Math.min(DISCARD_SLOTS, discards.size());
        for (int i = 0; i < DISCARD_SLOTS; i++) {
            int model = i < discardCount
                    ? discards.get(discards.size() - discardCount + i).eraseEquiv().modelId() : 0;
            setSlotModel(SLOT_DISCARD_START + i, model);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("<gold><bold>UNO</bold></gold> <dark_gray>#").append(shortId()).append("</dark_gray>");
        if (game == null) {
            if (lobbyDeadline > 0) {
                long sec = Math.max(1, (lobbyDeadline - System.currentTimeMillis() + 999) / 1000);
                sb.append(" <gray>· <yellow>").append(sec).append(" 秒后自动开局</yellow></gray>");
            } else {
                sb.append(" <gray>· 空闲</gray>");
            }
        } else {
            sb.append(" <gray>· 牌堆</gray> <white>").append(game.deck.size()).append("</white>");
            sb.append(" <gray>· 已出</gray> <white>").append(discards.size() + 1).append("</white>");
            if (game.drawCount > 0) sb.append(" <red>· 罚抽 ").append(game.drawCount).append("</red>");
        }
        if (rulesLocked) sb.append(" <gray>· 规则已锁定</gray>");
        if (game == null && !stateShards.isEmpty()) sb.append("\n<gray>──── 战报 ────</gray>");
        int from = Math.max(0, stateShards.size() - 6);
        if (game == null && stateShards.isEmpty()) {
            if (lobbyDeadline > 0) {
                sb.append("\n<gray>倒计时中：右键牌桌或 /uno join 入座，真人会顶替机器人。</gray>");
            } else {
                sb.append("\n<gray>等待玩家加入… 右键牌桌或 /uno join 入座</gray>");
            }
        } else {
            for (int i = from; i < stateShards.size(); i++) {
                sb.append("\n").append(Ui.describeShard(stateShards.get(i), this));
            }
        }
        String stateText = sb.toString();
        if (!stateText.equals(lastStateText)) {
            lastStateText = stateText;
            stateDisplay.text(Ui.mm(stateText));
        }

        for (Seat seat : Seat.values()) {
            TextDisplay label = seatLabels.get(seat);
            if (label == null) continue;
            CardPlayer cp = seats.get(seat);
            StringBuilder l = new StringBuilder();
            if (cp == null) {
                l.append("<dark_gray>").append(seat.cn).append(" · 空位</dark_gray>");
            } else {
                boolean current = game != null && game.getCurrentPlayer() != null
                        && game.getCurrentPlayer().uuid.equals(cp.uuid);
                if (current) l.append("<gold>▶ </gold>");
                l.append("<yellow>").append(seat.cn).append("</yellow> <white>").append(cp.name).append("</white>");
                if (cp.takeover) l.append(" <green>[AI 托管]</green>");
                else if (cp.isBot()) l.append(" <green>[AI]</green>");
                if (game != null) l.append(" <gray>").append(cp.hand.size()).append(" 张</gray>");
                if (cp.hasShoutedUno) l.append(" <red><bold>UNO!</bold></red>");
            }
            String s = l.toString();
            if (!s.equals(lastSeatText.get(seat))) {
                lastSeatText.put(seat, s);
                label.text(Ui.mm(s));
            }
        }

        // Keep held hand items (selected card face, count, playability) in sync with the table state.
        for (CardPlayer cp : seats.values()) {
            if (cp.isBot() || game == null) continue;
            Player online = Bukkit.getPlayer(cp.uuid);
            if (online != null) {
                ensureHandItem(online);
            }
        }
    }

    /**
     * A safe standing spot next to the table, facing it; used by the click-to-teleport command.
     */
    public Location teleportSpot() {
        World w = world();
        if (w == null) return null;
        // Blocks directly around the 2x2 table (x..x+1, z..z+1), nearest ring first.
        int[][] ring = {
                {0, -1}, {1, -1}, {0, 2}, {1, 2}, {-1, 0}, {-1, 1}, {2, 0}, {2, 1},
                {-1, -1}, {2, -1}, {-1, 2}, {2, 2}, {-2, 0}, {-2, 1}, {3, 0}, {3, 1},
                {0, -2}, {1, -2}, {0, 3}, {1, 3}, {-2, -1}, {3, -1}, {-2, 2}, {3, 2}
        };
        for (int[] o : ring) {
            int bx = x + o[0];
            int bz = z + o[1];
            if (!w.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            for (int dy = 0; dy >= -3; dy--) {
                int fy = y + dy;
                Location loc = safeStandingSpot(w, bx, fy, bz);
                if (loc != null) return loc;
            }
            for (int dy = 1; dy <= 3; dy++) {
                int fy = y + dy;
                Location loc = safeStandingSpot(w, bx, fy, bz);
                if (loc != null) return loc;
            }
        }
        return null;
    }

    private Location safeStandingSpot(World w, int bx, int fy, int bz) {
        Block below = w.getBlockAt(bx, fy - 1, bz);
        Block feet = w.getBlockAt(bx, fy, bz);
        Block head = w.getBlockAt(bx, fy + 1, bz);
        if (!below.getType().isSolid()) return null;
        if (!isFree(feet) || !isFree(head)) return null;
        double dx = (x + 1.0) - (bx + 0.5);
        double dz = (z + 1.0) - (bz + 0.5);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return new Location(w, bx + 0.5, fy, bz + 0.5, yaw, 30f);
    }

    private static boolean isFree(Block b) {
        Material type = b.getType();
        if (type == Material.WATER || type == Material.LAVA) return false;
        return !type.isSolid();
    }
}
