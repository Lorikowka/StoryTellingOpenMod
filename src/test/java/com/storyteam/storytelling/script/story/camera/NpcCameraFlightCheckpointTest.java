package com.storyteam.storytelling.script.story.camera;

import com.storyteam.storytelling.script.performer.ScriptPerformer;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class NpcCameraFlightCheckpointTest {
   private static final String LEGACY_TYPE =
      "com.storyteam.storytelling.script.story.camera.NpcCameraFlightAction";

   public static void main(String[] args) {
      for (boolean started : new boolean[]{false, true}) {
         var performer = new ScriptPerformer(null);
         var action = new NpcCameraFlightAction(performer, null, 120, 600, 1.8);
         performer.addAction(action);
         performer.onStart();
         performer.deserializeNBT(checkpoint(started));
         require(action.isDone() == started && !action.isHolding(), "wrong state after restoring camera flight");
         if (started) action.tick(); // A restarted flight must not access the old camera or the NPC.
         var active = performer.serializeNBT().getCompound("activeAction");
         var state = active.getCompound("state");
         require(active.getInt("version") == 1 && LEGACY_TYPE.equals(active.getString("type"))
            && state.getAllKeys().equals(Set.of("started")) && state.contains("started", Tag.TAG_BYTE)
            && state.getBoolean("started") == started, "legacy camera snapshot did not round-trip");
         action.stop();
         action.onScriptStop();
         action.reset();
         require(!action.isDone() && !action.saveActionState().getBoolean("started"), "reset did not allow replay");
      }
      System.out.println("NPC flight: pending and interrupted version-1 saves; safe repeated cleanup");
   }

   private static CompoundTag checkpoint(boolean started) {
      var state = new CompoundTag();
      state.putBoolean("started", started);
      var active = new CompoundTag();
      active.putInt("version", 1);
      active.putString("type", LEGACY_TYPE);
      active.put("state", state);
      var nbt = new CompoundTag();
      nbt.putString("stage", "start");
      nbt.putInt("actionIndex", 0);
      nbt.put("activeAction", active);
      return nbt;
   }

   private static void require(boolean condition, String reason) {
      if (!condition) throw new AssertionError(reason);
   }
}
