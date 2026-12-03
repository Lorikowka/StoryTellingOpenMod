package com.storyteam.storytelling.script.story;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Ordered branch bookkeeping. A completed branch remains known, but has no live performer. */
final class LuaParallelBranches {
   enum Status { RUNNING, DONE }
   record Saved<T>(String key, Status status, T checkpoint) { }

   private final Set<String> started = new LinkedHashSet<>();

   void start(String key, Runnable create) {
      if (!started.add(key)) throw new IllegalStateException("Lua parallel branch already started: " + key);
      try {
         create.run();
      } catch (RuntimeException error) {
         started.remove(key);
         throw error;
      }
   }

   boolean hasStarted() { return !started.isEmpty(); }

   List<String> keys() { return List.copyOf(started); }

   void requireStarted(String key) {
      if (!started.contains(key)) throw new IllegalArgumentException("Lua parallel branch was not started: " + key);
   }

   /** The host returns a checkpoint only for performers it still tracks. */
   <T> List<Saved<T>> snapshot(Function<String, T> checkpoint) {
      return started.stream().map(key -> {
         T data = checkpoint.apply(key);
         return new Saved<>(key, data == null ? Status.DONE : Status.RUNNING, data);
      }).toList();
   }

   <T> void restore(Saved<T> branch, BiConsumer<String, T> restoreRunning) {
      String key = branch.key();
      if (!started.add(key)) throw new IllegalStateException("Duplicate Lua parallel branch in save: " + key);
      if (branch.status() == Status.DONE) return;
      if (branch.status() != Status.RUNNING || branch.checkpoint() == null) {
         throw new IllegalStateException("Invalid saved Lua parallel branch: " + key);
      }
      restoreRunning.accept(key, branch.checkpoint());
   }
}
