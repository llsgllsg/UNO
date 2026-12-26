package cn.llsgllsg.uno.plugin;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * Item factory for the resource-pack driven card models.
 * Custom model data values: 1..54 card faces, 55 card back, 56 hand icon, 57..59 the action
 * items. Every language has its own block of 100 values (language index * 100 + base value);
 * the model definitions in the resource pack dispatch on these thresholds.
 */
public final class CardModels {

    private CardModels() {
    }

    /** Width of the custom-model-data block reserved for one language. */
    public static final int LANG_STRIDE = 100;

    /** Custom model data of a base model in the language that is currently active. */
    public static int localModel(int baseModel) {
        return Lang.index() * LANG_STRIDE + baseModel;
    }

    /** Applies the custom model data of a base model (in the active language) to an item. */
    public static void applyModel(ItemStack item, int baseModel) {
        item.setData(DataComponentTypes.CUSTOM_MODEL_DATA,
                CustomModelData.customModelData().addFloat(localModel(baseModel)).build());
    }

    public static ItemStack displayItem(int customModelData) {
        ItemStack item = new ItemStack(Material.PAPER);
        applyModel(item, customModelData);
        return item;
    }
}
