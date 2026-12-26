package foliatest;

import cn.llsgllsg.uno.plugin.UnoPlugin;
import cn.llsgllsg.uno.plugin.UnoTable;
import cn.llsgllsg.uno.plugin.Seat;
import cn.llsgllsg.uno.plugin.game.CardGame;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Folia live-test harness (NOT shipped). Creates a real table on the region thread owning
 * its location, seats four bots, plays two full games under different rule sets and relies
 * on the plugin's own region-scheduled ticking, then shuts the server down.
 */
public class FoliaLiveTest extends JavaPlugin {

    private static final int[] RULE_MASKS = {0b0000011, 0b1111111};
    private static final String[] RULE_NAMES = {"default(stacking+jumpin)", "all-on"};

    private UnoPlugin mp;
    private UnoTable table;
    private Location loc;
    private int round = -1;
    private int ticksInRound = 0;
    private int moves = 0;
    private String lastState = "";
    private int completed = 0;
    private boolean shuttingDown = false;
    private boolean reloaded = false;
    private long roundStartMs = 0;
    private final List<String> failures = new ArrayList<>();

    @Override
    public void onEnable() {
        getLogger().info("FoliaLiveTest enable");
        Bukkit.getGlobalRegionScheduler().runDelayed(this, task -> setupGlobal(), 60L);
    }

    private void setupGlobal() {
        try {
            mp = (UnoPlugin) Bukkit.getPluginManager().getPlugin("UNO");
            if (mp == null) {
                getLogger().severe("UNO plugin not found!");
                shutdown();
                return;
            }
            World w = Bukkit.getWorlds().get(0);
            int x = 10, z = 10;
            w.setChunkForceLoaded(x >> 4, z >> 4, true);
            loc = new Location(w, x, 64, z);
            getLogger().info("Scheduling table creation in region owning " + x + ",*," + z);
            Bukkit.getRegionScheduler().execute(this, loc, () -> {
                try {
                    setupRegion();
                } catch (Throwable t) {
                    getLogger().severe("setupRegion failed: " + t);
                    t.printStackTrace();
                    failures.add("setupRegion:" + t);
                    finish();
                }
            });
        } catch (Throwable t) {
            getLogger().severe("setupGlobal failed: " + t);
            t.printStackTrace();
            failures.add("setupGlobal:" + t);
            shutdown();
        }
    }

    private void setupRegion() {
        World w = loc.getWorld();
        loc = new Location(w, loc.getBlockX(), w.getHighestBlockYAt(loc.getBlockX(), loc.getBlockZ()) + 1, loc.getBlockZ());
        table = mp.tables.create(w, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(), null);
        if (table == null) {
            getLogger().severe("Could not create table");
            failures.add("create");
            finish();
            return;
        }
        getLogger().info("Created table " + table.id + " at " + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ());
        boolean structOk = true;
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                Block base = w.getBlockAt(loc.getBlockX() + dx, loc.getBlockY(), loc.getBlockZ() + dz);
                Block top = w.getBlockAt(loc.getBlockX() + dx, loc.getBlockY() + 1, loc.getBlockZ() + dz);
                if (base.getType() != Material.DARK_OAK_PLANKS || top.getType() != Material.RED_CARPET) {
                    structOk = false;
                }
            }
        }
        if (!structOk) failures.add("structure");
        if (mp.tables.getByBlock(new Location(w, loc.getBlockX() + 1, loc.getBlockY(), loc.getBlockZ() + 1)) != table) {
            failures.add("getByBlock");
        }
        for (int i = 1; i <= 4; i++) {
            if (!table.addBot("Bot" + i, Bukkit.getConsoleSender())) failures.add("addBot" + i);
        }
        table.suppressAutoStart = true;
        for (CardPlayer cp : table.seats.values()) {
            if (cp.bot != null) {
                cp.bot.noDelay = 2;
                cp.bot.startGame = false;
            }
        }
        getLogger().info("Seated " + table.seats.size() + " bots: " + table.seats.keySet());
        startNextRound();
        // Monitor once per second on the region thread that owns the table.
        Bukkit.getRegionScheduler().runAtFixedRate(this, loc, task -> {
            try {
                monitor();
            } catch (Throwable t) {
                getLogger().severe("monitor failed: " + t);
                t.printStackTrace();
                failures.add("monitor:" + t);
                finish();
                task.cancel();
            }
        }, 10L, 20L);
    }

    private void startNextRound() {
        round++;
        if (round >= RULE_MASKS.length) {
            finish();
            return;
        }
        if (round == 1 && !reloaded) {
            reloaded = true;
            mp.tables.save();
            mp.tables.load();
            UnoTable again = mp.tables.get(table.id);
            if (again == null) {
                failures.add("reload-table-missing");
            } else {
                table = again;
                getLogger().info("After save/load: seats=" + table.seats.size() + " rulesMask=" + table.rules.toMask()
                        + " isFoliaMode=" + cn.llsgllsg.uno.plugin.Sched.isFolia());
                if (table.seats.isEmpty()) {
                    // Bots leave at the end of every round (cleanupAfterGame), so seat fresh ones.
                    for (int i = 1; i <= 4; i++) {
                        if (!table.addBot("Bot" + (round * 10 + i), Bukkit.getConsoleSender())) failures.add("reAddBot" + i);
                    }
                    getLogger().info("Re-seated bots for round 2: " + table.seats.size());
                }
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
        getLogger().info("ROUND " + (round + 1) + " starting, rules=" + RULE_NAMES[round]);
        boolean ok = table.startGame(Bukkit.getConsoleSender());
        if (!ok) {
            failures.add("startGame round " + (round + 1));
            getLogger().severe("startGame failed");
        }
        ticksInRound = 0;
        moves = 0;
        lastState = "";
        roundStartMs = System.currentTimeMillis();
    }

    private void monitor() {
        if (shuttingDown || table == null || round >= RULE_MASKS.length) return;
        if (table.game == null) {
            if (ticksInRound > 0) {
                long secs = (System.currentTimeMillis() - roundStartMs) / 1000;
                getLogger().info("ROUND " + (round + 1) + " FINISHED in " + secs + "s, samples=" + ticksInRound
                        + ", moves=" + moves + ", last=" + lastState);
                completed++;
                ticksInRound = 0;
                startNextRound();
            } else if (System.currentTimeMillis() - roundStartMs > 5000) {
                getLogger().severe("ROUND " + (round + 1) + " never started");
                failures.add("round " + (round + 1) + " not started");
                finish();
            }
            return;
        }
        ticksInRound++;
        CardGame g = table.game;
        StringBuilder hands = new StringBuilder();
        for (Seat s : Seat.values()) {
            CardPlayer cp = table.seats.get(s);
            if (cp != null) hands.append(s.name().charAt(0)).append(':').append(cp.hand.size()).append(' ');
        }
        String sig = "top=" + g.topCard.displayName() + " deck=" + g.deck.size() + " cur="
                + g.getCurrentPlayer().name + " dir=" + (g.isAntiClockwise ? "ccw" : "cw") + " hands=" + hands;
        if (!sig.equals(lastState)) {
            lastState = sig;
            moves++;
            if (moves <= 8 || moves % 20 == 0) {
                getLogger().info("R" + (round + 1) + " move#" + moves + ": " + sig);
            }
        }
        if (ticksInRound > 60 * 4) {
            failures.add("round " + (round + 1) + " timeout");
            getLogger().severe("ROUND " + (round + 1) + " TIMEOUT: " + sig);
            table.stopGame(Bukkit.getConsoleSender());
        }
    }

    private void finish() {
        if (shuttingDown) return;
        shuttingDown = true;
        try {
            if (table != null) {
                World w = table.world();
                mp.tables.removeTable(table);
                Material base = w.getBlockAt(table.x, table.y, table.z).getType();
                getLogger().info("After removeTable: base block=" + base + " clean=" + (base == Material.AIR));
                if (base != Material.AIR) failures.add("removeTable blocks");
            }
        } catch (Throwable t) {
            getLogger().severe("cleanup failed: " + t);
            t.printStackTrace();
            failures.add("cleanup:" + t);
        }
        getLogger().info("FOLIA LIVE RESULT: " + (failures.isEmpty() ? "ALL PASSED" : "FAILED " + failures)
                + " completed=" + completed + "/" + RULE_MASKS.length);
        shutdown();
    }

    private void shutdown() {
        getLogger().info("Shutting down Folia test server in 3s");
        Bukkit.getGlobalRegionScheduler().runDelayed(this, task -> Bukkit.shutdown(), 60L);
    }
}
