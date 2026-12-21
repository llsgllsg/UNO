package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.Card;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The UNO items held by a seated player:
 * <ul>
 *     <li>the <b>hand item</b> — renders the currently selected card face in the player's hand.
 *     Left-click cycles to the next card, right-click plays it;</li>
 *     <li>three <b>action items</b> — one-click draw, shout UNO and leave the round.</li>
 * </ul>
 * Every item is bound to a table id and a bearer UUID via persistent data.
 */
public class HandItem {

    /** Fallback model (three fanned cards) used when no card face is selected. */
    public static final int MODEL = 56;

    /** Namespace of the persistent-data keys stored on the UNO items. */
    public static final String NAMESPACE = "llsgllsg";

    private static final MiniMessage MM = MiniMessage.miniMessage();

    /** One-click action items. {@link #modelId} continues right after the hand item model (56). */
    public enum Action {
        DRAW(57, "行动：摸牌", "<aqua><bold>摸牌</bold></aqua>",
                "<gray>按一下 <white>摸牌</white>：摸一张牌，或承受罚抽</gray>"),
        SHOUT(58, "行动：喊 UNO", "<gold><bold>喊 UNO</bold></gold>",
                "<gray>只剩一张手牌时，按一下 <white>喊 UNO</white></gray>"),
        LEAVE(59, "行动：退出", "<red><bold>退出</bold></red>",
                "<gray>按一下 <white>退出游戏</white>（进行中的牌局会因此结束）</gray>");

        public final int modelId;
        public final String displayTitle;
        public final String title;
        public final String description;

        Action(int modelId, String displayTitle, String title, String description) {
            this.modelId = modelId;
            this.displayTitle = displayTitle;
            this.title = title;
            this.description = description;
        }
    }

    private final NamespacedKey tableKey;
    private final NamespacedKey bearerKey;
    private final NamespacedKey indexKey;
    private final NamespacedKey actionKey;
    /** Key used by previous builds (namespace "uno"); such items are removed when seen. */
    private final NamespacedKey legacyTableKey;

    public HandItem(UnoPlugin plugin) {
        this.tableKey = new NamespacedKey(NAMESPACE, "hand_table");
        this.bearerKey = new NamespacedKey(NAMESPACE, "hand_bearer");
        this.indexKey = new NamespacedKey(NAMESPACE, "hand_index");
        this.actionKey = new NamespacedKey(NAMESPACE, "hand_action");
        this.legacyTableKey = new NamespacedKey("uno", "hand_table");
    }

    /** True for hand items created by builds that still used the old "uno" namespace. */
    public boolean isLegacyHandItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(legacyTableKey, PersistentDataType.STRING);
    }

    public ItemStack create(UUID tableId, UUID bearer) {
        return render(tableId, bearer, 0, 0, null, false);
    }

    /**
     * @param index    1-based position of the selected card in the sorted hand (0 when no card)
     * @param total    number of cards in hand (0 when the game has not started)
     * @param card     the selected card, or null when the bearer is not in an active game
     * @param playable whether this card could be played right now
     */
    public ItemStack render(UUID tableId, UUID bearer, int index, int total, Card card, boolean playable) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        String tableTag = "牌桌 #" + tableId.toString().substring(0, 4);
        Component name;
        List<Component> lore = new ArrayList<>();
        if (card != null) {
            String playableText = playable
                    ? "<green>✔ 现在可以出这张牌</green>"
                    : "<red>✘ 现在不能出这张牌</red>";
            name = MM.deserialize("<gold><bold>" + card.displayName() + "</bold></gold> <dark_gray>|</dark_gray> <white>手牌 " + total + " 张</white>");
            lore.add(grey("当前第 " + index + "/" + total + " 张 · " + playableText));
            lore.add(grey("<gray>左键 <white>切换下一张</white> · <gray>右键 <white>打出</white></gray>"));
            lore.add(Component.text(tableTag, NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        } else {
            name = MM.deserialize("<gold><bold>UNO 手牌</bold></gold>");
            lore.add(grey("<gray>左键或右键 <white>打开牌桌菜单</white>，入座后开始游戏</gray>"));
            lore.add(Component.text(tableTag, NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(tableKey, PersistentDataType.STRING, tableId.toString());
        pdc.set(bearerKey, PersistentDataType.STRING, bearer.toString());
        pdc.set(indexKey, PersistentDataType.INTEGER, index);
        item.setItemMeta(meta);
        item.setData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA,
                io.papermc.paper.datacomponent.item.CustomModelData.customModelData()
                        .addFloat(card != null ? card.modelId() : MODEL).build());
        return item;
    }

    /** Builds one of the three one-click action items bound to a table and bearer. */
    public ItemStack renderAction(UUID tableId, UUID bearer, Action action) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MM.deserialize(action.title).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(grey(action.description));
        lore.add(grey("<gray>左键或右键 <white>使用</white></gray>"));
        lore.add(Component.text("牌桌 #" + tableId.toString().substring(0, 4), NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(tableKey, PersistentDataType.STRING, tableId.toString());
        pdc.set(bearerKey, PersistentDataType.STRING, bearer.toString());
        pdc.set(actionKey, PersistentDataType.STRING, action.name());
        item.setItemMeta(meta);
        item.setData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_MODEL_DATA,
                io.papermc.paper.datacomponent.item.CustomModelData.customModelData()
                        .addFloat(action.modelId).build());
        return item;
    }

    private static Component grey(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }

    public boolean isHandItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(tableKey, PersistentDataType.STRING) && !pdc.has(actionKey, PersistentDataType.STRING);
    }

    /** True for the draw / shout / leave items. */
    public boolean isActionItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(tableKey, PersistentDataType.STRING) && pdc.has(actionKey, PersistentDataType.STRING);
    }

    /** True for every item owned by the UNO plugin (hand item and action items). */
    public boolean isUnoItem(ItemStack item) {
        return isHandItem(item) || isActionItem(item);
    }

    /** Which action this item triggers, or null when it is not an action item. */
    public Action action(ItemStack item) {
        if (!isActionItem(item)) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return Action.valueOf(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** 1-based selected card index stored on the item; 0 when unset. */
    public int index(ItemStack item) {
        if (!isHandItem(item)) return 0;
        Integer v = item.getItemMeta().getPersistentDataContainer().get(indexKey, PersistentDataType.INTEGER);
        return v == null ? 0 : v;
    }

    public UUID tableId(ItemStack item) {
        if (!isUnoItem(item)) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(tableKey, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public UUID bearer(ItemStack item) {
        if (!isUnoItem(item)) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(bearerKey, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
