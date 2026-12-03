package com.storyteam.storytelling.script.story;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Minecraft codec for the existing world/players/npcs compound. */
final class LuaVariablesNbt {
   static CompoundTag save(LuaVariableStore store) {
      var state = store.snapshot();
      CompoundTag root = new CompoundTag();
      root.put("world", stringsToTag(state.world()));
      CompoundTag players = new CompoundTag();
      state.players().forEach((uuid, values) -> players.put(uuid.toString(), stringsToTag(values)));
      root.put("players", players);
      CompoundTag npcs = new CompoundTag();
      state.npcs().forEach((id, values) -> npcs.put(id, stringsToTag(values)));
      root.put("npcs", npcs);
      return root;
   }

   static void load(LuaVariableStore store, CompoundTag root, Consumer<String> invalidPlayer) {
      Map<UUID, Map<String, String>> players = new HashMap<>();
      CompoundTag savedPlayers = root.getCompound("players");
      for (String id : savedPlayers.getAllKeys()) {
         try {
            players.put(UUID.fromString(id), stringsFromTag(savedPlayers.getCompound(id)));
         } catch (IllegalArgumentException ignored) {
            invalidPlayer.accept(id);
         }
      }
      Map<String, Map<String, String>> npcs = new HashMap<>();
      CompoundTag savedNpcs = root.getCompound("npcs");
      for (String id : savedNpcs.getAllKeys()) {
         if (LuaVariableStore.isNpcId(id) && savedNpcs.contains(id, Tag.TAG_COMPOUND)) {
            npcs.put(id, stringsFromTag(savedNpcs.getCompound(id)));
         }
      }
      store.restore(new LuaVariableStore.State(stringsFromTag(root.getCompound("world")), players, npcs));
   }

   private static CompoundTag stringsToTag(Map<String, String> values) {
      CompoundTag tag = new CompoundTag();
      values.forEach(tag::putString);
      return tag;
   }

   private static Map<String, String> stringsFromTag(CompoundTag tag) {
      Map<String, String> values = new HashMap<>();
      for (String key : tag.getAllKeys()) if (tag.contains(key, Tag.TAG_STRING)) values.put(key, tag.getString(key));
      return values;
   }

   private LuaVariablesNbt() { }
}
