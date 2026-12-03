package com.storyteam.storytelling.script.performer.action;

import com.storyteam.storytelling.api.events.EventType;
import com.storyteam.storytelling.script.performer.ScriptPerformer;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class F8PressActionCheckpointTest {
   private static final String LEGACY_TYPE =
      "com.storyteam.storytelling.script.performer.action.F8PressAction";

   public static void main(String[] args) {
      var pending = flow();
      pending.performer.deserializeNBT(checkpoint(false));
      require(!pending.first.isDone(), "an old pending wait advanced on load");
      pending.performer.handleEvent(EventType.CHAT_MESSAGE_SENT, "F8");
      pending.performer.handleEvent(EventType.F9_PRESS, null);
      require(!pending.first.isDone(), "an unrelated event released F8");
      pending.performer.handleEvent(EventType.F8_PRESS, null);
      require(pending.first.isDone() && !pending.second.isDone(), "one event reached two sequential F8 waits");

      var saved = pending.performer.serializeNBT();
      var active = saved.getCompound("activeAction");
      var state = active.getCompound("state");
      require(saved.getInt("actionIndex") == 0 && active.getInt("version") == 1
         && LEGACY_TYPE.equals(active.getString("type")) && state.getAllKeys().equals(Set.of("done"))
         && state.contains("done", Tag.TAG_BYTE) && state.getBoolean("done"), "legacy NBT changed");

      var pressed = flow();
      pressed.performer.deserializeNBT(checkpoint(true));
      require(pressed.first.isDone() && !pressed.second.isDone(), "old accepted F8 was lost or replayed");
      pressed.first.tick(); // A restored accepted press does not need another prompt or event.
      pressed.first.rewindToStage();
      require(!pressed.first.isDone(), "rewind kept a previous press");
      System.out.println("F8: pending and accepted version-1 checkpoints; one event reaches one sequential wait");
   }

   private record Flow(ScriptPerformer performer, F8PressAction first, F8PressAction second) {}

   private static Flow flow() {
      var performer = new ScriptPerformer(null);
      var first = new F8PressAction(performer);
      var second = new F8PressAction(performer);
      performer.addAction(first);
      performer.addAction(second);
      performer.onStart();
      require(!first.isDone() && !second.isDone(), "a fresh F8 wait started complete");
      return new Flow(performer, first, second);
   }

   private static CompoundTag checkpoint(boolean done) {
      var state = new CompoundTag();
      state.putBoolean("done", done);
      var action = new CompoundTag();
      action.putInt("version", 1);
      action.putString("type", LEGACY_TYPE);
      action.put("state", state);
      var performer = new CompoundTag();
      performer.putString("stage", "start");
      performer.putInt("actionIndex", 0);
      performer.put("activeAction", action);
      return performer;
   }

   private static void require(boolean condition, String reason) {
      if (!condition) throw new AssertionError(reason);
   }
}
