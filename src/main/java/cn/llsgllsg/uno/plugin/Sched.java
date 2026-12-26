package cn.llsgllsg.uno.plugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Thread-aware scheduling helpers.
 * <p>
 * On Spigot / Paper everything is simply run on the main server thread. On Folia the same
 * calls are routed through the region / entity schedulers so that world and entity access
 * happens on the thread that actually owns the target.
 */
public final class Sched {

    private static final boolean FOLIA = detectFolia();

    private Sched() {
    }

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when the server is Folia (or a fork that ships the regionised tick loop). */
    public static boolean isFolia() {
        return FOLIA;
    }

    /** Runs the task on the main thread (Paper / Spigot) or the global region thread (Folia). */
    public static void global(Plugin plugin, Runnable task) {
        if (FOLIA) Bukkit.getGlobalRegionScheduler().run(plugin, scheduled -> task.run());
        else Bukkit.getScheduler().runTask(plugin, task);
    }

    /** Runs the task later on the main thread / global region thread. */
    public static void globalLater(Plugin plugin, long delayTicks, Runnable task) {
        if (FOLIA) {
            Bukkit.getGlobalRegionScheduler().runDelayed(plugin, scheduled -> task.run(), Math.max(1L, delayTicks));
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, task, Math.max(0L, delayTicks));
        }
    }

    /**
     * Runs the task on the thread that owns the region of {@code loc}. Without a location the
     * task falls back to the global thread.
     */
    public static void region(Plugin plugin, Location loc, Runnable task) {
        if (FOLIA) {
            if (loc != null) {
                Bukkit.getRegionScheduler().execute(plugin, loc, task);
            } else {
                Bukkit.getGlobalRegionScheduler().run(plugin, scheduled -> task.run());
            }
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    /** Runs the task later on the thread that owns the region of {@code loc}. */
    public static void regionLater(Plugin plugin, Location loc, long delayTicks, Runnable task) {
        long delay = Math.max(0L, delayTicks);
        if (FOLIA) {
            if (loc != null) {
                if (delay == 0) Bukkit.getRegionScheduler().execute(plugin, loc, task);
                else Bukkit.getRegionScheduler().runDelayed(plugin, loc, scheduled -> task.run(), delay);
            } else {
                Bukkit.getGlobalRegionScheduler().runDelayed(plugin, scheduled -> task.run(), Math.max(1L, delay));
            }
        } else if (delay == 0) {
            Bukkit.getScheduler().runTask(plugin, task);
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, task, delay);
        }
    }

    /** Runs the task on the thread that currently owns {@code player}. */
    public static void player(Plugin plugin, Player player, Runnable task) {
        if (FOLIA) player.getScheduler().run(plugin, scheduled -> task.run(), null);
        else Bukkit.getScheduler().runTask(plugin, task);
    }

    /**
     * Teleports an entity. Folia forbids the synchronous {@code teleport} call and requires
     * {@code teleportAsync}, which every Paper version since 1.19 also provides.
     */
    public static void teleport(Entity entity, Location loc) {
        if (FOLIA) entity.teleportAsync(loc);
        else entity.teleport(loc);
    }
}
