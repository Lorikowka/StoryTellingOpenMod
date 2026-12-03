package com.storyteam.storytelling.script.story;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;

/** Files owned by the story author, separate from the mod JAR and world saves. */
public final class StoryWorkspace {
   private StoryWorkspace() { }

   public static Path root() {
      Path gameDirectory = FMLPaths.GAMEDIR.get();
      Path legacy = gameDirectory.resolve("ST");
      return Files.isDirectory(legacy) ? legacy : gameDirectory.resolve("TellingEngine");
   }

   public static Path scripts() {
      return root().resolve("scripts");
   }

   public static Path assets() {
      return root().resolve("assets");
   }

   /** The public GUI override folder stays fixed even for profiles using legacy ST scripts. */
   public static Path guiAssets() {
      return FMLPaths.GAMEDIR.get().resolve("TellingEngine/assets/gui");
   }

   public static void initialize() throws IOException {
      Files.createDirectories(scripts());
      Files.createDirectories(root().resolve("logs"));
      Files.createDirectories(assets().resolve("models"));
      Files.createDirectories(assets().resolve("textures"));
      Files.createDirectories(guiAssets());
      // Older versions used config/storytelling/stories. Keep user edits when upgrading.
      Path oldScripts = FMLPaths.CONFIGDIR.get().resolve("storytelling/stories");
      Path migrationMarker = root().resolve(".scripts_migrated");
      if (!Files.exists(migrationMarker) && Files.isDirectory(oldScripts) && !oldScripts.equals(scripts())) {
         try (Stream<Path> files = Files.list(oldScripts)) {
            for (Path source : files.filter(Files::isRegularFile)
               .filter(path -> path.getFileName().toString().matches("[a-zA-Z0-9_-]+\\.lua")).toList()) {
               try {
                  Files.copy(source, scripts().resolve(source.getFileName()));
               } catch (FileAlreadyExistsException ignored) {
                  // The author's version in the active scripts directory takes precedence.
               }
            }
         }
      }
      if (!Files.exists(migrationMarker)) {
         Files.createFile(migrationMarker);
      }
   }
}
