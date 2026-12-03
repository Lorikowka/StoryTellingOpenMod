package com.storyteam.storytelling.script.story;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LuaParallelBranchesStandaloneTest {
   public static void main(String[] args) {
      var live = new LuaParallelBranches();
      var running = new LinkedHashMap<String, Integer>();
      try {
         live.start("failed", () -> { throw new IllegalStateException("failed to start"); });
         throw new AssertionError("Failed branch startup succeeded");
      } catch (IllegalStateException expected) {
         if (live.hasStarted()) throw new AssertionError("Failed startup polluted the checkpoint");
      }
      live.start("press_key", () -> running.put("press_key", 2));
      live.start("say_ready", () -> running.put("say_ready", 1));
      running.remove("say_ready");
      var saved = live.snapshot(running::get);
      var expected = List.of(
         new LuaParallelBranches.Saved<>("press_key", LuaParallelBranches.Status.RUNNING, 2),
         new LuaParallelBranches.Saved<>("say_ready", LuaParallelBranches.Status.DONE, null));
      if (!expected.equals(saved)) throw new AssertionError("Lost branch order, state or checkpoint");

      var restored = new LuaParallelBranches();
      running.clear();
      for (var branch : saved) restored.restore(branch, running::put);
      if (!Map.of("press_key", 2).equals(running)) throw new AssertionError("Restored completed branch or lost live branch");
      restored.requireStarted("say_ready");
      if (!saved.equals(restored.snapshot(running::get))) throw new AssertionError("Round trip altered branch states");
      try {
         restored.restore(saved.get(1), running::put);
         throw new AssertionError("Duplicate restored branch accepted");
      } catch (IllegalStateException rejected) {
         if (!rejected.getMessage().contains("Duplicate")) throw rejected;
      }
      try {
         restored.restore(new LuaParallelBranches.Saved<>("broken", LuaParallelBranches.Status.RUNNING, null), running::put);
         throw new AssertionError("Running branch without a checkpoint was restored");
      } catch (IllegalStateException rejected) {
         if (!rejected.getMessage().contains("Invalid saved")) throw rejected;
      }
   }

   private LuaParallelBranchesStandaloneTest() { }
}
