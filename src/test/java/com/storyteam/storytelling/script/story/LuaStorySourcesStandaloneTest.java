package com.storyteam.storytelling.script.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Catalog checks with Java 17, Gson and LuaJ only. */
public final class LuaStorySourcesStandaloneTest {
   public static void main(String[] args) throws Exception {
      Path root = Files.createTempDirectory("tellingengine-sources-");
      try {
         Path first = root.resolve("900233.lua");
         Path pack = Files.createDirectories(root.resolve("packs/demo"));
         Path selected = pack.resolve("900234.lua");
         Path other = pack.resolve("900235.lua");
         Files.writeString(first, "story(900233)\npart('main')\nwait_f8()");
         Files.writeString(pack.resolve("storypack.json"),
            "{\"id\":\"demo\",\"version\":\"1.0.0\",\"api\":1,\"stories\":[\"900234.lua\",\"900235.lua\"]}");
         Files.writeString(pack.resolve("helper.lua"), "return 900234");
         Files.writeString(selected, "story(require('helper'))\npart('main')\nwait_f8()");
         Files.writeString(other, "not valid source");
         var sources = new LuaStorySources(id -> true, "tellingengine:script_npc");
         require(sources.scan(root).files().equals(List.of(first, selected, other)), "Standalone/manifest order changed");
         var loaded = sources.readDiscovered(selected);
         var reloaded = sources.resolve(root, "packs/demo/900234.lua");
         require(loaded.id() == 900234 && reloaded.id() == loaded.id() && loaded.matchesName(selected)
            && reloaded.path().equals(loaded.path()), "Scan and reload compiled different sources");
         Files.writeString(selected, "story(900294)\npart('main')\nwait_f8()");
         require(!sources.resolve(root, "packs/demo/900234.lua").matchesName(selected), "File/declared ID mismatch was lost");
         try {
            sources.resolve(root, "packs/demo/900299.lua");
            throw new AssertionError("Unlisted pack file accepted");
         } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("манифесте"), "Unexpected manifest rejection");
         }
         Files.writeString(first, "story(900233)\npart('main')\nwait_f8()\n--" + " ".repeat(LuaStoryCompiler.MAX_SOURCE_BYTES));
         try {
            sources.readDiscovered(first);
            throw new AssertionError("Oversized scenario accepted");
         } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains(first.toString()) && expected.getMessage().contains("bytes"),
               "Size failure lost filename or explanation");
         }
         require(sources.readDiscovered(selected).id() == 900294, "Next file did not compile after size rejection");
      } finally {
         try (var files = Files.walk(root)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
         }
      }
   }

   private static void require(boolean passed, String message) {
      if (!passed) throw new AssertionError(message);
   }

   private LuaStorySourcesStandaloneTest() { }
}
