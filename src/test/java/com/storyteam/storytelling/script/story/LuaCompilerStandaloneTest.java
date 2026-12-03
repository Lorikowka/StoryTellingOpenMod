package com.storyteam.storytelling.script.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
      Path modules = Files.createTempDirectory("tellingengine-lua-compiler-");
      Path helper = modules.resolve("helper.lua");
      try {
         Files.writeString(helper, "return 8002\n");
         var fromModule = LuaStoryCompiler.compile("story(require('helper'))\npart('main')\nwait_f8()",
            "8002.lua", modules, register, "example:local_npc");
         require(fromModule.id() == 8002, "Author module was not compiled");
      } finally {
         Files.deleteIfExists(helper);
         Files.delete(modules);
      }
   }

   private static void require(boolean passed, String message) {
      if (!passed) throw new AssertionError(message);
   }
}
