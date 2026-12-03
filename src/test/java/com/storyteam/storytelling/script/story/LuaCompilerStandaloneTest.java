package com.storyteam.storytelling.script.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/** Deliberately runnable with Java 17 and LuaJ only. */
public final class LuaCompilerStandaloneTest {
   public static void main(String[] args) throws Exception {
      final String script = """
         story(8001)
         local guide = npc{key="guide", name="Guide", model="guide.gltf"}
         part("main")
         guide:spawn(0, 1, 2)
         quest_create("intro", "Intro", "Find the guide.")
         wait_f8()
         """;
      List<String> seen = new ArrayList<>();
      Predicate<String> register = id -> { seen.add(id); return true; };
      var result = LuaStoryCompiler.compile(script, "8001.lua", null, register, "example:local_npc");
      require(result.id() == 8001, "The parsed story ID is wrong");
      require(result.npcs().get("guide").type().equals("example:local_npc"), "NPC type must come from the host");
      require(seen.contains("example:local_npc") && seen.contains("minecraft:overworld"), "Resource checks bypassed the host");
      var calls = result.parts().get("main");
      require(calls.size() == 3 && calls.get(1).operation() == QuestOperation.ENSURE_QUEST,
         "Quest action did not make it into the plan");
      try {
         LuaStoryCompiler.validate(script, "rejected.lua", id -> false, "example:local_npc");
         throw new AssertionError("Disallowed resource ID was not rejected");
      } catch (IllegalArgumentException expected) {
         require(expected.getMessage().contains("rejected.lua"), "Compiler must retain the diagnostic filename");
      }
      checkSpeakerColors();
      Path modules = Files.createTempDirectory("tellingengine-lua-compiler-");
      Path helper = modules.resolve("helper.lua");
      Path second = modules.resolve("second.lua");
      try {
         Files.writeString(helper, "return 8002\n");
         var fromModule = LuaStoryCompiler.compile("story(require('helper'))\npart('main')\nwait_f8()",
            "8002.lua", modules, register, "example:local_npc");
         require(fromModule.id() == 8002, "Author module was not compiled");
         checkBudgets(modules, helper, second);
      } finally {
         Files.deleteIfExists(second);
         Files.deleteIfExists(helper);
         Files.delete(modules);
      }
   }

   private static void checkBudgets(Path modules, Path helper, Path second) throws Exception {
      final String script = "story(8004)\npart('main')\nwait_f8()\n";
      final String work = "local sum = 0; for i = 1, 40 do sum = sum + i end; ";
      final String module = work + "return sum";
      Files.writeString(helper, module);
      Files.writeString(second, module);
      // The exact same finite workload fits alone and exceeds the same cap when repeated
      // in the parent and a loaded module, so require cannot reset the counter.
      compileWithBudget(work + script, modules, budget(125, 1024));
      compileWithBudget("require('helper'); " + script, modules, budget(125, 1024));
      expectLimit(work + "require('helper'); " + script, modules, budget(125, 1024),
         "instruction budget exceeded", "helper.lua");
      expectLimit("require('helper'); require('second'); " + script, modules, budget(1000, module.length() + 1),
         "total module source budget exceeded", "second");
      compileWithBudget("require('helper'); require('helper'); " + script,
         modules, budget(1000, module.length()));
      expectLimit("pcall(function() " + work + "end); " + script, modules, budget(50, 1024),
         "instruction budget exceeded", "budget.lua");

      String count = "local function count(n) if n == 0 then return 0 end; return 1 + count(n - 1) end; ";
      compileWithBudget(count + "assert(count(6) == 6); " + script, modules, budget(1000, 1024));
      expectLimit(count + "count(105); " + script, modules, budget(10000, 1024),
         "call depth limit exceeded", "budget.lua");

      AtomicLong clock = new AtomicLong();
      var deterministicDeadline = new LuaStoryCompiler.Budget(1024, 3, 1024, clock::getAndIncrement);
      expectLimit(script, modules, deterministicDeadline, "time budget exceeded", "budget.lua");
      expectLimit("--" + "é".repeat(600_000) + "\n" + script, modules, budget(1000, 1024),
         "source exceeds 1 MiB", "budget.lua");

      var clean = compileWithBudget("assert(debug == nil); " + script, modules, budget(1000, 1024));
      require(clean.parts().get("main").size() == 1, "A failed compilation contaminated the next plan");
   }

   private static LuaStoryCompiler.Budget budget(int instructions, int moduleBytes) {
      return new LuaStoryCompiler.Budget(instructions, 1000, moduleBytes, () -> 0L);
   }

   private static LuaStoryCompiler.Definition compileWithBudget(String source, Path modules, LuaStoryCompiler.Budget budget) {
      return LuaStoryCompiler.compile(source, "budget.lua", modules, id -> true, "example:local_npc", budget);
   }

   private static void expectLimit(String source, Path modules, LuaStoryCompiler.Budget budget,
                                   String diagnostic, String sourceName) {
      try {
         compileWithBudget(source, modules, budget);
         throw new AssertionError("Expected compilation to reject " + diagnostic);
      } catch (IllegalArgumentException ex) {
         require(ex.getMessage().contains(diagnostic) && ex.getMessage().contains(sourceName),
            "Wrong diagnostic: " + ex.getMessage());
      }
   }

   private static void checkSpeakerColors() {
      String script = """
         story(8003)
         local guide = npc{key="guide", name="Guide", model="guide.gltf", name_color="#a8c9ff"}
         local helper = npc_instance({type="minecraft:villager", name="Helper", name_color="#F7B75D"}, "helper")
         local villager = npc{key="villager", name="Villager", type="minecraft:villager"}
         part("main")
         guide:speaker(1)
         speaker_npc(2, "helper")
         villager:speaker(3)
         speaker(4, "Narrator", "#cdb7f7")
         speaker(5, "Plain")
         speech(1, "The body stays plain.")
         """;
      var result = LuaStoryCompiler.compile(script, "8003.lua", null, id -> true, "example:local_npc");
      var calls = result.parts().get("main");
      require(calls.get(0).speakerNameColor() == 0xA8C9FF
         && "glb:models/guide.gltf".equals(calls.get(0).arguments()[0]), "NPC portrait/color was not compiled");
      require(calls.get(1).speakerNameColor() == 0xF7B75D, "Npc instance lost its template color");
      require(calls.get(2).speakerNameColor() == null && calls.get(2).arguments().length == 1,
         "Uncolored NPC checkpoint arguments changed");
      require(calls.get(3).speakerNameColor() == 0xCDB7F7, "Speaker color was not compiled");
      require(calls.get(4).speakerNameColor() == null && calls.get(4).arguments() == null,
         "Uncolored speaker checkpoint arguments changed");
      require(calls.get(5).speakerNameColor() == null && "The body stays plain.".equals(calls.get(5).text()),
         "Name styling affected the speech body");
      String fingerprint = LuaCheckpoint.fingerprint(result);
      String uppercase = LuaCheckpoint.fingerprint(LuaStoryCompiler.compile(script.replace("#a8c9ff", "#A8C9FF"),
         "8003.lua", null, id -> true, "example:local_npc"));
      require(fingerprint.equals(uppercase), "Hex case should have the same checkpoint fingerprint");
      for (String invalid : List.of("123", "'A8C9FF'", "'#0FF'", "'#A8C9FFAA'", "'#A8C9ZZ'", "false")) {
         try {
            LuaStoryCompiler.validate(script.replace("\"#a8c9ff\"", invalid), "bad-color.lua", id -> true, "example:local_npc");
            throw new AssertionError("Invalid color accepted: " + invalid);
         } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("#RRGGBB"), "The color diagnostic should show the expected format");
         }
      }
   }

   private static void require(boolean passed, String message) {
      if (!passed) throw new AssertionError(message);
   }
}
