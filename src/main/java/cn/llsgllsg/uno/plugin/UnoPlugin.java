package cn.llsgllsg.uno.plugin;

import org.bstats.bukkit.Metrics;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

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
    public UpdateChecker updateChecker;
    public ResourcePackService resourcePack;

    private BukkitTask tickTask;
    private ScheduledTask foliaTickTask;
    private Metrics metrics;

    /** bStats plugin id for "Uno" (uno on bStats). */
    private static final int BSTATS_PLUGIN_ID = 36184;

    public static UnoPlugin get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        // Creates config.yml on first start and upgrades older config layouts in place
        // (backing up the old file first, see ConfigMigrator).
        ConfigMigrator.migrate(this);
        Lang.load(getConfig().getString("language", "zh_cn"));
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
        updateChecker = new UpdateChecker(this);
        updateChecker.start();
        resourcePack = new ResourcePackService(this);
        resourcePack.start();

        Runnable tick = () -> {
            try {
                tables.tick();
            } catch (Throwable t) {
                getLogger().log(Level.SEVERE, "Table tick failed", t);
            }
        };
        if (Sched.isFolia()) {
            // Folia: the global region thread only dispatches; every table is ticked on the
            // thread that owns its region (see TableManager#tick).
            foliaTickTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(this, task -> tick.run(), 20L, 5L);
        } else {
            tickTask = getServer().getScheduler().runTaskTimer(this, tick, 20L, 5L);
        }

        getLogger().info("UNO enabled: UNO table plugin loaded " + tables.count() + " table(s)."
                + (Sched.isFolia() ? " (Folia region scheduling)" : ""));
    }

    @Override
    public void onDisable() {
        if (resourcePack != null) {
            try {
                resourcePack.stop();
            } catch (Exception ignored) {
            }
        }
        if (tickTask != null) {
            try {
                tickTask.cancel();
            } catch (Exception ignored) {
            }
            tickTask = null;
        }
        if (foliaTickTask != null) {
            try {
                foliaTickTask.cancel();
            } catch (Exception ignored) {
            }
            foliaTickTask = null;
        }
        if (updateChecker != null) {
            try {
                updateChecker.stop();
            } catch (Exception ignored) {
            }
        }
        if (tables != null) {
            try {
                tables.shutdown();
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Failed to shut down tables cleanly", ex);
            }
        }
        // On Folia this method runs on the global region thread, so player inventories may not
        // be touched here. Backups stay on disk and are restored when the player joins again.
        if (backups != null && !Sched.isFolia()) {
            try {
                backups.restoreAllOnline(Bukkit.getOnlinePlayers());
            } catch (Exception ex) {
                getLogger().log(Level.WARNING, "Failed to restore player inventories", ex);
            }
        }
        instance = null;
    }
}
