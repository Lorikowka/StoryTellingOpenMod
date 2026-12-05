package com.storyteam.storytelling.script.story;

import com.storyteam.storytelling.script.story.LuaStoryPlan.NpcSpec;
import com.storyteam.storytelling.script.story.LuaStoryPlan.Step;
import com.storyteam.storytelling.script.story.LuaStoryPlan.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/** Proves that the game adapter cannot mutate a compiled plan and compatibility survives extraction. */
public final class LuaStoryPlanStandaloneTest {
   public static void main(String[] args) throws Exception {
      var input = new String[] {"old"};
      var action = new Step(Type.PLAY_SOUND, 0, "test:sound", null, input);
      var main = new ArrayList<>(List.of(action));
      var parts = new LinkedHashMap<String, List<Step>>();
      parts.put("main", main);
      parts.put("setup", List.of(new Step(Type.WAIT_F8, 0, "")));
      parts.put("safe", List.of(new Step(Type.WAIT_TICKS, 1, "")));
      parts.put("empty", List.of());
      parts.put("unsafe", List.of(new Step(Type.CHOICE, 0, "")));
      var npcs = new LinkedHashMap<String, NpcSpec>();
      npcs.put("guide", new NpcSpec("minecraft:villager", "Guide", null, .6F, 1.8F));
      var plan = new LuaStoryPlan(1, parts, npcs);

      String before = LuaCheckpoint.fingerprint(plan);
      input[0] = "external";
      action.arguments()[0] = "read";
      main.clear();
      parts.clear();
      npcs.clear();
      require(plan.requirePart("main").size() == 1 && action.argument(0).equals("old"), "step changed");
      require(before.equals(LuaCheckpoint.fingerprint(plan)), "external write changed a fingerprint");
      require(plan.npcs().containsKey("guide"), "NPC map changed");
      expectFrozen(() -> plan.parts().clear());
      expectFrozen(() -> plan.requirePart("main").clear());
      expectFrozen(() -> plan.npcs().clear());
      expectFrozen(() -> plan.npcs().entrySet().iterator().next().setValue(null));
      require(plan.hasPart("setup") && !plan.hasPart("missing"), "part lookup");
      require(plan.isParallelSafePart("safe"), "valid wait rejected");
      for (String part : List.of("main", "setup", "empty", "unsafe", "missing")) {
         require(!plan.isParallelSafePart(part), "unsafe parallel part: " + part);
      }

      var root = Path.of(args[0]);
      int checked = 0;
      try (var stream = Objects.requireNonNull(LuaStoryPlanStandaloneTest.class
         .getResourceAsStream("/checkpoints/beta3-plan-fingerprints.txt"))) {
         for (String entry : new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
            String[] pair = entry.split(" ", 2);
            var file = pair[0].equals("900280.lua")
               ? root.resolve("examples/starter-story-pack/tellingengine/scripts/packs/first_chapter/" + pair[0])
               : root.resolve("examples/story_scripts/" + pair[0]);
            var compiled = LuaStoryCompiler.compile(Files.readString(file), pair[0], file.getParent(),
               unused -> true, "tellingengine:script_npc");
            require(pair[1].equals(LuaCheckpoint.fingerprint(compiled)), "beta.3 hash changed for " + pair[0]);
            checked++;
         }
      }
      require(checked == 12, "fixture set incomplete");
      System.out.println("Immutable Lua plan; 12 unchanged beta.3 scenario fingerprints.");
   }

   private static void expectFrozen(Runnable change) {
      try {
         change.run();
      } catch (UnsupportedOperationException expected) {
         return;
      }
      throw new AssertionError("Mutable part or NPC map");
   }

   private static void require(boolean passed, String label) {
      if (!passed) throw new AssertionError(label);
   }
}
