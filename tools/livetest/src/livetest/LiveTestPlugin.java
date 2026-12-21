package livetest;

import cn.llsgllsg.uno.plugin.UnoPlugin;
import cn.llsgllsg.uno.plugin.UnoTable;
import cn.llsgllsg.uno.plugin.Seat;
import cn.llsgllsg.uno.plugin.Ui;
import cn.llsgllsg.uno.plugin.game.ActionReport;
import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.Shard;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Temporary live-test harness (NOT shipped): drives a real Paper server with
 * UNO installed, creating a table, seating four bots and playing several
 * full rounds under different rule sets, then shuts the server down.
 */
public class LiveTestPlugin extends JavaPlugin {

    // rule masks: stacking=1, jumpIn=2, seven=4, zero=8, drawUntilMatch=16, forcePlay=32, wildDrawFourFree=64
    private static final int[] RULE_MASKS = {
            0b0000011, // default: stacking + jump-in
            0b1111111, // everything on
            0b0000000, // everything off
            0b0101111, // stacking + jumpIn + seven + zero + forcePlay
            0b1101111  // same + wildDrawFourFreeUse
    };
    private static final String[] RULE_NAMES = {
            "default(stacking+jumpin)", "all-on", "all-off", "stacking+jumpin+seven+zero+forcePlay", "same+freeWD4"
    };

    private UnoPlugin mp;
    private UnoTable table;
    private final CommandSender console = Bukkit.getConsoleSender();
    private int round = -1;
    private int ticksInRound = 0;
    private int lastDeck = -1;
    private String lastState = "";
    private int completed = 0;
    private boolean shuttingDown = false;
    private int moves = 0;
    private int displayRetries = 0;
    private long roundStartMs = 0;
    private boolean discardChecked = false;
    private final List<String> failures = new ArrayList<>();

    @Override
    public void onEnable() {
        getLogger().info("LiveTest enable");
        Bukkit.getScheduler().runTaskLater(this, this::setup, 40L);
    }

    private void setup() {
        mp = (UnoPlugin) Bukkit.getPluginManager().getPlugin("UNO");
        if (mp == null) {
            getLogger().severe("UNO plugin not found!");
            Bukkit.shutdown();
            return;
        }
        World w = Bukkit.getWorlds().get(0);
        int x = 10, z = 10;
        int y = w.getHighestBlockYAt(x, z) + 1;
        getLogger().info("World " + w.getName() + " highest y at " + x + "/" + z + " = " + y);
        table = mp.tables.create(w, x, y, z, null);
        if (table == null) {
            getLogger().severe("Could not create table");
            Bukkit.shutdown();
            return;
        }
        getLogger().info("Created table " + table.id + " at " + x + "," + y + "," + z);
        // no players are online during the live test, so keep the test chunk loaded explicitly
        w.getChunkAt(x >> 4, z >> 4).setForceLoaded(true);
        w.getChunkAt(x >> 4, z >> 4).load(true);
        getLogger().info("Chunk force-loaded=" + w.getChunkAt(x >> 4, z >> 4).isForceLoaded()
                + " isChunkLoaded=" + w.isChunkLoaded(x >> 4, z >> 4));
        // structure check
        boolean structOk = true;
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                Material base = w.getBlockAt(x + dx, y, z + dz).getType();
                Material top = w.getBlockAt(x + dx, y + 1, z + dz).getType();
                if (base != Material.DARK_OAK_PLANKS || top != Material.RED_CARPET) {
                    structOk = false;
                    getLogger().warning("structure wrong at " + dx + "," + dz + ": " + base + "/" + top);
                }
            }
        }
        if (!structOk) failures.add("structure");
        if (mp.tables.getByBlock(new Location(w, x + 1, y, z + 1)) != table) failures.add("getByBlock");
        if (!new Location(w, x, y, z).getBlock().getType().name().equals("DARK_OAK_PLANKS")) failures.add("plank");
        // 4 bots
        for (int i = 1; i <= 4; i++) {
            if (!table.addBot("Bot" + i, console)) failures.add("addBot" + i);
        }
        // start quickly
        table.suppressAutoStart = true;
        for (CardPlayer cp : table.seats.values()) {
            if (cp.bot != null) {
                cp.bot.noDelay = 2;
                cp.bot.startGame = false;
            }
        }
        getLogger().info("Seated " + table.seats.size() + " bots: " + table.seats.keySet());
        // idle hand item rendering check
        ItemStack idleItem = mp.handItem.render(table.id, java.util.UUID.randomUUID(), 0, 0, null, false);
        if (!mp.handItem.isHandItem(idleItem) || mp.handItem.index(idleItem) != 0) {
            failures.add("hand-item-idle");
        }
        if (idleItem.getType() != Material.PAPER) failures.add("hand-item-material");
        // wait a moment for displays to spawn via the plugin's own tick
        Bukkit.getScheduler().runTaskLater(this, this::verifyDisplaysAndStart, 40L);
    }

    private void verifyDisplaysAndStart() {
        World w = table.world();
        int items = 0, texts = 0;
        Location c = new Location(w, table.x + 1, table.y + 1, table.z + 1);
        for (Entity e : w.getNearbyEntities(c, 4, 4, 4)) {
            if (e instanceof ItemDisplay) items++;
            if (e instanceof TextDisplay) texts++;
        }
        getLogger().info("Displays near table: item=" + items + " text=" + texts + " (attempt " + (displayRetries + 1) + ")");
        // Card displays are now private per nearby player; nobody is online here, so only the
        // shared text displays exist in the world and the logical card slots are checked instead.
        if ((texts < 5 || table.cardSlotCount() < 12) && displayRetries < 6) {
            displayRetries++;
            Bukkit.getScheduler().runTaskLater(this, this::verifyDisplaysAndStart, 20L);
            return;
        }
        if (items != 0) failures.add("itemDisplaysWithoutViewers=" + items);
        if (texts < 5) failures.add("textDisplays=" + texts);
        getLogger().info("Card slots: logical=" + table.cardSlotCount() + " visible=" + table.visibleSlotCount()
                + " viewerCards=" + table.viewerCardCount() + " activeDisplays=" + table.activeCardDisplayCount());
        if (table.cardSlotCount() != 12) failures.add("cardSlots=" + table.cardSlotCount());
        if (table.viewerCardCount() != 0 || table.activeCardDisplayCount() != 0) {
            failures.add("viewerCardsWithoutViewers=" + table.viewerCardCount() + "/" + table.activeCardDisplayCount());
        }
        int visible = table.visibleSlotCount();
        getLogger().info("Visible logical card slots before start: " + visible + " (expected 3 deck backs)");
        if (visible != 3) failures.add("idleVisibleSlots=" + visible);
        dumpDisplays("beforeStart");
        startNextRound();
        Bukkit.getScheduler().runTaskLater(this, () -> dumpDisplays("afterStart+3s"), 60L);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 1L, 10L);
    }

    private void dumpDisplays(String tag) {
        World w = table.world();
        Location c = new Location(w, table.x + 1, table.y + 1, table.z + 1);
        getLogger().info("=== DUMP " + tag + " ===");
        for (Entity e : w.getNearbyEntities(c, 4, 4, 4)) {
            if (e instanceof ItemDisplay d) {
                Location l = d.getLocation();
                ItemStack st = d.getItemStack();
                getLogger().info("ITEM id=" + d.getEntityId() + " loc=" + round3(l.getX()) + "," + round3(l.getY()) + ","
                        + round3(l.getZ()) + " valid=" + d.isValid() + " vbd=" + d.isVisibleByDefault()
                        + " vr=" + d.getViewRange() + " yaw=" + round3(l.getYaw()) + " pitch=" + round3(l.getPitch())
                        + " stack=" + (st == null ? "null" : st.getType() + "/" + (st.hasData(
                        io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA) ? "cmd" : "nocmd"))
                        + " transform translation=" + d.getTransformation().getTranslation()
                        + " scale=" + d.getTransformation().getScale()
                        + " leftRot=" + d.getTransformation().getLeftRotation()
                        + " rightRot=" + d.getTransformation().getRightRotation());
            } else if (e instanceof TextDisplay t) {
                getLogger().info("TEXT id=" + t.getEntityId() + " loc=" + round3(t.getLocation().getX()) + ","
                        + round3(t.getLocation().getY()) + "," + round3(t.getLocation().getZ())
                        + " valid=" + t.isValid() + " vbd=" + t.isVisibleByDefault() + " vr=" + t.getViewRange());
            }
        }
    }

    private static double round3(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private void startNextRound() {
        round++;
        if (round >= RULE_MASKS.length) {
            finishAll();
            return;
        }
        // round 2: test persistence round trip (save + reload) before starting
        if (round == 1) {
            mp.tables.save();
            mp.tables.load();
            UnoTable reloaded = mp.tables.get(table.id);
            if (reloaded == null) {
                failures.add("reload-table-missing");
            } else {
                table = reloaded;
                getLogger().info("After save/load: seats=" + table.seats.size() + " rulesMask=" + table.rules.toMask());
                if (table.seats.size() != 4) failures.add("reload-seats=" + table.seats.size());
                for (CardPlayer cp : table.seats.values()) {
                    if (cp.bot != null) {
                        cp.bot.noDelay = 2;
                        cp.bot.startGame = false;
                    }
                }
            }
        }
        table.suppressAutoStart = false;
        table.botStartAt = 0;
        table.rules = TableRuleConfig.fromMask(RULE_MASKS[round]);
        getLogger().info("ROUND " + (round + 1) + " starting, rules=" + RULE_NAMES[round] + " mask=" + RULE_MASKS[round]
                + " effective=" + table.rules);
        boolean ok = table.startGame(console);
        if (!ok) {
            failures.add("startGame round " + (round + 1));
            getLogger().severe("startGame failed");
        }
        ticksInRound = 0;
        lastDeck = -1;
        lastState = "";
        moves = 0;
        discardChecked = false;
        roundStartMs = System.currentTimeMillis();
        if (table.game != null) {
            CardPlayer some = table.game.players.get(0);
            if (!some.hand.isEmpty()) {
                int idx = Math.min(2, some.hand.size());
                Card expected = table.cardAtIndex(some, idx);
                ItemStack dummy = mp.handItem.render(table.id, some.uuid, idx, some.hand.size(), expected, true);
                ItemStack rendered = table.renderHandItem(some, dummy);
                int gotIdx = mp.handItem.index(rendered);
                getLogger().info("Hand item render check: index=" + gotIdx + " (expected " + idx + ") type=" + rendered.getType()
                        + " isHand=" + mp.handItem.isHandItem(rendered));
                if (!mp.handItem.isHandItem(rendered) || gotIdx != idx) failures.add("hand-item-render");
            }
        }
    }

    private void tick() {
        if (shuttingDown || table == null) return;
        if (round >= RULE_MASKS.length) return;
        if (table.game == null) {
            // round finished (or never started)
            if (ticksInRound > 0) {
                long secs = (System.currentTimeMillis() - roundStartMs) / 1000;
                getLogger().info("ROUND " + (round + 1) + " FINISHED in " + secs + "s, tick samples=" + ticksInRound
                        + ", moves=" + moves + ", lastState=" + lastState);
                completed++;
                ticksInRound = 0;
                Bukkit.getScheduler().runTaskLater(this, this::startNextRound, 20L);
            }
            return;
        }
        ticksInRound++;
        CardGame g = table.game;
        if (!discardChecked && ticksInRound > 10 && !g.discardDeck.isEmpty()) {
            discardChecked = true;
            int visible = table.visibleSlotCount();
            int expected = 4 + Math.min(8, g.discardDeck.size());
            getLogger().info("Discard display check: visibleSlots=" + visible + " expected=" + expected
                    + " discards=" + g.discardDeck.size());
            if (visible != expected) failures.add("discardDisplays=" + visible + "/" + expected);
        }
        StringBuilder state = new StringBuilder();
        for (Shard s : table.stateShards) {
            if (state.length() > 0) state.append(" | ");
            state.append(PlainTextComponentSerializer.plainText().serialize(Ui.mm(Ui.describeShard(s, table))));
        }
        String sig = state + " ## top=" + g.topCard.displayName() + " deck=" + g.deck.size() + " cur="
                + g.getCurrentPlayer().name + " dir=" + (g.isAntiClockwise ? "ccw" : "cw");
        if (!sig.equals(lastState)) {
            lastState = sig;
            moves++;
            if (moves <= 6 || moves % 25 == 0) {
                getLogger().info("R" + (round + 1) + " move#" + moves + ": " + sig + " hands=" + handSizes());
            }
        }
        if (g.deck.size() != lastDeck) lastDeck = g.deck.size();
        if (ticksInRound > 20 * 60 * 4) { // 4 minutes safety
            failures.add("round " + (round + 1) + " timeout");
            getLogger().severe("ROUND " + (round + 1) + " TIMEOUT, aborting: " + sig + " hands=" + handSizes());
            table.stopGame(console);
        }
    }

    private String handSizes() {
        StringBuilder sb = new StringBuilder();
        for (Seat s : Seat.values()) {
            CardPlayer cp = table.seats.get(s);
            if (cp != null) sb.append(s.name().charAt(0)).append(':').append(cp.hand.size()).append(' ');
        }
        return sb.toString();
    }

    private int countVisibleCardDisplays() {
        World w = table.world();
        int n = 0;
        Location c = new Location(w, table.x + 1, table.y + 1, table.z + 1);
        for (Entity e : w.getNearbyEntities(c, 4, 4, 4)) {
            if (e instanceof ItemDisplay d && d.getItemStack() != null && !d.getItemStack().getType().isAir()) n++;
        }
        return n;
    }

    private void finishAll() {
        shuttingDown = true;
        getLogger().info("LiveTest completed " + completed + "/" + RULE_MASKS.length + " rounds; failures=" + failures);
        // cleanup check: remove table and confirm blocks removed
        World w = table.world();
        mp.tables.removeTable(table);
        boolean clean = w.getBlockAt(table.x, table.y, table.z).getType() == Material.AIR;
        getLogger().info("After removeTable: block at base is " + w.getBlockAt(table.x, table.y, table.z).getType()
                + " clean=" + clean);
        if (!clean) failures.add("removeTable blocks");
        getLogger().info("LIVE RESULT: " + (failures.isEmpty() ? "ALL PASSED" : "FAILED " + failures));
        Bukkit.getScheduler().runTaskLater(this, () -> Bukkit.shutdown(), 60L);
    }
}
