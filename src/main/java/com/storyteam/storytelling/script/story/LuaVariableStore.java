package com.storyteam.storytelling.script.story;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** World, player and named NPC variables without a game server or a save format. */
final class LuaVariableStore {
   private static final Pattern NPC_ID = Pattern.compile("lua_[1-9][0-9]*_[a-z][a-z0-9_]*");
   private static final Pattern NPC_KEY = Pattern.compile("[a-z][a-z0-9_]*");
   private final Map<String, String> world = new HashMap<>();
   private final Map<UUID, Map<String, String>> players = new HashMap<>();
   private final Map<String, Map<String, String>> npcs = new HashMap<>();

   record State(Map<String, String> world, Map<UUID, Map<String, String>> players,
                Map<String, Map<String, String>> npcs) {
      State {
         world = Map.copyOf(world);
         players = snapshotGroups(players);
         npcs = snapshotGroups(npcs);
      }
   }

   void set(String scope, String name, String value, UUID player) {
      if (scope.equals("world")) world.put(name, value);
      else if (scope.equals("player") && player != null) {
         players.computeIfAbsent(player, ignored -> new HashMap<>()).put(name, value);
      } else if (isNpcScope(scope)) {
         npcs.computeIfAbsent(scope.substring(4), ignored -> new HashMap<>()).put(name, value);
      } else throw new IllegalArgumentException("Invalid variable scope or missing player: " + scope);
   }

   String get(String scope, String name, UUID player) {
      if (scope.equals("world")) return world.get(name);
      if (scope.equals("player") && player != null) return players.getOrDefault(player, Map.of()).get(name);
      if (isNpcScope(scope)) return npcs.getOrDefault(scope.substring(4), Map.of()).get(name);
      return null;
   }

   boolean migrateNpc(int storyId, String oldKey, String newKey) {
      if (storyId <= 0 || oldKey == null || newKey == null
         || !NPC_KEY.matcher(oldKey).matches() || !NPC_KEY.matcher(newKey).matches() || oldKey.equals(newKey)) {
         throw new IllegalArgumentException("Invalid NPC state migration keys");
      }
      String oldId = "lua_" + storyId + "_" + oldKey;
      String newId = "lua_" + storyId + "_" + newKey;
      var old = npcs.get(oldId);
      if (old == null) return false;
      var target = npcs.computeIfAbsent(newId, ignored -> new HashMap<>());
      old.forEach(target::putIfAbsent);
      npcs.remove(oldId);
      return true;
   }

   static boolean isNpcId(String id) { return NPC_ID.matcher(id).matches(); }

   private static boolean isNpcScope(String scope) { return scope.startsWith("npc:") && isNpcId(scope.substring(4)); }

   State snapshot() { return new State(world, players, npcs); }

   void clear() {
      world.clear();
      players.clear();
      npcs.clear();
   }

   void restore(State state) {
      clear();
      world.putAll(state.world());
      state.players().forEach((id, values) -> players.put(id, new HashMap<>(values)));
      state.npcs().forEach((id, values) -> npcs.put(id, new HashMap<>(values)));
   }

   private static <K> Map<K, Map<String, String>> snapshotGroups(Map<K, Map<String, String>> groups) {
      Map<K, Map<String, String>> copy = new HashMap<>();
      groups.forEach((id, values) -> copy.put(id, Map.copyOf(values)));
      return Map.copyOf(copy);
   }
}
