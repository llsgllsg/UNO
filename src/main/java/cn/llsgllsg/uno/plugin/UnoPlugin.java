package cn.llsgllsg.uno.plugin;

import org.bstats.bukkit.Metrics;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.logging.Level;

/**
 * UNO — a Paper port of the original Fabric UNO mod (zbx1425/minopp).
 */
public final class UnoPlugin extends JavaPlugin {

    private static UnoPlugin instance;

    public TableManager tables;
    public Menus menus;
    public HandItem handItem;
    public InventoryBackups backups;
    public UnoCommand commands;

    private BukkitTask tickTask;
    private Metrics metrics;

    /** bStats plugin id for "Uno" (uno on bStats). */
    private static final int BSTATS_PLUGIN_ID = 36184;

    public static UnoPlugin get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        Lang.load(getConfig().getString("language", "zh_cn"));
        ExternalPackMerger.run(this);
        try {
            metrics = new Metrics(this, BSTATS_PLUGIN_ID);
        } catch (Throwable t) {
            getLogger().log(Level.WARNING, "Failed to start bStats metrics", t);
        }
        handItem = new HandItem(this);
        backups = new InventoryBackups(this);
        menus = new Menus(this);
        tables = new TableManager(this);
        tables.load();

        UnoCommand executor = new UnoCommand(this);
        commands = executor;
        PluginCommand command = getCommand("uno");
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        } else {
            getLogger().severe("Command /uno is missing from plugin.yml!");
        }
        getServer().getPluginManager().registerEvents(new UnoListener(this), this);

        tickTask = getServer().getScheduler().runTaskTimer(this, () -> {
            try {
                tables.tick();
            } catch (Throwable t) {
                getLogger().log(Level.SEVERE, "Table tick failed", t);
            }
        }, 20L, 5L);

        getLogger().info("UNO enabled: UNO table plugin loaded " + tables.count() + " table(s).");
    }

    @Override
    public void onDisable() {
        if (tickTask != null) {
            try {
                tickTask.cancel();
            } catch (Exception ignored) {
            }
            tickTask = null;
        }
        if (tables != null) {
            try {
                tables.shutdown();
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Failed to shut down tables cleanly", ex);
            }
        }
        if (backups != null) {
            try {
                backups.restoreAllOnline(Bukkit.getOnlinePlayers());
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Failed to restore player inventories", ex);
            }
        }
        instance = null;
    }
}
