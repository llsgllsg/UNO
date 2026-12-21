package cn.llsgllsg.uno.plugin.game;

import java.util.UUID;

/**
 * Simplified equivalents of the UNO effect events:
 * SoundEffectEvent, PlayerGlowEffectEvent, PlayerFireworkEffectEvent,
 * GrantRewardEffectEvent and PlayerParticleEffectEvent.
 */
public final class Effect {

    public enum Kind { SOUND, GLOW, FIREWORK, REWARD, PARTICLE }

    public final Kind kind;
    public final int delayMs;
    public final String soundId;
    public final UUID target;
    public final int durationTicks;
    public final int count;

    private Effect(Kind kind, int delayMs, String soundId, UUID target, int durationTicks, int count) {
        this.kind = kind;
        this.delayMs = delayMs;
        this.soundId = soundId;
        this.target = target;
        this.durationTicks = durationTicks;
        this.count = count;
    }

    public static Effect sound(String soundId, int delayMs, UUID target) {
        return new Effect(Kind.SOUND, delayMs, soundId, target, 0, 0);
    }

    public static Effect glow(UUID target, int durationTicks) {
        return new Effect(Kind.GLOW, 0, null, target, durationTicks, 0);
    }

    public static Effect firework(int delayMs, UUID target) {
        return new Effect(Kind.FIREWORK, delayMs, null, target, 0, 0);
    }

    public static Effect reward(UUID target) {
        return new Effect(Kind.REWARD, 0, null, target, 0, 0);
    }

    public static Effect particle(UUID target, int delayMs, int count) {
        return new Effect(Kind.PARTICLE, delayMs, null, target, 0, count);
    }
}
