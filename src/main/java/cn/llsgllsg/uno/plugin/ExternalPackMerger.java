package cn.llsgllsg.uno.plugin;

import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Optional helper for servers that let ItemsAdder or CraftEngine build their own resource pack.
 * <p>
 * When {@code auto-merge-resource-pack.enabled} is true the bundled UNO resource pack is unpacked
 * into the sibling plugin folder ("<plugins>/ItemsAdder/contents/uno/resourcepack" or
 * "<plugins>/CraftEngine/resources/uno/resourcepack") so the next ItemsAdder/CraftEngine pack
 * generation includes UNO's own assets. The folders are detected automatically; when neither is
 * installed nothing happens. The option is off by default.
 */
public final class ExternalPackMerger {

    /** File name of the resource pack that is exported into the plugin data folder. */
    public static final String PACK_FILE_NAME = "UNO-ResourcePack.zip";

    private ExternalPackMerger() {
    }

    /**
     * Writes the bundled resource pack into the UNO plugin folder
     * ({@code plugins/UNO/UNO-ResourcePack.zip}) so it can be handed to players or uploaded to a
     * pack host without unpacking the plugin jar. The file is replaced whenever its content
     * differs from the version bundled in the currently installed jar.
     */
    public static File exportToPluginFolder(UnoPlugin plugin) {
        File dir = plugin.getDataFolder();
        File out = new File(dir, PACK_FILE_NAME);
        try (InputStream raw = plugin.getResource("pack/UNO-ResourcePack.zip")) {
            if (raw == null) {
                plugin.getLogger().warning("Bundled resource pack (pack/UNO-ResourcePack.zip) is missing from the UNO jar.");
                return null;
            }
            byte[] bytes = raw.readAllBytes();
            boolean same = out.isFile() && out.length() == bytes.length
                    && java.util.Arrays.equals(Files.readAllBytes(out.toPath()), bytes);
            if (!same) {
                if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
                    plugin.getLogger().warning("Could not create plugin folder " + dir);
                    return null;
                }
                File tmp = new File(dir, PACK_FILE_NAME + ".tmp");
                Files.write(tmp.toPath(), bytes);
                Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
                plugin.getLogger().info("Resource pack written to " + out.getPath() + " (" + bytes.length + " bytes).");
            }
            return out;
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to export the UNO resource pack: " + e);
            return null;
        }
    }

    public static void run(UnoPlugin plugin) {
        exportToPluginFolder(plugin);
        FileConfiguration config = plugin.getConfig();
        if (!config.getBoolean("auto-merge-resource-pack.enabled", false)) return;

        File pluginsDir = plugin.getDataFolder().getParentFile();
        File itemsAdder = new File(pluginsDir, "ItemsAdder");
        File craftEngine = new File(pluginsDir, "CraftEngine");
        boolean found = false;

        if (itemsAdder.isDirectory() && new File(itemsAdder, "contents").isDirectory()) {
            found = true;
            File target = new File(itemsAdder, "contents/uno/resourcepack");
            int n = unpackAssets(plugin, target);
            if (n > 0) {
                plugin.getLogger().info("Auto-merged UNO resource pack into ItemsAdder contents/uno/resourcepack (" + n + " files).");
            }
        }
        if (craftEngine.isDirectory() && new File(craftEngine, "resources").isDirectory()) {
            found = true;
            File dir = new File(craftEngine, "resources/uno");
            File target = new File(dir, "resourcepack");
            int n = unpackAssets(plugin, target);
            if (n > 0) {
                try {
                    File packYml = new File(dir, "pack.yml");
                    if (!packYml.isFile()) {
                        Files.writeString(packYml.toPath(),
                                "author: llsgllsg\nversion: 1\ndescription: UNO card game assets (auto merged)\nnamespace: llsgllsg\nenable: true\n",
                                StandardCharsets.UTF_8);
                    }
                } catch (Exception e) {
                    plugin.getLogger().warning("Could not write CraftEngine pack.yml: " + e.getMessage());
                }
                plugin.getLogger().info("Auto-merged UNO resource pack into CraftEngine resources/uno/resourcepack (" + n + " files).");
            }
        }
        if (!found) {
            plugin.getLogger().info("auto-merge-resource-pack is enabled but no ItemsAdder/CraftEngine folder was found next to the UNO plugin folder; skipped.");
        }
    }

    /** Copies every assets/ entry of the bundled pack zip into {@code target}; returns the file count. */
    private static int unpackAssets(UnoPlugin plugin, File target) {
        int count = 0;
        try (InputStream raw = plugin.getResource("pack/UNO-ResourcePack.zip")) {
            if (raw == null) {
                plugin.getLogger().warning("Bundled resource pack (pack/UNO-ResourcePack.zip) is missing from the UNO jar.");
                return 0;
            }
            try (ZipInputStream zip = new ZipInputStream(raw)) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (entry.isDirectory() || !name.startsWith("assets/") || name.contains("..")) continue;
                    File out = new File(target, name);
                    File parent = out.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
                        plugin.getLogger().warning("Could not create folder " + parent);
                        continue;
                    }
                    try (OutputStream os = new FileOutputStream(out)) {
                        zip.transferTo(os);
                    }
                    count++;
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to auto-merge the UNO resource pack: " + e);
        }
        return count;
    }
}
