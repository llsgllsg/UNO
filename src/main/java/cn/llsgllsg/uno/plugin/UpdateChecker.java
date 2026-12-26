package cn.llsgllsg.uno.plugin;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Periodically asks GitHub for the newest UNO release. When it is newer than the installed
 * jar, players with the {@code uno.admin} permission (operators by default) get a chat notice
 * with a clickable download link. The check runs asynchronously and never blocks the server.
 */
public final class UpdateChecker {

    private static final String LATEST_RELEASE = "https://api.github.com/repos/llsgllsg/UNO/releases/latest";
    private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern URL = Pattern.compile("\"html_url\"\\s*:\\s*\"([^\"]+)\"");

    private final UnoPlugin plugin;
    private String currentVersion;
    private volatile String latestVersion;
    private volatile String latestUrl;
    private BukkitTask paperTask;
    private ScheduledTask foliaTask;

    public UpdateChecker(UnoPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("update-check.enabled", true)) return;
        long minutes = Math.max(1L, plugin.getConfig().getLong("update-check.interval-minutes", 30L));
        currentVersion = plugin.getPluginMeta().getVersion();
        if (Sched.isFolia()) {
            foliaTask = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, task -> check(), 5L, minutes * 60L, TimeUnit.SECONDS);
        } else {
            long periodTicks = minutes * 60L * 20L;
            paperTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::check, 100L, periodTicks);
        }
    }

    public void stop() {
        if (paperTask != null) {
            try {
                paperTask.cancel();
            } catch (Exception ignored) {
            }
            paperTask = null;
        }
        if (foliaTask != null) {
            try {
                foliaTask.cancel();
            } catch (Exception ignored) {
            }
            foliaTask = null;
        }
    }

    /** Latest version tag known to be newer than ours, or null. */
    public String latestVersion() {
        return latestVersion;
    }

    /** Runs on an async thread: fetch the newest release and notify admins when it is newer. */
    private void check() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(LATEST_RELEASE).toURL().openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", "UNO-Plugin/" + currentVersion);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            if (conn.getResponseCode() != 200) return;
            String body;
            try (InputStream in = conn.getInputStream()) {
                body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            Matcher tm = TAG.matcher(body);
            if (!tm.find()) return;
            String tag = tm.group(1);
            String url = "https://github.com/llsgllsg/UNO/releases/latest";
            Matcher um = URL.matcher(body);
            if (um.find()) url = um.group(1);
            if (!isNewer(tag, currentVersion)) {
                return;
            }
            latestVersion = tag;
            latestUrl = url;
            final String notifyTag = tag;
            final String notifyUrl = url;
            // Back to the main / global region thread before touching players and the log.
            Sched.global(plugin, () -> notifyAdmins(notifyTag, notifyUrl));
        } catch (Exception ex) {
            plugin.getLogger().log(Level.FINE, "UNO update check failed: " + ex);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void notifyAdmins(String tag, String url) {
        Component msg = Component.text("[UNO] ", NamedTextColor.GOLD)
                .append(Component.text("发现新版本 ", NamedTextColor.YELLOW))
                .append(Component.text(tag, NamedTextColor.WHITE))
                .append(Component.text("（当前 " + currentVersion + "）。", NamedTextColor.YELLOW))
                .append(Component.text("[点击查看更新]", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.openUrl(url))
                        .hoverEvent(HoverEvent.showText(Component.text(url, NamedTextColor.GRAY))));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("uno.admin")) p.sendMessage(msg);
        }
        plugin.getLogger().info("New UNO version available: " + tag + " (running " + currentVersion + ") - " + url);
    }

    /** True when {@code remote} is a newer dotted version than {@code current} (leading "v" ignored). */
    static boolean isNewer(String remote, String current) {
        int[] r = parse(remote);
        int[] c = parse(current);
        for (int i = 0; i < Math.max(r.length, c.length); i++) {
            int a = i < r.length ? r[i] : 0;
            int b = i < c.length ? c[i] : 0;
            if (a != b) return a > b;
        }
        return false;
    }

    private static int[] parse(String version) {
        if (version == null) return new int[0];
        String s = version.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        String core = s.split("[-+]", 2)[0];
        String[] parts = core.split("\\.");
        int[] out = new int[parts.length];
        int n = 0;
        for (String part : parts) {
            int value = 0;
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                if (ch < '0' || ch > '9') break;
                value = value * 10 + (ch - '0');
            }
            out[n++] = value;
        }
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
    }
}
