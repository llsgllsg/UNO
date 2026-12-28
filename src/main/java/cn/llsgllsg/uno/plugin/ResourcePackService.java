package cn.llsgllsg.uno.plugin;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Keeps the language-specific {@code plugins/UNO/UNO-ResourcePack-<language>.zip} up to date
 * without shipping the (large) texture pack inside the jar. Only the single pack for the
 * configured language is downloaded (never all six languages): by default it follows the
 * top-level {@code language} setting, or {@code resource-pack.language} can pin another one.
 * On startup the file is downloaded asynchronously from the configured host (the OSS mirror)
 * and verified against its SHA-1; an existing file with the right hash is reused. When the
 * download fails (for example because the OSS traffic quota is used up) the
 * console gets a warning, online {@code uno.admin} players get a chat notice with a clickable
 * GitHub link, and the download is retried every {@code resource-pack.retry-minutes} minutes.
 * <p>
 * Players whose client reports a failed resource-pack download are pointed to the same GitHub
 * link. When {@code resource-pack.send-to-players} is enabled the plugin also pushes its own
 * (UNO only) pack on join; it is off by default because a server-wide pack manager such as
 * DynamicResourcePack usually distributes the merged pack already.
 */
public final class ResourcePackService implements Listener {

    /** File name prefix of the language pack inside the plugin data folder. */
    public static final String PACK_FILE_PREFIX = "UNO-ResourcePack-";
    /** File name suffix of the language pack inside the plugin data folder. */
    public static final String PACK_FILE_SUFFIX = ".zip";
    /** Whole-pack file name used before per-language packs existed. */
    public static final String LEGACY_PACK_FILE_NAME = "UNO-ResourcePack.zip";

    /** Stable pack id used when pushing the pack to players. */
    private static final UUID PACK_ID = UUID.fromString("3d5a3a1e-7b5f-4a3d-9c3b-0c2b2f7a9e61");

    private static final String DEFAULT_URL_TEMPLATE =
            "https://kyzdmcserver.cn-nb1.rains3.com/UNO-ResourcePack-{language}.zip";
    private static final String DEFAULT_GITHUB_URL_TEMPLATE =
            "https://github.com/llsgllsg/UNO/releases/latest/download/UNO-ResourcePack-{language}.zip";
    /** SHA-1 of the language packs distributed since 1.2.0; override with {@code resource-pack.sha1.<language>}. */
    private static final Map<String, String> DEFAULT_SHA1 = Map.of(
            "zh_cn", "051a1d673885dfa6a784013619c06d29624c6d6e",
            "en_us", "c7aa1b0ebc1f37787e6c7d5bc2ded41c51d05604",
            "fr_fr", "73da29dcc59d46e0974c1d6d890357f6115ed080",
            "de_de", "07230817106416dc45f18ee777cbcad7d8fd7480",
            "ja_jp", "b35681af4488c7be2e818466b5aa0878b1e4fe74",
            "es_es", "1b49dc452c4700873714597920257bb7756425b5");

    private final UnoPlugin plugin;
    private final boolean enabled;
    private final boolean sendToPlayers;
    private final String language;
    private final String url;
    private final String githubUrl;
    private final String sha1;
    private final long retryMinutes;

    private volatile boolean hostOk = true;
    private volatile boolean notified = false;
    private volatile boolean stopped = false;
    private BukkitTask paperRetry;
    private ScheduledTask foliaRetry;

    public ResourcePackService(UnoPlugin plugin) {
        this.plugin = plugin;
        migrateLegacyConfig(plugin);
        this.enabled = plugin.getConfig().getBoolean("resource-pack.enabled", true);
        this.sendToPlayers = plugin.getConfig().getBoolean("resource-pack.send-to-players", false);
        String configured = plugin.getConfig().getString("resource-pack.language", "auto");
        String code = (configured == null || configured.isBlank() || configured.equalsIgnoreCase("auto"))
                ? Lang.code() : Lang.normalize(configured);
        this.language = code;
        this.url = plugin.getConfig().getString("resource-pack.url-template", DEFAULT_URL_TEMPLATE)
                .replace("{language}", code);
        this.githubUrl = plugin.getConfig().getString("resource-pack.github-url-template", DEFAULT_GITHUB_URL_TEMPLATE)
                .replace("{language}", code);
        String configuredSha1 = plugin.getConfig().getString("resource-pack.sha1." + code, "");
        if (configuredSha1 == null || configuredSha1.isBlank()) configuredSha1 = DEFAULT_SHA1.getOrDefault(code, "");
        this.sha1 = configuredSha1.trim().toLowerCase(Locale.ROOT);
        this.retryMinutes = Math.max(1L, plugin.getConfig().getLong("resource-pack.retry-minutes", 30L));
    }

    /**
     * 1.2.0 shipped whole-pack keys ({@code resource-pack.url}, {@code github-url}, {@code sha1}).
     * Replace them once with the per-language templates so an upgraded server stops downloading
     * the 18 MB all-language pack.
     */
    private static void migrateLegacyConfig(UnoPlugin plugin) {
        if (!plugin.getConfig().isSet("resource-pack.url")) return;
        plugin.getConfig().set("resource-pack.url", null);
        plugin.getConfig().set("resource-pack.github-url", null);
        plugin.getConfig().set("resource-pack.sha1", null);
        if (!plugin.getConfig().isSet("resource-pack.language")) {
            plugin.getConfig().set("resource-pack.language", "auto");
        }
        if (!plugin.getConfig().isSet("resource-pack.url-template")) {
            plugin.getConfig().set("resource-pack.url-template", DEFAULT_URL_TEMPLATE);
        }
        if (!plugin.getConfig().isSet("resource-pack.github-url-template")) {
            plugin.getConfig().set("resource-pack.github-url-template", DEFAULT_GITHUB_URL_TEMPLATE);
        }
        plugin.saveConfig();
        plugin.getLogger().info("Updated the resource-pack config to the per-language layout.");
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        if (!enabled) {
            plugin.getLogger().info("Resource pack auto-download is disabled (resource-pack.enabled: false).");
            return;
        }
        plugin.getLogger().info("Resource pack language: " + language + " (" + url + ")");
        runAsync(this::ensureLocal);
    }

    public void stop() {
        stopped = true;
        if (paperRetry != null) {
            try {
                paperRetry.cancel();
            } catch (Exception ignored) {
            }
            paperRetry = null;
        }
        if (foliaRetry != null) {
            try {
                foliaRetry.cancel();
            } catch (Exception ignored) {
            }
            foliaRetry = null;
        }
    }

    /** File the plugin downloads to / reads from. */
    public File localFile() {
        return new File(plugin.getDataFolder(), PACK_FILE_PREFIX + language + PACK_FILE_SUFFIX);
    }

    /** True while the last download attempt / check succeeded. */
    public boolean hostOk() {
        return hostOk;
    }

    private void runAsync(Runnable task) {
        if (Sched.isFolia()) {
            Bukkit.getAsyncScheduler().runNow(plugin, scheduled -> task.run());
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
        }
    }

    private synchronized void scheduleRetry() {
        if (stopped || paperRetry != null || foliaRetry != null) return;
        if (Sched.isFolia()) {
            foliaRetry = Bukkit.getAsyncScheduler().runDelayed(plugin, task -> {
                foliaRetry = null;
                if (!stopped) ensureLocal();
            }, retryMinutes, TimeUnit.MINUTES);
        } else {
            paperRetry = Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
                paperRetry = null;
                if (!stopped) ensureLocal();
            }, retryMinutes * 60L * 20L);
        }
    }

    /** Runs on an async thread: make sure a valid local pack exists, downloading it when needed. */
    private void ensureLocal() {
        File dir = plugin.getDataFolder();
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            plugin.getLogger().warning("Could not create the UNO plugin folder " + dir);
            return;
        }
        File out = localFile();
        if (isValid(out)) {
            hostOk = true;
            notified = false;
            onPackReady();
            return;
        }
        // A whole-language pack from 1.2.0 is no longer used; remove it so it does not linger.
        File legacy = new File(dir, LEGACY_PACK_FILE_NAME);
        if (legacy.isFile() && !legacy.equals(out) && legacy.delete()) {
            plugin.getLogger().info("Removed the old all-language resource pack " + legacy.getName() + ".");
        }
        Path tmp = new File(dir, out.getName() + ".download").toPath();
        try {
            Files.deleteIfExists(tmp);
            downloadTo(tmp);
            if (!sha1Matches(tmp)) {
                throw new IOException("SHA-1 mismatch after downloading from " + url);
            }
            try {
                Files.move(tmp, out.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicNotSupported) {
                Files.move(tmp, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            hostOk = true;
            notified = false;
            plugin.getLogger().info("UNO resource pack ready: " + out.getPath() + " (" + out.length()
                    + " bytes, downloaded from " + url + ").");
            onPackReady();
        } catch (Exception ex) {
            try {
                Files.deleteIfExists(tmp);
            } catch (Exception ignored) {
            }
            hostOk = false;
            plugin.getLogger().warning("Could not download the UNO resource pack from " + url + ": " + ex
                    + " - download it manually from " + githubUrl + " and save it as " + out.getPath()
                    + " (retrying every " + retryMinutes + " minute(s)).");
            if (!notified) {
                notified = true;
                Sched.global(plugin, this::notifyAdmins);
            }
            scheduleRetry();
        }
    }

    private void downloadTo(Path dest) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", "UNO-Plugin/" + plugin.getPluginMeta().getVersion());
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code + " " + conn.getResponseMessage());
            }
            try (InputStream in = conn.getInputStream(); OutputStream os = Files.newOutputStream(dest)) {
                in.transferTo(os);
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean isValid(File file) {
        return file.isFile() && file.length() > 0 && sha1Matches(file.toPath());
    }

    private boolean sha1Matches(Path file) {
        if (sha1.isEmpty()) return Files.isRegularFile(file) && fileSize(file) > 0;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) digest.update(buf, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest()).equals(sha1);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Could not hash " + file + ": " + ex);
            return false;
        }
    }

    private static long fileSize(Path file) {
        try {
            return Files.size(file);
        } catch (IOException ex) {
            return -1L;
        }
    }

    /** Called from the async download thread once a valid local pack exists. */
    private void onPackReady() {
        if (!plugin.getConfig().getBoolean("auto-merge-resource-pack.enabled", false)) return;
        Sched.global(plugin, () -> ExternalPackMerger.run(plugin, localFile()));
    }

    private void notifyAdmins() {
        File out = localFile();
        Component msg = Component.text("[UNO] ", NamedTextColor.GOLD)
                .append(Component.text("OSS 资源包下载失败（可能流量已用完）。请手动下载并覆盖 ", NamedTextColor.YELLOW))
                .append(Component.text(out.getPath(), NamedTextColor.WHITE))
                .append(Component.text("，或点击下载：", NamedTextColor.YELLOW))
                .append(Component.text("[GitHub]", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.openUrl(githubUrl))
                        .hoverEvent(HoverEvent.showText(Component.text(githubUrl, NamedTextColor.GRAY))));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("uno.admin")) Sched.player(plugin, p, () -> p.sendMessage(msg));
        }
    }

    private void sendGithubPrompt(Player player) {
        Component link = Component.text(githubUrl, NamedTextColor.GREEN)
                .clickEvent(ClickEvent.openUrl(githubUrl))
                .hoverEvent(HoverEvent.showText(Component.text(githubUrl, NamedTextColor.GRAY)));
        player.sendMessage(Ui.mm("<yellow>UNO 资源包下载失败，请到 GitHub 下载并安装：</yellow> ").append(link));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!sendToPlayers) return;
        Player player = event.getPlayer();
        Sched.globalLater(plugin, 20L, () -> {
            if (!player.isOnline()) return;
            Sched.player(plugin, player, () -> {
                if (!player.isOnline()) return;
                if (!hostOk) {
                    sendGithubPrompt(player);
                    return;
                }
                try {
                    byte[] hash = sha1.isEmpty() ? null : HexFormat.of().parseHex(sha1);
                    String promptText = plugin.getConfig().getString("resource-pack.prompt", "");
                    Component prompt = promptText.isBlank() ? Component.empty() : Ui.mm(promptText);
                    boolean force = plugin.getConfig().getBoolean("resource-pack.force", false);
                    player.setResourcePack(PACK_ID, url, hash, prompt, force);
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Could not send the UNO resource pack to " + player.getName() + ": " + ex);
                }
            });
        });
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        PlayerResourcePackStatusEvent.Status status = event.getStatus();
        if (status != PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD
                && status != PlayerResourcePackStatusEvent.Status.INVALID_URL) return;
        Player player = event.getPlayer();
        Sched.player(plugin, player, () -> {
            if (player.isOnline()) sendGithubPrompt(player);
        });
    }
}
