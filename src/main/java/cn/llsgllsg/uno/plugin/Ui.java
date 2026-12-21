package cn.llsgllsg.uno.plugin;

import cn.llsgllsg.uno.plugin.game.Card;
import cn.llsgllsg.uno.plugin.game.Shard;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Map;
import java.util.UUID;

/**
 * Text helpers: all player-facing strings are Chinese and rendered with MiniMessage.
 */
public final class Ui {

    public static final MiniMessage MM = MiniMessage.miniMessage();

    private Ui() {
    }

    public static Component mm(String miniMessage) {
        return MM.deserialize(miniMessage);
    }

    public static Component colored(String text, String hex) {
        return mm("<color:" + hex + ">" + text + "</color>");
    }

    /** Describes one shard as a MiniMessage string. */
    public static String describeShard(Shard s, UnoTable table) {
        String actor = table.nameOf(s.a);
        String other = table.nameOf(s.b);
        switch (s.kind) {
            case PLAY -> {
                Card card = s.card;
                String hex = card.displaySuit().hex();
                String cardTag = "<color:" + hex + "><bold>" + card.displayName() + "</bold></color>";
                if (s.flag) return "<gold>⚡ " + actor + " 抢出了</gold> " + cardTag;
                return "<aqua>" + actor + "</aqua> 打出了 " + cardTag;
            }
            case DRAW -> {
                return "<white>" + actor + "</white> 抽了 <yellow>" + s.number + "</yellow> 张牌";
            }
            case PASS -> {
                return "<white>" + actor + "</white> <gray>过牌</gray>";
            }
            case SKIP -> {
                return "<gold>⏭ 跳过了 <white>" + actor + "</white></gold>";
            }
            case REVERSE -> {
                return "<gold>🔄 出牌方向反转为" + (s.flag ? "逆时针" : "顺时针") + "</gold>";
            }
            case HAND_SWAP -> {
                return "<gold>🔁 " + actor + " 与 " + other + " 交换了手牌！</gold>";
            }
            case HAND_ROTATE -> {
                return "<gold>🔁 所有玩家朝" + (s.flag ? "逆时针" : "顺时针") + "轮转手牌</gold>";
            }
            case GAME_WON -> {
                StringBuilder sb = new StringBuilder();
                sb.append("<gold><bold>🏆 ").append(actor).append(" 胜利！</bold></gold>");
                if (s.sizes != null) {
                    for (Map.Entry<UUID, Integer> e : s.sizes.entrySet()) {
                        sb.append("\n  <gray>·</gray> <white>").append(table.nameOf(e.getKey()))
                                .append("</white> <gray>剩</gray> <yellow>").append(e.getValue())
                                .append("</yellow> <gray>张</gray>");
                    }
                }
                return sb.toString();
            }
            case SYSTEM -> {
                return "<white>" + s.text + "</white>";
            }
            case REJECTION -> {
                return "<red>" + s.text + "</red>";
            }
            case UNO_SHOUT -> {
                return "<bold><red>📣 " + actor + "：UNO！</red></bold>";
            }
            case UNO_SHOUT_PENALTY -> {
                return "<red>📣 " + actor + " 喊 UNO 时手牌多于 1 张，罚抽 " + s.number + " 张！</red>";
            }
            case UNO_DOUBT -> {
                return "<gold>👀 " + actor + " 怀疑 " + other + " 没喊 UNO —— 质疑成功！" + other + " 罚抽 "
                        + s.number + " 张。</gold>";
            }
            default -> {
                return "<gray>" + s.kind + "</gray>";
            }
        }
    }

    public static String itemName(ItemStack item) {
        if (item == null || item.getType().isAir()) return "无";
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            Component dn = meta.displayName();
            if (dn != null) {
                return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(dn);
            }
        }
        return item.getType().name();
    }

    public static String shortId(UUID uuid) {
        return uuid == null ? "????" : uuid.toString().substring(0, 4);
    }
}
