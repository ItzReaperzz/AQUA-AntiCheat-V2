package com.aquamc.aquaguard;

/** Active potion amplifiers (-1 = effect absent). Movement allowances use these. */
public record EffectState(int speed, int jumpBoost, int levitation, int slowFalling) {
    public static final EffectState NONE = new EffectState(-1, -1, -1, -1);

    public boolean hasSpeed() { return speed >= 0; }
    public boolean hasJumpBoost() { return jumpBoost >= 0; }
    public boolean hasLevitation() { return levitation >= 0; }
    public boolean hasSlowFalling() { return slowFalling >= 0; }
}
