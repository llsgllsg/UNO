package cn.llsgllsg.uno.plugin.game;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A simplified, codec-free equivalent of the UNO shard records
 * (PlayShard, DrawShard, PassShard, SkipShard, ReverseShard, HandSwapShard,
 * HandRotateShard, GameWonShard, SystemShard, RejectionShard, UnoShoutShard,
 * UnoShoutPenaltyShard, UnoDoubtShard).
 */
public final class Shard {

    public enum Kind {
        PLAY, DRAW, PASS, SKIP, REVERSE, HAND_SWAP, HAND_ROTATE, GAME_WON, SYSTEM, REJECTION,
        UNO_SHOUT, UNO_SHOUT_PENALTY, UNO_DOUBT
    }

    public enum Lifecycle {
        STATE, REJECTION, OUT_OF_BAND
    }

    public final Kind kind;
    public final UUID a;
    public final UUID b;
    public final Card card;
    public final boolean flag;
    public final int number;
    public final Map<UUID, Integer> sizes;
    public final String text;

    private Shard(Kind kind, UUID a, UUID b, Card card, boolean flag, int number,
                  Map<UUID, Integer> sizes, String text) {
        this.kind = kind;
        this.a = a;
        this.b = b;
        this.card = card;
        this.flag = flag;
        this.number = number;
        this.sizes = sizes;
        this.text = text;
    }

    public static Shard play(UUID subject, Card topCard, boolean isCut) {
        return new Shard(Kind.PLAY, subject, null, topCard, isCut, 0, null, null);
    }

    public static Shard draw(UUID subject, int drawCount) {
        return new Shard(Kind.DRAW, subject, null, null, false, drawCount, null, null);
    }

    public static Shard pass(UUID subject, boolean afterDraw) {
        return new Shard(Kind.PASS, subject, null, null, afterDraw, 0, null, null);
    }

    public static Shard skip(UUID skippedPlayer) {
        return new Shard(Kind.SKIP, skippedPlayer, null, null, false, 0, null, null);
    }

    public static Shard reverse(boolean isAntiClockwise) {
        return new Shard(Kind.REVERSE, null, null, null, isAntiClockwise, 0, null, null);
    }

    public static Shard handSwap(UUID source, UUID target) {
        return new Shard(Kind.HAND_SWAP, source, target, null, false, 0, null, null);
    }

    public static Shard handRotate(boolean isAntiClockwise) {
        return new Shard(Kind.HAND_ROTATE, null, null, null, isAntiClockwise, 0, null, null);
    }

    public static Shard gameWon(UUID winner, Map<UUID, Integer> otherHandSizes) {
        return new Shard(Kind.GAME_WON, winner, null, null, false, 0,
                new LinkedHashMap<>(otherHandSizes), null);
    }

    public static Shard system(String message) {
        return new Shard(Kind.SYSTEM, null, null, null, false, 0, null, message);
    }

    public static Shard rejection(String message) {
        return new Shard(Kind.REJECTION, null, null, null, false, 0, null, message);
    }

    public static Shard unoShout(UUID subject) {
        return new Shard(Kind.UNO_SHOUT, subject, null, null, false, 0, null, null);
    }

    public static Shard unoShoutPenalty(UUID subject, int drawCount) {
        return new Shard(Kind.UNO_SHOUT_PENALTY, subject, null, null, false, drawCount, null, null);
    }

    public static Shard unoDoubt(UUID source, UUID target, int drawCount) {
        return new Shard(Kind.UNO_DOUBT, source, target, null, false, drawCount, null, null);
    }

    public Lifecycle lifecycle() {
        return switch (kind) {
            case REJECTION -> Lifecycle.REJECTION;
            case UNO_SHOUT, UNO_SHOUT_PENALTY, UNO_DOUBT -> Lifecycle.OUT_OF_BAND;
            default -> Lifecycle.STATE;
        };
    }

    public boolean isNoteworthy() {
        return switch (kind) {
            case SYSTEM, HAND_SWAP, HAND_ROTATE -> true;
            case DRAW -> number > 1;
            case PASS -> false;
            default -> false;
        };
    }

    @Override
    public String toString() {
        return "Shard{" + kind + ", a=" + a + ", b=" + b + ", card=" + card + ", flag=" + flag
                + ", number=" + number + ", text=" + text + "}";
    }
}
