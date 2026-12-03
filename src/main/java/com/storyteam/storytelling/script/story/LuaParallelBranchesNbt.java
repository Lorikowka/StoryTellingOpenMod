package com.storyteam.storytelling.script.story;

import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Adapts the original Lua parallel branch save format without changing keys or status strings. */
final class LuaParallelBranchesNbt {
   static void save(LuaParallelBranches branches, CompoundTag root, Function<String, CompoundTag> checkpoint) {
      ListTag entries = new ListTag();
      for (var entry : branches.snapshot(checkpoint)) {
         CompoundTag branch = new CompoundTag();
         branch.putString("key", entry.key());
         branch.putString("status", entry.status() == LuaParallelBranches.Status.DONE ? "done" : "running");
         if (entry.checkpoint() != null) branch.put("performer", entry.checkpoint());
         entries.add(branch);
      }
      root.put("luaParallelBranches", entries);
   }

   static void restore(LuaParallelBranches branches, CompoundTag root, BiConsumer<String, CompoundTag> restoreRunning) {
      if (!root.contains("luaParallelBranches", Tag.TAG_LIST)) return;
      ListTag entries = root.getList("luaParallelBranches", Tag.TAG_COMPOUND);
      for (int i = 0; i < entries.size(); i++) {
         CompoundTag branch = entries.getCompound(i);
         var status = switch (branch.getString("status")) {
            case "done" -> LuaParallelBranches.Status.DONE;
            case "running" -> LuaParallelBranches.Status.RUNNING;
            default -> null;
         };
         CompoundTag checkpoint = branch.contains("performer", Tag.TAG_COMPOUND) ? branch.getCompound("performer") : null;
         branches.restore(new LuaParallelBranches.Saved<>(branch.getString("key"), status, checkpoint), restoreRunning);
      }
   }

   private LuaParallelBranchesNbt() { }
}
