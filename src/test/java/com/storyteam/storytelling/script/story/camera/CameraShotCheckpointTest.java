package com.storyteam.storytelling.script.story.camera;

import com.storyteam.storytelling.script.performer.ScriptPerformer;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class CameraShotCheckpointTest {
   public static void main(String[] args) {
      var pending = flow(false);
      require(!pending.shot.isDone(), "an unstarted shot should still run");
      var started = flow(true);
      require(started.shot.isDone(), "an interrupted shot should not replay");
      started.shot.tick(); // A restored interrupted shot does not need a Forge player.
      started.shot.stop();
      started.shot.onScriptStop();
      var save = started.performer.serializeNBT().getCompound("activeAction");
      var state = save.getCompound("state");
      require(save.getInt("version") == 1 && save.getString("type").equals(
         "com.storyteam.storytelling.script.story.camera.CameraShotAction")
         && state.getAllKeys().equals(Set.of("started")) && state.contains("started", Tag.TAG_BYTE)
         && state.getBoolean("started"), "old camera checkpoint shape changed");
      started.shot.reset();
      require(!started.shot.isDone() && !started.shot.saveActionState().getBoolean("started"),
         "rewinding must allow the shot to be played again");
      System.out.println("Camera shot: legacy started checkpoint is skipped; reset allows replay");
   }

   private record Flow(ScriptPerformer performer, CameraShotAction shot) {}

   private static Flow flow(boolean started) {
      var performer = new ScriptPerformer(null);
      var shot = new CameraShotAction(performer, 0, 0, 0, 0, 0, 80);
      performer.addAction(shot);
      performer.onStart();
      var old = new CompoundTag();
      old.putString("stage", "start");
      old.putInt("actionIndex", 0);
      var active = new CompoundTag();
      active.putInt("version", 1);
      active.putString("type", "com.storyteam.storytelling.script.story.camera.CameraShotAction");
      var state = new CompoundTag();
      state.putBoolean("started", started);
      active.put("state", state);
      old.put("activeAction", active);
      performer.deserializeNBT(old);
      return new Flow(performer, shot);
   }

   private static void require(boolean condition, String reason) {
      if (!condition) throw new AssertionError(reason);
   }
}
