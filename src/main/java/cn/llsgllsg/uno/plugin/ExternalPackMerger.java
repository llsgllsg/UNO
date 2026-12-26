package cn.llsgllsg.uno.plugin;

import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Optional helper for servers that let ItemsAdder or CraftEngine build their own resource pack.
 * <p>
 * When {@code auto-merge-resource-pack.enabled} is true the UNO resource pack (the zip that
 * {@link ResourcePackService} keeps in {@code plugins/UNO/UNO-ResourcePack.zip}) is unpacked
 * into the sibling plugin folder ("<plugins>/ItemsAdder/contents/uno/resourcepack" or
 * "<plugins>/CraftEngine/resources/uno/resourcepack") so the next ItemsAdder/CraftEngine pack
 * generation includes UNO's own assets. The folders are detected automatically; when neither is
 * installed nothing happens. The option is off by default.
 */
public final class ExternalPackMerger {

    /** File name of the resource pack inside the plugin data folder. */
    public static final String PACK_FILE_NAME = ResourcePackService.PACK_FILE_NAME;

    private ExternalPackMerger() {
    }

    public static void run(UnoPlugin plugin, File packFile) {
        FileConfiguration config = plugin.getConfig();
        if (!config.getBoolean("auto-merge-resource-pack.enabled", false)) return;
        if (packFile == null || !packFile.isFile()) {
            plugin.getLogger().warning("auto-merge-resource-pack is enabled but " + packFile
                    + " does not exist yet; skipped.");
            return;
        }

        File pluginsDir = plugin.getDataFolder().getParentFile();
        File itemsAdder = new File(pluginsDir, "ItemsAdder");
        File craftEngine = new File(pluginsDir, "CraftEngine");
        boolean found = false;

        if (itemsAdder.isDirectory() && new File(itemsAdder, "contents").isDirectory()) {
            found = true;
            File target = new File(itemsAdder, "contents/uno/resourcepack");
            int n = unpackAssets(plugin, packFile, target);
            if (n > 0) {
                plugin.getLogger().info("Auto-merged UNO resource pack into ItemsAdder contents/uno/resourcepack (" + n + " files).");
            }
        }
        if (craftEngine.isDirectory() && new File(craftEngine, "resources").isDirectory()) {
            found = true;
            File dir = new File(craftEngine, "resources/uno");
            File target = new File(dir, "resourcepack");
            int n = unpackAssets(plugin, packFile, target);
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

    /** Copies every assets/ entry of the local pack zip into {@code target}; returns the file count. */
    private static int unpackAssets(UnoPlugin plugin, File packFile, File target) {
        int count = 0;
        try (InputStream raw = new FileInputStream(packFile); ZipInputStream zip = new ZipInputStream(raw)) {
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
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to auto-merge the UNO resource pack: " + e);
        }
        return count;
    }
}
