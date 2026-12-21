package cn.llsgllsg.uno.plugin.game;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of the UNO {@code ActionReport}: the result of a game action, made of
 * state/rejection/out-of-band shards and delayed effect events.
 */
public class ActionReport {

    public final List<Shard> shards = new ArrayList<>();
    public final List<Effect> effects = new ArrayList<>();
    public boolean shouldDestroyGame = false;

    public static ActionReport builder() {
        return new ActionReport();
    }

    /** The UNO {@code ActionReport.NO_GAME} constant. */
    public static ActionReport noGame() {
        return builder().reject("这里还没有开始游戏。");
    }

    public ActionReport shard(Shard shard) {
        shards.add(shard);
        return this;
    }

    public ActionReport effect(Effect effect) {
        effects.add(effect);
        return this;
    }

    public ActionReport reject(String message) {
        shards.add(Shard.rejection(message));
        return this;
    }

    public ActionReport panic(String message) {
        shards.add(Shard.system(message));
        shouldDestroyGame = true;
        return this;
    }

    public boolean isFail() {
        for (Shard s : shards) {
            if (s.lifecycle() == Shard.Lifecycle.REJECTION) return true;
        }
        return false;
    }

    public ActionReport sound(String id, int delayMs) {
        return effect(Effect.sound(id, delayMs, null));
    }

    public ActionReport sound(String id, int delayMs, CardPlayer target) {
        return effect(Effect.sound(id, delayMs, target == null ? null : target.uuid));
    }

    public ActionReport combineWith(ActionReport other) {
        if (other == null) return this;
        shards.addAll(other.shards);
        effects.addAll(other.effects);
        shouldDestroyGame |= other.shouldDestroyGame;
        return this;
    }
}
