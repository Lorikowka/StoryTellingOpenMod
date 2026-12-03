package com.storyteam.storytelling.script.performer.action;

import com.storyteam.storytelling.api.events.EventType;
import com.storyteam.storytelling.script.performer.ScriptPerformer;
import com.storyteam.storytelling.script.performer.builder.ScriptPerformerBuilder;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class ChatWaitCheckpointTest {
   private static final String LEGACY_TYPE =
      "com.storyteam.storytelling.script.performer.action.ChatMessageAction";

   public static void main(String[] args) {
      var pending = flow();
      pending.performer.deserializeNBT(checkpoint(false, 0));
      pending.performer.handleEvent(EventType.F8_PRESS, null);
      pending.chat("Готов");
      require(!pending.action.isDone(), "an unrelated event or partial keyword advanced the step");
      pending.chat("Да, уже ГОТОВО!");
      require(state(pending).getInt("remainingDelay") == 10, "case-insensitive substring did not match");
      require(!pending.action.isDone() && !pending.action.isDone(), "matching message skipped the delay");
      pending.chat("нет");
      require(state(pending).getInt("remainingDelay") == 8, "wrong answer reset the delay");
      pending.chat("готово");
      require(state(pending).getInt("remainingDelay") == 10, "matching again did not restart the delay");

      var restored = flow();
      restored.performer.deserializeNBT(checkpoint(true, 3));
      var saved = restored.performer.serializeNBT();
      var active = saved.getCompound("activeAction");
      var state = active.getCompound("state");
      require(saved.getInt("actionIndex") == 0 && active.getInt("version") == 1
         && LEGACY_TYPE.equals(active.getString("type")) && state.getAllKeys().equals(Set.of("matched", "remainingDelay"))
         && state.contains("matched", Tag.TAG_BYTE) && state.getBoolean("matched")
         && state.contains("remainingDelay", Tag.TAG_INT) && state.getInt("remainingDelay") == 3,
         "old accepted checkpoint did not round-trip");
      for (int i = 0; i < 3; i++) require(!restored.action.isDone(), "restored wait finished too early");
      require(restored.action.isDone(), "restored match required a new answer or waited too long");
      restored.action.rewindToStage();
      require(!restored.action.isDone() && state(restored).getInt("remainingDelay") == 0, "rewind kept old chat input");
      System.out.println("Chat wait: filter, repeated matches, and pending/accepted version-1 saves verified");
   }

   private record Flow(ScriptPerformer performer, ChatMessageAction action) {
      void chat(String text) { performer.handleEvent(EventType.CHAT_MESSAGE_SENT, text); }
   }

   private static Flow flow() {
      var builder = new ScriptPerformerBuilder(null);
      builder.thenWaitChatMessage("готово");
      var action = (ChatMessageAction) builder.getLastAction();
      var performer = builder.build();
      performer.onStart();
      return new Flow(performer, action);
   }

   private static CompoundTag state(Flow flow) {
      return flow.performer.serializeNBT().getCompound("activeAction").getCompound("state");
   }

   private static CompoundTag checkpoint(boolean matched, int remaining) {
      var state = new CompoundTag();
      state.putBoolean("matched", matched);
      state.putInt("remainingDelay", remaining);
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
