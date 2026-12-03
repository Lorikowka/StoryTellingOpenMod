package com.storyteam.storytelling.script.performer.action;

import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class DelayActionCheckpointTest {
   public static void main(String[] args) {
      // The version-1 Performer checkpoint records this fully qualified name.
      var delay = new DelayAction<>(null, () -> 20);
      require(delay.getClass().getName().equals("com.storyteam.storytelling.script.performer.action.DelayAction"),
         "legacy action identifier changed");
      var old = new CompoundTag();
      old.putInt("delay", 40);
      old.putInt("remaining", 1);
      delay.restoreActionState(old);
      require(delay.saveActionState().equals(old), "old checkpoint did not round-trip");

      delay.tick();
      require(!delay.isDone() && !delay.shouldContinue(), "zero must not release the next action");
      var atZero = delay.saveActionState();
      require(atZero.getAllKeys().equals(Set.of("delay", "remaining"))
         && atZero.contains("delay", Tag.TAG_INT) && atZero.contains("remaining", Tag.TAG_INT)
         && atZero.getInt("remaining") == 0, "legacy checkpoint shape changed");

      var restored = new DelayAction<>(null, () -> 20);
      restored.restoreActionState(atZero);
      require(!restored.isDone(), "restored zero must wait for one server tick");
      restored.tick();
      require(restored.isDone(), "last tick did not release the next action");
      restored.rewindToStage();
      require(restored.saveActionState().getInt("remaining") == 40, "rewind lost restored duration");
      restored.tick();
      restored.reset();
      require(restored.saveActionState().getInt("remaining") == 40, "reset lost restored duration");
      System.out.println("DelayAction: legacy NBT round-trip and exact final-tick boundary verified");
   }

   private static void require(boolean condition, String reason) {
      if (!condition) throw new AssertionError(reason);
   }
}
