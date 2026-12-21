package cn.llsgllsg.uno.plugin.game;

/**
 * Port of the UNO {@code TableRuleConfig} record.
 */
public record TableRuleConfig(
        boolean stackingEnabled,
        boolean jumpInEnabled,
        boolean sevenRuleEnabled,
        boolean zeroRuleEnabled,
        boolean drawUntilMatch,
        boolean forcePlay,
        boolean wildDrawFourFreeUse
) {
    /** 「摸到能出为止」默认开启：没有可出的牌时一直摸，直到摸到能出的牌。 */
    public static final TableRuleConfig DEFAULT =
            new TableRuleConfig(true, true, false, false, true, false, false);

    /** Rule keys in display order (index 0..6). */
    public static final String[] KEYS = {
            "stacking", "jump_in", "seven", "zero", "draw_until_match", "force_play", "wild_draw_four_free"
    };

    /** Chinese labels for the rules menu. */
    public static final String[] LABELS = {
            "叠加抽牌：可用 +2 / +4 继续叠加",
            "抢出：同牌抢先打出（不按顺序）",
            "7-换牌：打出 7 后与一名玩家交换手牌",
            "0-轮转：打出 0 后所有玩家轮转手牌",
            "摸到能出为止（摸牌直到摸到可出的牌）",
            "抽牌后必须出牌（如果刚摸到的牌可出）",
            "转色 +4 自由使用（不受「无其他可出牌」限制）"
    };

    public static final String[] SHORT_LABELS = {
            "叠加抽牌", "抢出", "7-换牌", "0-轮转", "摸到能出为止", "抽牌后必出", "转色+4自由使用"
    };

    public boolean get(int index) {
        return switch (index) {
            case 0 -> stackingEnabled;
            case 1 -> jumpInEnabled;
            case 2 -> sevenRuleEnabled;
            case 3 -> zeroRuleEnabled;
            case 4 -> drawUntilMatch;
            case 5 -> forcePlay;
            case 6 -> wildDrawFourFreeUse;
            default -> throw new IndexOutOfBoundsException("rule index " + index);
        };
    }

    public TableRuleConfig withToggle(int index) {
        return new TableRuleConfig(
                index == 0 ? !stackingEnabled : stackingEnabled,
                index == 1 ? !jumpInEnabled : jumpInEnabled,
                index == 2 ? !sevenRuleEnabled : sevenRuleEnabled,
                index == 3 ? !zeroRuleEnabled : zeroRuleEnabled,
                index == 4 ? !drawUntilMatch : drawUntilMatch,
                index == 5 ? !forcePlay : forcePlay,
                index == 6 ? !wildDrawFourFreeUse : wildDrawFourFreeUse
        );
    }

    public int toMask() {
        int m = 0;
        for (int i = 0; i < 7; i++) if (get(i)) m |= (1 << i);
        return m;
    }

    public static TableRuleConfig fromMask(int mask) {
        return new TableRuleConfig(
                (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0,
                (mask & 16) != 0, (mask & 32) != 0, (mask & 64) != 0
        );
    }
}
