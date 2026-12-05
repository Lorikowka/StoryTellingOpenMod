package com.storyteam.storytelling.script.story;

import com.storyteam.storytelling.Storytelling;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;

/** Files owned by the story author, separate from the mod JAR and world saves. */
public final class StoryWorkspace {
   private static final String DIRECTORY = "tellingengine";
   private static final String PREVIOUS_DIRECTORY = "TellingEngine";

   private StoryWorkspace() { }

   static Path authorDirectory(Path gameDirectory) {
      Path current = gameDirectory.resolve(DIRECTORY);
      Path previous = gameDirectory.resolve(PREVIOUS_DIRECTORY);
      return !Files.isDirectory(current) && Files.isDirectory(previous) ? previous : current;
   }

   static void migrateDirectory(Path gameDirectory) throws IOException {
      Path current = gameDirectory.resolve(DIRECTORY);
      Path previous = gameDirectory.resolve(PREVIOUS_DIRECTORY);
      // Also handles case-insensitive filesystems, where both paths resolve to the same folder.
      // Do not merge or overwrite anything if both names already exist.
      if (Files.notExists(current) && Files.isDirectory(previous)) {
         Files.move(previous, current);
      }
   }

   public static Path root() {
      Path gameDirectory = FMLPaths.GAMEDIR.get();
      Path legacy = gameDirectory.resolve("ST");
      return Files.isDirectory(legacy) ? legacy : authorDirectory(gameDirectory);
   }

   public static Path scripts() {
      return root().resolve("scripts");
   }

   public static Path assets() {
      return root().resolve("assets");
   }

   /** The public GUI override folder stays fixed even for profiles using legacy ST scripts. */
   public static Path guiAssets() {
      return authorDirectory(FMLPaths.GAMEDIR.get()).resolve("assets/gui");
   }

   public static void initialize() throws IOException {
      try {
         migrateDirectory(FMLPaths.GAMEDIR.get());
      } catch (IOException error) {
         // For example, an external editor can have the folder open. Keep using the old path.
         Storytelling.LOG.warn("Could not rename the story workspace: {}", error.getMessage());
      }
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
