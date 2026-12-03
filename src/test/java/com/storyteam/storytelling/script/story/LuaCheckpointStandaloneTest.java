package com.storyteam.storytelling.script.story;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class LuaCheckpointStandaloneTest {
   // Captured at step 9 from the preceding build, before moving the hash out of LuaStory.
   private static final String OLD_HASH = "dd22cf23a10eef4a13f3393693dc933ba0e49a28e9a885143040cf9b9e9f0066";

   public static void main(String[] args) throws IOException {
      String source;
      try (var stream = Objects.requireNonNull(LuaCheckpointStandaloneTest.class
         .getResourceAsStream("/checkpoints/900230.lua"), "Missing checkpoint fixture")) {
         source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
      }
      String unchanged = hash(source);
      String reformatted = hash("-- comment only\n\n" + source);
      String changed = hash(source.replace("Take path B", "Take path C"));
      require(OLD_HASH.equals(unchanged) && unchanged.equals(reformatted), "Historical checkpoint hash changed");
      require(!unchanged.equals(changed), "An edited choice got the same fingerprint");
      require(LuaCheckpoint.resume(unchanged, true, OLD_HASH) == LuaCheckpoint.Resume.RESTORE, "Known checkpoint refused");
      require(LuaCheckpoint.resume(reformatted, true, OLD_HASH) == LuaCheckpoint.Resume.RESTORE, "Comments invalidated checkpoint");
      require(LuaCheckpoint.resume(changed, true, OLD_HASH) == LuaCheckpoint.Resume.CHANGED_DEFINITION,
         "Changed scenario must not resume at an old index");
      require(LuaCheckpoint.resume(unchanged, false, OLD_HASH) == LuaCheckpoint.Resume.MISSING_ACTION_INDEX,
         "Legacy checkpoint without action index may replay");
      require(LuaCheckpoint.resume(unchanged, false, "wrong") == LuaCheckpoint.Resume.MISSING_ACTION_INDEX,
         "Missing action index must win over the hash check");
      require(LuaCheckpoint.resume(unchanged, true, null) == LuaCheckpoint.Resume.RESTORE, "Supported legacy checkpoint refused");
      require(LuaCheckpoint.resume(unchanged, true, "") == LuaCheckpoint.Resume.CHANGED_DEFINITION,
         "Present empty fingerprint must not be interpreted as absent");
   }

   private static String hash(String source) {
      return LuaCheckpoint.fingerprint(LuaStoryCompiler.compile(source, "900230.lua", null, id -> true,
         "tellingengine:script_npc"));
   }

   private static void require(boolean passed, String message) {
      if (!passed) throw new AssertionError(message);
   }

   private LuaCheckpointStandaloneTest() { }
}
