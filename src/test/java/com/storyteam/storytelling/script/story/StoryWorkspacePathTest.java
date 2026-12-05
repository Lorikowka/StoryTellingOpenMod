package com.storyteam.storytelling.script.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

public final class StoryWorkspacePathTest {
   public static void main(String[] args) throws Exception {
      Path game = Files.createTempDirectory("tellingengine-paths");
      try {
         Path current = game.resolve("tellingengine");
         Path previous = game.resolve("TellingEngine");
         require(StoryWorkspace.authorDirectory(game).equals(current), "Fresh install should use lowercase");
         Files.createDirectories(previous.resolve("assets/gui"));
         Files.writeString(previous.resolve("assets/gui/custom.png"), "original data");
         StoryWorkspace.migrateDirectory(game);
         require(StoryWorkspace.authorDirectory(game).equals(current), "Lowercase lookup should work after migration");
         require(Files.readString(current.resolve("assets/gui/custom.png")).equals("original data"),
            "Migration should preserve user data");
         if (!Files.exists(previous)) {
            Files.createDirectory(previous);
            Files.writeString(previous.resolve("keep.txt"), "leave in place");
            StoryWorkspace.migrateDirectory(game);
            require(Files.readString(previous.resolve("keep.txt")).equals("leave in place"),
               "Both directories already exist: do not merge");
         }
         System.out.println("Story workspace: lowercase on fresh install, preserved data and no overwrite");
      } finally {
         try (var files = Files.walk(game)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
         }
      }
   }

   private static void require(boolean good, String message) {
      if (!good) throw new AssertionError(message);
   }
}
