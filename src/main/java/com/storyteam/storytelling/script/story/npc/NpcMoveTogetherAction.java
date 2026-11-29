package com.storyteam.storytelling.script.story.npc;

import com.storyteam.storytelling.api.events.EventType;
import com.storyteam.storytelling.script.performer.ScriptPerformer;
import com.storyteam.storytelling.script.performer.action.ActionCheckpoint;
import com.storyteam.storytelling.script.performer.action.ScriptPerformerAction;
import com.storyteam.storytelling.script.performer.action.behaviour.EntityPathfinderAction;
import com.storyteam.storytelling.script.story.characters.Character;
import com.storyteam.storytelling.util.world.Location;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;

/** Runs two ordinary path actions during the same server ticks and waits for both. */
public final class NpcMoveTogetherAction extends ScriptPerformerAction implements ActionCheckpoint {
   private final EntityPathfinderAction<Mob> first;
   private final EntityPathfinderAction<Mob> second;

   public NpcMoveTogetherAction(ScriptPerformer performer, Character<Mob> firstCharacter, Location firstTarget,
      double firstSpeed, Character<Mob> secondCharacter, Location secondTarget, double secondSpeed) {
      super(performer);
      first = new EntityPathfinderAction<>(performer, firstCharacter, firstSpeed, () -> List.of(firstTarget));
      second = new EntityPathfinderAction<>(performer, secondCharacter, secondSpeed, () -> List.of(secondTarget));
   }

   @Override public void tick() {
      if (!first.isDone()) first.tick();
      if (!second.isDone()) second.tick();
   }

   @Override public boolean isDone() {
      return first.isDone() && second.isDone();
   }

   @Override public <T> void handleEvent(EventType<T> type, T event) {
      first.handleEvent(type, event);
      second.handleEvent(type, event);
   }

   @Override public void reset() {
      first.reset();
      second.reset();
   }

   @Override public void stop() {
      first.stop();
      second.stop();
   }

   @Override public void onScriptStop() { stop(); }

   @Override public void fastForwardToStage() {
      first.fastForwardToStage();
      second.fastForwardToStage();
   }

   @Override public CompoundTag saveActionState() {
      CompoundTag state = new CompoundTag();
      state.put("first", first.saveActionState());
      state.put("second", second.saveActionState());
      return state;
   }

   @Override public void restoreActionState(CompoundTag state) {
      if (state.contains("first")) first.restoreActionState(state.getCompound("first"));
      if (state.contains("second")) second.restoreActionState(state.getCompound("second"));
   }
}
