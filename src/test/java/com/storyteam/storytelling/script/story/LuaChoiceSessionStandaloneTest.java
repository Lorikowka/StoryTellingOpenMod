package com.storyteam.storytelling.script.story;

import java.util.UUID;

/** Exercises the lifecycle without a client, packets, or a world. */
public final class LuaChoiceSessionStandaloneTest {
   public static void main(String[] args) {
      LuaChoiceSession display = new LuaChoiceSession();
      UUID first = display.open();
      check(display.matches(first), "open display matches");
      check(first.equals(display.close()), "close returns the display being closed");
      check(!display.matches(first), "closed display does not match");
      check(display.close() == null, "close is idempotent");

      UUID second = display.open();
      check(display.matches(second) && !display.matches(first), "new display has a fresh identity");

      LuaChoiceSession restored = new LuaChoiceSession();
      check(!restored.matches(second), "restored action begins without an active display");
      UUID reopened = restored.open();
      check(restored.matches(reopened) && !restored.matches(second), "reopened action has a fresh identity");
   }

   private static void check(boolean ok, String explanation) {
      if (!ok) throw new AssertionError(explanation);
   }
}
