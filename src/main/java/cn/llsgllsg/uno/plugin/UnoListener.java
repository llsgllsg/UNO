package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.CardPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Bridges Bukkit events to table actions.
 */
public class UnoListener implements Listener {

    private final UnoPlugin plugin;

    public UnoListener(UnoPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        Action action = event.getAction();
        boolean rightClick = action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR;
        boolean leftClick = action == Action.LEFT_CLICK_BLOCK || action == Action.LEFT_CLICK_AIR;
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (plugin.handItem.isActionItem(held)) {
            if (leftClick || rightClick) {
                event.setCancelled(true);
                handleActionItem(player, held);
            }
            return;
        }
        if (plugin.handItem.isHandItem(held)) {
            if (leftClick) {
                event.setCancelled(true);
                handleHandItemLeftClick(player, held);
            } else if (rightClick) {
                event.setCancelled(true);
                handleHandItemRightClick(player, held);
            }
            return;
        }
        // Right click a table block without holding an UNO item.
        if (rightClick && event.getClickedBlock() != null) {
            Location loc = event.getClickedBlock().getLocation();
            UnoTable table = plugin.tables.getByBlock(loc);
            if (table != null) {
                event.setCancelled(true);
                if (table.game == null && table.seatOf(player.getUniqueId()) == null) {
                    table.join(player, null);
                } else {
                    plugin.menus.openTableMenu(player, table);
                }
            }
        }
    }

    /** Returns the table this UNO item belongs to, or null when the item is stale / forged. */
    private UnoTable validTable(Player player, ItemStack item) {
        UUID tableId = plugin.handItem.tableId(item);
        UUID bearer = plugin.handItem.bearer(item);
        UnoTable table = tableId == null ? null : plugin.tables.get(tableId);
        if (table == null || bearer == null || !bearer.equals(player.getUniqueId())) return null;
        if (table.playerOf(player.getUniqueId()) == null) return null;
        return table;
    }

    private void discardStale(Player player) {
        player.getInventory().setItemInMainHand(null);
        player.sendMessage(Ui.mm("<red>这个 UNO 物品已失效（牌桌或座位不存在），已自动移除。</red>"));
    }

    /** One-click action items: draw / shout UNO / leave. Both left and right click trigger them. */
    private void handleActionItem(Player player, ItemStack item) {
        HandItem.Action kind = plugin.handItem.action(item);
        UnoTable table = validTable(player, item);
        if (kind == null || table == null) {
            discardStale(player);
            return;
        }
        switch (kind) {
            case DRAW -> {
                if (table.game == null) {
                    player.sendActionBar(Ui.mm("<gray>游戏尚未开始。</gray>"));
                    return;
                }
                plugin.commands.drawFor(player);
            }
            case SHOUT -> {
                if (table.game == null) {
                    player.sendActionBar(Ui.mm("<gray>游戏尚未开始。</gray>"));
                    return;
                }
                plugin.commands.shoutFor(player);
            }
            case LEAVE -> plugin.commands.leaveFor(player);
        }
    }

    /** Right click the hand item: play the card shown on it; idle table opens the table menu. */
    private void handleHandItemRightClick(Player player, ItemStack item) {
        UnoTable table = validTable(player, item);
        if (table == null) {
            discardStale(player);
            return;
        }
        if (table.game == null) {
            plugin.menus.openTableMenu(player, table);
            return;
        }
        int index = plugin.handItem.index(item);
        if (index < 1) index = 1;
        plugin.commands.playIndex(player, table, index, null);
    }

    /** Left click the hand item: cycle the selected card face. Idle table opens the table menu. */
    private void handleHandItemLeftClick(Player player, ItemStack item) {
        UnoTable table = validTable(player, item);
        if (table == null) {
            discardStale(player);
            return;
        }
        if (table.game == null) {
            plugin.menus.openTableMenu(player, table);
            return;
        }
        table.cycleHandItem(player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBreak(BlockBreakEvent event) {
        UnoTable table = plugin.tables.getByBlock(event.getBlock().getLocation());
        if (table == null) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(Ui.mm("<red>这是 UNO 的牌桌，不能直接破坏。请使用 <white>/uno remove</white> 拆除。</red>"));
    }

    /**
     * Right-clicking an entity (item frame, armor stand, villager ...) while holding an UNO item must
     * never insert the item into that entity. Action items trigger their action, the hand item plays
     * the shown card, exactly like a right-click in the air.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (plugin.handItem.isActionItem(held)) {
            event.setCancelled(true);
            handleActionItem(player, held);
            return;
        }
        if (!plugin.handItem.isHandItem(held)) return;
        event.setCancelled(true);
        handleHandItemRightClick(player, held);
    }

    /** UNO items must stay in the owner's own inventory: no chests, hoppers, frames, trades ... */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menus.Holder holder) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player) {
                int raw = event.getRawSlot();
                String action = raw >= 0 && raw < event.getView().getTopInventory().getSize()
                        ? holder.actions.get(raw) : null;
                if (action != null) {
                    Sched.player(plugin, player, () -> plugin.menus.handleClick(player, holder, raw));
                }
            }
            return;
        }
        if (event.getView().getType() == InventoryType.CRAFTING) return;
        if (!plugin.handItem.isUnoItem(event.getCursor()) && !plugin.handItem.isUnoItem(event.getCurrentItem())) return;
        event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player player) {
            player.sendActionBar(Ui.mm("<red>UNO 物品不能放进其它容器。</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menus.Holder) {
            event.setCancelled(true);
            return;
        }
        if (event.getView().getType() == InventoryType.CRAFTING) return;
        for (ItemStack it : event.getNewItems().values()) {
            if (plugin.handItem.isUnoItem(it)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** F (swap hands) would move the UNO items into the off hand, which is rendered in third person too. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer().getOpenInventory().getTopInventory().getHolder() instanceof Menus.Holder) {
            event.setCancelled(true);
            return;
        }
        if (plugin.handItem.isUnoItem(event.getMainHandItem()) || plugin.handItem.isUnoItem(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDropItem(PlayerDropItemEvent event) {
        ItemStack item = event.getItemDrop().getItemStack();
        if (!plugin.handItem.isUnoItem(item)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menus.Holder) return;
        if (validTable(player, item) == null) {
            discardStale(player);
            return;
        }
        player.sendActionBar(Ui.mm("<gray>UNO 物品不能丢弃。要离开牌局请用快捷栏里的「退出」物品。</gray>"));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(it -> plugin.handItem.isUnoItem(it) || plugin.handItem.isLegacyHandItem(it));
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        for (UnoTable table : plugin.tables.all()) {
            CardPlayer cp = table.playerOf(player.getUniqueId());
            if (cp == null || table.game == null) continue;
            if (cp.takeover || cp.isBot()) continue;
            // Mid-round disconnect: give the inventory back at once, then let AI play this hand.
            if (Sched.isFolia()) {
                Location c = table.center();
                if (c != null && !Bukkit.isOwnedByCurrentRegion(c)) {
                    // The inventory belongs to the player's thread, the table to its own region:
                    // restore right here, then hand the table-side takeover to that region.
                    if (plugin.backups.has(player.getUniqueId())) plugin.backups.restore(player);
                    Sched.region(plugin, c, () -> table.handleDisconnect(player, false));
                    continue;
                }
            }
            table.handleDisconnect(player);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (plugin.backups.has(player.getUniqueId())) {
            // A round was interrupted (server restart / plugin reload), or the player
            // comes back after the round ended while the AI was playing for them.
            plugin.backups.restore(player);
            player.sendMessage(Ui.mm("<gray>已恢复你进入牌局前备份的背包。</gray>"));
        }
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (plugin.handItem.isLegacyHandItem(it)) {
                player.getInventory().setItem(i, null);
                continue;
            }
            if (!plugin.handItem.isUnoItem(it)) continue;
            if (validTable(player, it) == null) player.getInventory().setItem(i, null);
        }
        for (UnoTable t : plugin.tables.all()) {
            CardPlayer cp = t.playerOf(player.getUniqueId());
            if (cp == null) continue;
            if (cp.takeover) {
                // The owner is back: take the seat back from the AI and enter the round again.
                cp.bot = null;
                cp.takeover = false;
                t.autoActAt = 0;
                plugin.backups.capture(player);
                player.getInventory().clear();
                plugin.tables.save();
                t.broadcastSeated(Ui.mm("<green>" + cp.name + " 重新上线，已恢复本人操作。</green>"));
                t.ensureHandItem(player);
            } else if (t.game != null) {
                t.ensureHandItem(player);
            }
        }
    }
}
