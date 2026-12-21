package cn.llsgllsg.uno.plugin;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * Item factory for the resource-pack driven card models.
 * Custom model data values: 1..54 card faces, 55 card back, 56 hand icon.
 */
public final class CardModels {

    private CardModels() {
    }

    public static ItemStack displayItem(int customModelData) {
        ItemStack item = new ItemStack(Material.PAPER);
        item.setData(DataComponentTypes.CUSTOM_MODEL_DATA,
                CustomModelData.customModelData().addFloat(customModelData).build());
        return item;
    }
}
