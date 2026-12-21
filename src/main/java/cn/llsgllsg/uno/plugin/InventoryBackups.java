package cn.llsgllsg.uno.plugin;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Keeps a copy of each player's inventory taken when they enter a round.
 * <p>
 * While a round is running the player's inventory is cleared and filled with the UNO items.
 * When the round ends, the player leaves or disconnects, the saved inventory is put back.
 * Snapshots are stored in {@code plugins/UNO/backups.yml} so that a server restart in the
 * middle of a round does not lose anybody's items.
 */
public class InventoryBackups {

    private static class Snapshot {
        String name;
        long time;
        ItemStack[] items;
    }

    private final UnoPlugin plugin;
    private final Map<UUID, Snapshot> snapshots = new HashMap<>();

    public InventoryBackups(UnoPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    public boolean has(UUID uuid) {
        return uuid != null && snapshots.containsKey(uuid);
    }

    public int pendingCount() {
        return snapshots.size();
    }

    /**
     * Saves the player's current inventory and remembers it. UNO items already in the inventory
     * are not part of the snapshot. The inventory itself is cleared by the caller.
     */
    public void capture(Player player) {
        UUID uuid = player.getUniqueId();
        if (snapshots.containsKey(uuid)) restore(player);
        ItemStack[] contents = player.getInventory().getContents();
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null) continue;
            if (plugin.handItem.isUnoItem(it) || plugin.handItem.isLegacyHandItem(it)) continue;
            copy[i] = it.clone();
        }
        Snapshot s = new Snapshot();
        s.name = player.getName();
        s.time = System.currentTimeMillis();
        s.items = copy;
        snapshots.put(uuid, s);
        save();
    }

    /** Puts the saved inventory back (if there is one) and forgets it. */
    public void restore(Player player) {
        Snapshot s = snapshots.remove(player.getUniqueId());
        if (s == null) return;
        save();
        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setContents(s.items);
        player.updateInventory();
    }

    /** Restores every online player that still has a snapshot. */
    public void restoreAllOnline(Collection<? extends Player> players) {
        if (players == null) return;
        for (Player p : players) {
            try {
                if (has(p.getUniqueId())) restore(p);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Failed to restore inventory of " + p.getName(), ex);
            }
        }
    }

    // ------------------------------------------------------------ (de)serialization

    private static byte[] encode(ItemStack[] items) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeInt(items.length);
        for (ItemStack it : items) {
            if (it == null || it.getType().isAir()) {
                out.writeInt(-1);
                continue;
            }
            byte[] bytes = it.serializeAsBytes();
            out.writeInt(bytes.length);
            out.write(bytes);
        }
        out.flush();
        return bos.toByteArray();
    }

    private static ItemStack[] decode(byte[] data) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        int n = in.readInt();
        if (n < 0 || n > 1024) throw new IOException("bad inventory snapshot length " + n);
        ItemStack[] items = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            int len = in.readInt();
            if (len < 0) continue;
            byte[] bytes = new byte[len];
            in.readFully(bytes);
            items[i] = ItemStack.deserializeBytes(bytes);
        }
        return items;
    }

    // ------------------------------------------------------------ persistence

    private File file() {
        return new File(plugin.getDataFolder(), "backups.yml");
    }

    public void load() {
        snapshots.clear();
        File f = file();
        if (!f.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = yaml.getConfigurationSection("backups");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            try {
                ConfigurationSection s = root.getConfigurationSection(key);
                if (s == null) continue;
                String data = s.getString("items");
                if (data == null) continue;
                UUID id = UUID.fromString(key);
                Snapshot snap = new Snapshot();
                snap.name = s.getString("name", "玩家");
                snap.time = s.getLong("time", 0L);
                snap.items = decode(Base64.getDecoder().decode(data));
                snapshots.put(id, snap);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Could not read inventory backup " + key, ex);
            }
        }
        plugin.getLogger().info("Loaded " + snapshots.size() + " pending inventory backup(s).");
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Snapshot> e : snapshots.entrySet()) {
            Snapshot s = e.getValue();
            String path = "backups." + e.getKey();
            yaml.set(path + ".name", s.name);
            yaml.set(path + ".time", s.time);
            try {
                yaml.set(path + ".items", Base64.getEncoder().encodeToString(encode(s.items)));
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Could not serialize inventory backup of " + s.name, ex);
            }
        }
        try {
            File dir = plugin.getDataFolder();
            if (!dir.exists() && !dir.mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder " + dir);
            }
            yaml.save(file());
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save backups.yml", ex);
        }
    }
}
