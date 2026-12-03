package com.storyteam.storytelling.script.story;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;

/** Discovers and compiles author sources without registering anything in the game. */
final class LuaStorySources {
   private final Predicate<String> validResourceId;
   private final String defaultNpcType;

   LuaStorySources(Predicate<String> validResourceId, String defaultNpcType) {
      this.validResourceId = validResourceId;
      this.defaultNpcType = defaultNpcType;
   }

   record Entry(Path path, LuaStoryCompiler.Definition definition) {
      int id() { return definition.id(); }
      String expectedName() { return id() + ".lua"; }
      boolean matchesName(Path requested) { return requested.getFileName().toString().equals(expectedName()); }
   }

   StoryPackCatalog.Scan scan(Path directory) throws IOException {
      return StoryPackCatalog.scan(directory);
   }

   Entry readDiscovered(Path path) throws IOException {
      return read(LuaStoryPaths.checkedStoryFile(path.getParent(), path));
   }

   Entry resolve(Path directory, String name) throws IOException {
      if (name == null) throw new IllegalArgumentException("Укажите имя сценария");
      return read(StoryPackCatalog.resolveStoryFile(directory, name));
   }

   Entry read(Path file) {
      try {
         return new Entry(file, compile(Files.readString(file, StandardCharsets.UTF_8), file.toString(), file.getParent()));
      } catch (IOException error) {
         throw new IllegalStateException("Cannot read Lua story " + file, error);
      }
   }

   LuaStoryCompiler.Definition compile(String source, String label, Path moduleRoot) {
      return LuaStoryCompiler.compile(source, label, moduleRoot, validResourceId, defaultNpcType);
   }
}
