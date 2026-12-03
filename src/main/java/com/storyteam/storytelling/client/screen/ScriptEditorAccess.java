package com.storyteam.storytelling.client.screen;

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Local workspace and operations supplied by the host; the editors do not own a script server. */
public record ScriptEditorAccess(Path workspace, BiConsumer<String, String> validate, Reload reload) {
   public ScriptEditorAccess {
      Objects.requireNonNull(workspace);
      Objects.requireNonNull(validate);
      Objects.requireNonNull(reload);
   }

   public Path scripts() { return workspace.resolve("scripts"); }

   @FunctionalInterface
   public interface Reload {
      void apply(String fileName, Consumer<String> result);
   }
}
