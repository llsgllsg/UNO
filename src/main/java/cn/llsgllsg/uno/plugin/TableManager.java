package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.AutoPlayer;
import cn.llsgllsg.uno.plugin.game.CardPlayer;
import cn.llsgllsg.uno.plugin.game.TableRuleConfig;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Owns all tables, persists them to {@code tables.yml} and drives their tick.
 */
public class TableManager {

    private final UnoPlugin plugin;
    /** Guarded by its own monitor: tables can be touched from different Folia region threads. */
    private final Map<UUID, UnoTable> tables = Collections.synchronizedMap(new LinkedHashMap<>());

    public TableManager(UnoPlugin plugin) {
        this.plugin = plugin;
    }

    /** Live tables. A snapshot is returned so that Folia region threads can iterate safely. */
    public Collection<UnoTable> all() {
        synchronized (tables) {
            return new ArrayList<>(tables.values());
        }
    }

    public int count() {
        return tables.size();
    }

    public UnoTable get(UUID id) {
        return id == null ? null : tables.get(id);
    }

    public UnoTable getByBlock(Location loc) {
        if (loc == null) return null;
        for (UnoTable t : all()) {
            if (t.isTableBlock(loc)) return t;
        }
        return null;
    }

    /**
     * Resolves a table from a UUID or a unique prefix of it. Returns null for unknown or ambiguous input.
     */
    public UnoTable getByPrefix(String token) {
        if (token == null) return null;
        String s = token.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("#")) s = s.substring(1);
        if (s.isEmpty()) return null;
        try {
            UnoTable exact = tables.get(UUID.fromString(s));
            if (exact != null) return exact;
        } catch (IllegalArgumentException ignored) {
        }
        if (s.length() < 4) return null;
        UnoTable found = null;
        for (UnoTable t : all()) {
            if (t.id.toString().startsWith(s)) {
                if (found != null) return null;
                found = t;
            }
        }
        return found;
    }

    public UnoTable findNearest(Player player, double maxDistance) {
        World w = player.getWorld();
        Location loc = player.getLocation();
        UnoTable best = null;
        double bestDist = Double.MAX_VALUE;
        for (UnoTable t : all()) {
            if (!t.worldName.equals(w.getName())) continue;
            double cx = t.x + 1.0, cz = t.z + 1.0;
            double d = Math.sqrt(Math.pow(loc.getX() - cx, 2) + Math.pow(loc.getZ() - cz, 2)
                    + Math.pow(loc.getY() - (t.y + 1.0), 2));
            if (d <= maxDistance && d < bestDist) {
                bestDist = d;
                best = t;
            }
        }
        return best;
    }

    public boolean overlaps(World w, int x, int y, int z) {
        for (UnoTable t : all()) {
            if (!t.worldName.equals(w.getName())) continue;
            if (Math.abs(t.x - x) <= 1 && Math.abs(t.z - z) <= 1 && Math.abs(t.y - y) <= 1) return true;
        }
        return false;
    }

    public UnoTable create(World w, int x, int y, int z, UUID owner) {
        if (overlaps(w, x, y, z)) return null;
        UUID id = UUID.randomUUID();
        UnoTable t = new UnoTable(plugin, id, w.getName(), x, y, z);
        t.owner = owner;
        placeStructure(w, x, y, z);
        tables.put(id, t);
        save();
        return t;
    }

    /**
     * Creates a temporary wild table in front of the player. No blocks are placed and nothing is
     * saved; the table removes itself when the round is over (or when nobody is left seated).
     */
    public UnoTable createWild(Player player) {
        World w = player.getWorld();
        Location loc = player.getLocation();
        double yaw = Math.toRadians(loc.getYaw());
        double dx = -Math.sin(yaw), dz = Math.cos(yaw);
        double cx = loc.getX() + dx * 2.6;
        double cz = loc.getZ() + dz * 2.6;
        int bx = (int) Math.floor(cx) - 1;
        int bz = (int) Math.floor(cz) - 1;
        int by = loc.getBlockY() - 1;
        UUID id = UUID.randomUUID();
        UnoTable t = new UnoTable(plugin, id, w.getName(), bx, by, bz);
        t.owner = player.getUniqueId();
        t.temporary = true;
        t.rules = TableRuleConfig.DEFAULT;
        tables.put(id, t);
        return t;
    }

    public static void placeStructure(World w, int x, int y, int z) {
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                w.getBlockAt(x + dx, y, z + dz).setType(Material.DARK_OAK_PLANKS, false);
                w.getBlockAt(x + dx, y + 1, z + dz).setType(Material.RED_CARPET, false);
            }
        }
    }

    public void removeTable(UnoTable t) {
        if (t == null) return;
        for (CardPlayer cp : t.seats.values()) {
            if (cp.isBot()) continue;
            Player p = Bukkit.getPlayer(cp.uuid);
            if (p == null) continue;
            if (t.game != null) plugin.backups.restore(p);
            t.removeHandItems(p);
        }
        t.removeDisplays();
        t.game = null;
        t.seats.clear();
        t.stateShards.clear();
        World w = t.world();
        if (w != null && !t.temporary) {
            for (int dx = 0; dx <= 1; dx++) {
                for (int dz = 0; dz <= 1; dz++) {
                    Block b1 = w.getBlockAt(t.x + dx, t.y, t.z + dz);
                    if (b1.getType() == Material.DARK_OAK_PLANKS) b1.setType(Material.AIR, false);
                    Block b2 = w.getBlockAt(t.x + dx, t.y + 1, t.z + dz);
                    if (b2.getType() == Material.RED_CARPET) b2.setType(Material.AIR, false);
                }
            }
        }
        tables.remove(t.id);
        save();
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        if (Sched.isFolia()) {
            tickFolia();
            return;
        }
        for (UnoTable t : all()) {
            tickTable(t);
        }
    }

    private void tickTable(UnoTable t) {
        try {
            t.tick();
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Tick failed for table " + t.id, ex);
        }
    }

    /** Tables whose tick task is still queued on their region thread (Folia only). */
    private final Set<UUID> pendingTicks = ConcurrentHashMap.newKeySet();

    /**
     * Folia: called from the global region thread every 5 ticks. Each table is ticked on the
     * thread that owns its region; at most one tick per table is queued at any time so that a
     * slow region cannot build up a backlog.
     */
    private void tickFolia() {
        for (UnoTable t : all()) {
            Location loc = t.center();
            if (loc == null) continue;
            if (!pendingTicks.add(t.id)) continue;
            try {
                Bukkit.getRegionScheduler().execute(plugin, loc, () -> {
                    try {
                        tickTable(t);
                    } finally {
                        pendingTicks.remove(t.id);
                    }
                });
            } catch (Throwable ex) {
                pendingTicks.remove(t.id);
            }
        }
    }

    public void shutdown() {
        for (UnoTable t : all()) {
            try {
                t.removeDisplays();
            } catch (Exception ignored) {
            }
        }
        save();
    }

    // ------------------------------------------------------------- persistence

    private File file() {
        return new File(plugin.getDataFolder(), "tables.yml");
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (UnoTable t : all()) {
            if (t.temporary) continue;
            String path = "tables." + t.id;
            yaml.set(path + ".world", t.worldName);
            yaml.set(path + ".x", t.x);
            yaml.set(path + ".y", t.y);
            yaml.set(path + ".z", t.z);
            if (t.owner != null) yaml.set(path + ".owner", t.owner.toString());
            yaml.set(path + ".rules", t.rules.toMask());
            yaml.set(path + ".rules-locked", t.rulesLocked);
            yaml.set(path + ".bot-counter", t.botCounter);
            if (t.award != null) {
                try {
                    yaml.set(path + ".award", Base64.getEncoder().encodeToString(t.award.serializeAsBytes()));
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Could not serialize award item of table " + t.id, ex);
                }
            }
            for (Map.Entry<Seat, CardPlayer> e : t.seats.entrySet()) {
                String sp = path + ".seats." + e.getKey().name();
                CardPlayer cp = e.getValue();
                yaml.set(sp + ".uuid", cp.uuid.toString());
                yaml.set(sp + ".name", cp.name);
                // A human seat temporarily played by the AI is still a human seat: persist it as
                // such so the owner gets a normal seat / inventory back after a restart.
                boolean realBot = cp.isBot() && !cp.takeover;
                yaml.set(sp + ".bot", realBot);
                if (realBot && cp.bot != null) {
                    AutoPlayer a = cp.bot;
                    yaml.set(sp + ".bot-config.no-win", a.noWin);
                    yaml.set(sp + ".bot-config.no-human-draw", a.noHumanDraw);
                    yaml.set(sp + ".bot-config.forget-chance", (double) a.forgetChance);
                    yaml.set(sp + ".bot-config.no-delay", (int) a.noDelay);
                    yaml.set(sp + ".bot-config.start-game", a.startGame);
                    yaml.set(sp + ".bot-config.seven-zero", a.sevenZeroStrategy.name());
                }
            }
            // Names of robots/humans that already left: keeps the game log readable after reload.
            for (Map.Entry<UUID, String> e : t.knownNames().entrySet()) {
                yaml.set(path + ".known-names." + e.getKey(), e.getValue());
            }
        }
        try {
            File dir = plugin.getDataFolder();
            if (!dir.exists() && !dir.mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder " + dir);
            }
            yaml.save(file());
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save tables.yml", ex);
        }
    }

    public void load() {
        // Drop the display entities of any previously loaded tables before rebuilding them,
        // otherwise a save/load cycle leaves stale item/text displays behind in the world.
        for (UnoTable old : all()) {
            try {
                old.removeDisplays();
            } catch (Exception ignored) {
            }
        }
        tables.clear();
        File f = file();
        if (!f.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = yaml.getConfigurationSection("tables");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            try {
                ConfigurationSection s = root.getConfigurationSection(key);
                if (s == null) continue;
                UUID id;
                try {
                    id = UUID.fromString(key);
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("Skipping table with invalid id " + key);
                    continue;
                }
                String worldName = s.getString("world");
                if (worldName == null) continue;
                UnoTable t = new UnoTable(plugin, id, worldName, s.getInt("x"), s.getInt("y"), s.getInt("z"));
                String owner = s.getString("owner");
                if (owner != null && !owner.isEmpty()) {
                    try {
                        t.owner = UUID.fromString(owner);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                t.rules = TableRuleConfig.fromMask(s.getInt("rules", TableRuleConfig.DEFAULT.toMask()));
                t.rulesLocked = s.getBoolean("rules-locked", false);
                t.botCounter = s.getInt("bot-counter", 0);
                t.suppressAutoStart = false;
                String award = s.getString("award");
                if (award != null && !award.isEmpty()) {
                    try {
                        t.award = ItemStack.deserializeBytes(Base64.getDecoder().decode(award));
                    } catch (Exception ex) {
                        plugin.getLogger().warning("Could not restore award item of table " + id);
                    }
                }
                ConfigurationSection seats = s.getConfigurationSection("seats");
                if (seats != null) {
                    for (String seatName : seats.getKeys(false)) {
                        Seat seat;
                        try {
                            seat = Seat.valueOf(seatName);
                        } catch (IllegalArgumentException ex) {
                            continue;
                        }
                        ConfigurationSection ss = seats.getConfigurationSection(seatName);
                        if (ss == null) continue;
                        String uuidStr = ss.getString("uuid");
                        if (uuidStr == null) continue;
                        UUID puuid;
                        try {
                            puuid = UUID.fromString(uuidStr);
                        } catch (IllegalArgumentException ex) {
                            continue;
                        }
                        CardPlayer cp = new CardPlayer(puuid, ss.getString("name", "玩家"));
                        if (ss.getBoolean("bot", false)) {
                            ConfigurationSection bc = ss.getConfigurationSection("bot-config");
                            boolean noWin = false, noHumanDraw = false, startGame = true;
                            float forget = 0.2f;
                            byte noDelay = 0;
                            AutoPlayer.SevenZeroStrategy strat = AutoPlayer.SevenZeroStrategy.SMART;
                            if (bc != null) {
                                noWin = bc.getBoolean("no-win", false);
                                noHumanDraw = bc.getBoolean("no-human-draw", false);
                                forget = (float) bc.getDouble("forget-chance", 0.2);
                                noDelay = (byte) bc.getInt("no-delay", 0);
                                startGame = bc.getBoolean("start-game", true);
                                try {
                                    strat = AutoPlayer.SevenZeroStrategy.valueOf(bc.getString("seven-zero", "SMART"));
                                } catch (IllegalArgumentException ignored) {
                                }
                            }
                            cp.bot = new AutoPlayer(noWin, noHumanDraw, forget, noDelay, startGame, strat);
                        }
                        t.seats.put(seat, cp);
                    }
                }
                ConfigurationSection names = s.getConfigurationSection("known-names");
                if (names != null) {
                    for (String k : names.getKeys(false)) {
                        try {
                            t.knownNames().put(UUID.fromString(k), names.getString(k, ""));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                tables.put(id, t);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Skipping malformed table entry " + key, ex);
            }
        }
        plugin.getLogger().info("Loaded " + tables.size() + " UNO table(s).");
    }
}
