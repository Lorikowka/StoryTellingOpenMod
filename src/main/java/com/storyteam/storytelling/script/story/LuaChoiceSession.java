package com.storyteam.storytelling.script.story;

import java.util.UUID;

/** A display identity belongs to one active presentation, not to the saved story. */
final class LuaChoiceSession {
   private UUID token;

   UUID open() {
      if (token != null) throw new IllegalStateException("Lua choice is already open");
      return token = UUID.randomUUID();
   }

   boolean matches(UUID candidate) {
      return token != null && token.equals(candidate);
   }

   UUID close() {
      UUID previous = token;
      token = null;
      return previous;
   }
}
