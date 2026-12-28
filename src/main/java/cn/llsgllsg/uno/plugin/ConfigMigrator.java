package cn.llsgllsg.uno.plugin;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Brings an old {@code config.yml} up to the layout of the running plugin release.
 * <p>
 * The configuration carries a {@code config-version} number (an absent number means version 1).
 * On startup, when the number is older than {@link #CURRENT_VERSION}, the old file is backed up
 * as {@code config-backup-v<old>.yml} and a fresh copy is written from the bundled template:
 * all comments and the current layout come from the template, while every value the user had
 * set is copied over. Keys that only existed in older layouts are translated (for example the
 * 1.2.0 whole-pack {@code resource-pack.url} becomes the per-language
 * {@code resource-pack.url-template}). Unknown keys are dropped; configuration files with a
 * newer version than this plugin understands are left untouched.
 */
public final class ConfigMigrator {

    /** Version written by this plugin release. Bump it whenever the config layout changes. */
    public static final int CURRENT_VERSION = 2;

    /** GitHub fallback used by 1.2.1+: always resolves to the assets of the newest release. */
    static final String DEFAULT_GITHUB_URL_TEMPLATE =
            "https://github.com/llsgllsg/UNO/releases/latest/download/UNO-ResourcePack-{language}.zip";

    private static final Pattern KEY = Pattern.compile("^([A-Za-z0-9_.-]+):(?:[ \\t]+(.*))?$");

    private ConfigMigrator() {
    }

    /** Runs on plugin enable, before any other part reads the configuration. */
    public static void migrate(UnoPlugin plugin) {
        File dir = plugin.getDataFolder();
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            plugin.getLogger().warning("Could not create the UNO plugin folder " + dir);
            plugin.saveDefaultConfig();
            return;
        }
        File file = new File(dir, "config.yml");
        if (!file.isFile()) {
            plugin.saveDefaultConfig();
            return;
        }
        YamlConfiguration old = new YamlConfiguration();
        try {
            old.load(file);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Could not read config.yml to check its version: " + ex);
            return;
        }
        int version = old.getInt("config-version", 1);
        if (version >= CURRENT_VERSION) return;

        try {
            String template = readBundledConfig(plugin);
            String migrated = migrateText(template, old);
            Path backup = new File(dir, "config-backup-v" + version + ".yml").toPath();
            if (Files.exists(backup)) {
                backup = new File(dir, "config-backup-v" + version + "-" + System.currentTimeMillis() + ".yml").toPath();
            }
            Files.copy(file.toPath(), backup, StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(file.toPath(), migrated, StandardCharsets.UTF_8);
            plugin.reloadConfig();
            plugin.getLogger().info("config.yml upgraded: v" + version + " -> v" + CURRENT_VERSION
                    + " (old file backed up as " + backup.getFileName() + ").");
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to upgrade config.yml: " + ex);
        }
    }

    private static String readBundledConfig(UnoPlugin plugin) throws IOException {
        try (InputStream in = plugin.getResource("config.yml")) {
            if (in == null) throw new IOException("bundled config.yml is missing from the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Builds the upgraded config text from the bundled template and the old configuration.
     * Kept free of Bukkit server calls so it can be unit tested.
     */
    static String migrateText(String template, YamlConfiguration old) {
        Map<String, Object> overrides = new LinkedHashMap<>();

        // 1) Every scalar setting of the new layout that already existed in the old file is kept.
        for (String path : leafPaths(template)) {
            if (path.equals("config-version")) continue;
            if (!old.contains(path, true)) continue;
            Object value = old.get(path);
            if (value instanceof String || value instanceof Number || value instanceof Boolean) {
                overrides.put(path, value);
            }
        }

        // 2) Configs from 1.2.0 and earlier used one whole-pack URL instead of per-language
        //    templates. Derive the template form (".../UNO-ResourcePack-{language}.zip") so an
        //    upgraded server keeps its mirror instead of falling back to the built-in one.
        if (!old.contains("resource-pack.url-template")) {
            String derived = deriveTemplate(old.getString("resource-pack.url"));
            if (derived != null) overrides.put("resource-pack.url-template", derived);
        }
        if (!old.contains("resource-pack.github-url-template")) {
            String derived = deriveTemplate(old.getString("resource-pack.github-url"));
            if (derived != null) overrides.put("resource-pack.github-url-template", derived);
        }

        // 3) The 1.2.0 default GitHub link pinned the release tag (v1.2.0). Defaults now use
        //    the tag-less /releases/latest/ path so the fallback keeps working after upgrades.
        Object github = overrides.get("resource-pack.github-url-template");
        if (github instanceof String s && s.contains("/releases/download/")) {
            overrides.put("resource-pack.github-url-template", DEFAULT_GITHUB_URL_TEMPLATE);
        }

        String text = applyOverrides(template, overrides);

        // 4) Per-language SHA-1 overrides (resource-pack.sha1.<language>) are not part of the
        //    bundled template; re-insert them right under the resource-pack section header.
        ConfigurationSection sha = old.getConfigurationSection("resource-pack.sha1");
        if (sha != null && !sha.getKeys(false).isEmpty()) {
            StringBuilder block = new StringBuilder("  sha1:\n");
            for (String key : sha.getKeys(false)) {
                String value = sha.getString(key);
                if (value != null) {
                    block.append("    ").append(key).append(": ").append(quote(value)).append('\n');
                }
            }
            // Find the standalone top-level "resource-pack:" header (not "auto-merge-resource-pack:").
            String[] lines = text.split("\n", -1);
            StringBuilder out = new StringBuilder(text.length() + block.length());
            for (String line : lines) {
                out.append(line).append('\n');
                if (line.strip().equals("resource-pack:") && line.length() - line.stripLeading().length() == 0) {
                    out.append(block);
                }
            }
            // drop the extra newline added after the last line
            out.setLength(out.length() - 1);
            text = out.toString();
        }
        return text;
    }

    /**
     * Turns an old whole-pack download URL into a per-language template. Returns {@code null}
     * when nothing sensible can be derived (the new default is then used).
     */
    static String deriveTemplate(String legacy) {
        if (legacy == null || legacy.isBlank()) return null;
        if (legacy.contains("{language}")) return legacy;
        if (!legacy.endsWith(".zip")) return null;
        String fileName = legacy.substring(legacy.lastIndexOf('/') + 1);
        // The old merged server pack (1.zip) is not a UNO language pack; fall back to defaults.
        if (fileName.equalsIgnoreCase("1.zip")) return null;
        int slash = legacy.lastIndexOf('/');
        if (slash < 0) return null;
        String template = legacy.substring(0, slash + 1) + "UNO-ResourcePack-{language}.zip";
        if (template.contains("/releases/download/")) {
            template = template.replaceFirst("/releases/download/[^/]+/", "/releases/latest/download/");
        }
        return template;
    }

    /** Dot-separated paths of every scalar {@code key: value} line of the template. */
    private static List<String> leafPaths(String template) {
        List<String> paths = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        List<Integer> indents = new ArrayList<>();
        for (String line : template.split("\n", -1)) {
            String stripped = line.strip();
            if (stripped.isEmpty() || stripped.startsWith("#")) continue;
            int indent = line.length() - line.stripLeading().length();
            Matcher m = KEY.matcher(stripped);
            if (!m.matches()) continue;
            while (!indents.isEmpty() && indents.get(indents.size() - 1) >= indent) {
                indents.remove(indents.size() - 1);
                keys.remove(keys.size() - 1);
            }
            String key = m.group(1);
            String rest = m.group(2);
            String path = keys.isEmpty() ? key : String.join(".", keys) + "." + key;
            if (rest != null && !rest.isBlank() && !rest.startsWith("#")) paths.add(path);
            keys.add(key);
            indents.add(indent);
        }
        return paths;
    }

    /** Rewrites the template's scalar values for the given dot-separated paths, keeping comments. */
    private static String applyOverrides(String template, Map<String, Object> overrides) {
        String[] lines = template.split("\n", -1);
        List<String> keys = new ArrayList<>();
        List<Integer> indents = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String stripped = line.strip();
            if (stripped.isEmpty() || stripped.startsWith("#")) continue;
            int indent = line.length() - line.stripLeading().length();
            Matcher m = KEY.matcher(stripped);
            if (!m.matches()) continue;
            while (!indents.isEmpty() && indents.get(indents.size() - 1) >= indent) {
                indents.remove(indents.size() - 1);
                keys.remove(keys.size() - 1);
            }
            String key = m.group(1);
            String rest = m.group(2);
            String path = keys.isEmpty() ? key : String.join(".", keys) + "." + key;
            if (rest != null && !rest.isBlank() && overrides.containsKey(path)) {
                lines[i] = " ".repeat(indent) + key + ": " + yamlValue(overrides.get(path));
            }
            keys.add(key);
            indents.add(indent);
        }
        return String.join("\n", lines);
    }

    private static String yamlValue(Object value) {
        if (value instanceof Boolean || value instanceof Number) return value.toString();
        return quote(String.valueOf(value));
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }
}
