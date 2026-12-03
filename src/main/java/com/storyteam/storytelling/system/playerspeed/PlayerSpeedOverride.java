package com.storyteam.storytelling.system.playerspeed;

/** Side-neutral holder: server player ticks must not load the client keybind class. */
public final class PlayerSpeedOverride {
   private static final float NPC_WALKING_SPEED = 0.044F;
   private static volatile Float speed;

   public static Float current() { return speed; }

   public static void toggle() { speed = speed == null ? NPC_WALKING_SPEED : null; }

   private PlayerSpeedOverride() { }
}
