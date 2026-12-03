package com.storyteam.storytelling.script.story;

import java.util.UUID;

public final class LuaVariableStoreStandaloneTest {
   public static void main(String[] args) {
      var store = new LuaVariableStore();
      var a = UUID.fromString("00000000-0000-0000-0000-000000000001");
      var b = UUID.fromString("00000000-0000-0000-0000-000000000002");
      store.set("world", "key", "world", null);
      store.set("player", "key", "alice", a);
      store.set("player", "key", "bob", b);
      store.set("npc:lua_11_keeper", "key", "keeper", null);
      store.set("npc:lua_11_keeper", "migration", "carried", null);
      store.set("npc:lua_11_guard", "key", "target wins", null);
      store.set("npc:lua_12_keeper", "key", "different story", null);
      var snapshot = store.snapshot();

      var reloaded = new LuaVariableStore();
      reloaded.set("world", "previous_world", "should be replaced", null);
      reloaded.restore(snapshot);
      require(reloaded.get("world", "previous_world", a) == null, "Old world variables survived the load");
      require("world".equals(reloaded.get("world", "key", a)), "Wrong world value");
      require("alice".equals(reloaded.get("player", "key", a)), "Wrong first player value");
      require("bob".equals(reloaded.get("player", "key", b)), "Wrong second player value");
      require(reloaded.get("player", "key", null) == null, "Player variable escaped its UUID scope");
      require(reloaded.migrateNpc(11, "keeper", "guard"), "NPC migration not performed");
      require("target wins".equals(reloaded.get("npc:lua_11_guard", "key", null)), "Migration overwrote target");
      require("carried".equals(reloaded.get("npc:lua_11_guard", "migration", null)), "Non-conflicting value lost");
      require(!reloaded.migrateNpc(11, "keeper", "guard"), "Migration repeated after source removal");
      require("different story".equals(reloaded.get("npc:lua_12_keeper", "key", null)), "Another NPC was changed");
      require(snapshot.npcs().containsKey("lua_11_keeper"), "Snapshot changed with live state");
      try {
         reloaded.set("player", "key", "invalid", null);
         throw new AssertionError("Missing player was accepted");
      } catch (IllegalArgumentException expected) { }
      reloaded.clear();
      require(reloaded.snapshot().world().isEmpty() && reloaded.snapshot().players().isEmpty()
         && reloaded.snapshot().npcs().isEmpty(), "Clear left scoped state behind");
   }

   private static void require(boolean passed, String message) {
      if (!passed) throw new AssertionError(message);
   }

   private LuaVariableStoreStandaloneTest() { }
}
