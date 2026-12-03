package com.storyteam.storytelling.script.story;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Save compatibility and plan identity, independent of Minecraft's save format. */
final class LuaCheckpoint {
   enum Resume { RESTORE, MISSING_ACTION_INDEX, CHANGED_DEFINITION }

   /** A null current hash denotes a non-Lua script; a null saved hash denotes an old save without one. */
   static Resume resume(String currentHash, boolean hasActionIndex, String savedHash) {
      if (currentHash == null) return Resume.RESTORE;
      if (!hasActionIndex) return Resume.MISSING_ACTION_INDEX;
      if (savedHash != null && !currentHash.equals(savedHash)) return Resume.CHANGED_DEFINITION;
      return Resume.RESTORE;
   }

   /** The original checkpoint hash format: order-independent parts/NPCs, ordered actions. */
   static String fingerprint(LuaStoryCompiler.Definition plan) {
      var npcs = plan.npcs();
      var parts = plan.parts();
      StringBuilder definition = new StringBuilder().append(plan.id());
      npcs.keySet().stream().sorted().forEach(key -> definition.append("\nNPC\n").append(key).append(npcs.get(key)));
      parts.keySet().stream().sorted().forEach(part -> {
         definition.append("\nPART\n").append(part);
         for (var step : parts.get(part)) {
            definition.append("\n").append(step.type()).append('\u0000').append(step.speaker())
               .append('\u0000').append(step.text()).append('\u0000').append(step.operation())
               .append('\u0000').append(Arrays.toString(step.arguments())).append('\u0000').append(step.position());
         }
      });
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(definition.toString().getBytes(StandardCharsets.UTF_8)));
      } catch (NoSuchAlgorithmException impossible) {
         throw new IllegalStateException("SHA-256 is unavailable", impossible);
      }
   }

   private LuaCheckpoint() { }
}
