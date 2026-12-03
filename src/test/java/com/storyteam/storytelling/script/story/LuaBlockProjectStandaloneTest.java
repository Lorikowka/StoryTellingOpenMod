package com.storyteam.storytelling.script.story;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/** Runs with just Java 17 and Gson, without Forge, LuaJ or a running game. */
public final class LuaBlockProjectStandaloneTest {
   public static void main(String[] args) throws IOException {
      Path workspace = Files.createTempDirectory("tellingengine-block-workspace-");
      try {
         LuaBlockProject project = LuaBlockProject.open(workspace, 900441);
         project.blocks().add(new LuaBlockProject.Block(LuaBlockProject.Kind.SPEECH, "Line one"));
         Path script = workspace.resolve("scripts/900441.lua");
         Path projectFile = workspace.resolve("projects/900441.json");

         try {
            project.save(workspace, (source, name) -> { throw new IllegalArgumentException("Invalid Lua"); });
            throw new AssertionError("A rejected source was saved");
         } catch (IllegalArgumentException expected) {
            require(!Files.exists(script) && !Files.exists(projectFile), "Validation must happen before any write");
         }

         AtomicInteger validations = new AtomicInteger();
         BiConsumer<String, String> validate = (source, name) -> {
            require("900441.lua".equals(name) && source.contains("story(900441)"), "Wrong source passed to host");
            validations.incrementAndGet();
         };
         project.save(workspace, validate);
         require(validations.get() == 1, "The host compiler must validate each write once");
         String originalLua = Files.readString(script);
         LuaBlockProject reopened = LuaBlockProject.open(workspace, 900441);
         require(project.blocks().equals(reopened.blocks()), "Project did not survive a file round trip");
         reopened.blocks().add(new LuaBlockProject.Block(LuaBlockProject.Kind.WAIT_F8, ""));
         reopened.save(workspace, validate);
         require(Files.readString(script).contains("wait_f8()"), "Reopened project did not update its Lua source");
         require(originalLua.equals(Files.readString(script.resolveSibling("900441.lua.bak"))),
            "The previous Lua source was not backed up");

         String handEdited = "-- author's own edit\n" + Files.readString(script);
         Files.writeString(script, handEdited);
         try {
            reopened.save(workspace, validate);
            throw new AssertionError("A hand-edited Lua file was overwritten");
         } catch (IOException expected) {
            require(handEdited.equals(Files.readString(script)), "Hand-edited source must remain unchanged");
         }
      } finally {
         try (var files = Files.walk(workspace)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
         }
      }
   }

   private static void require(boolean passed, String message) {
      if (!passed) throw new AssertionError(message);
   }

   private LuaBlockProjectStandaloneTest() { }
}
