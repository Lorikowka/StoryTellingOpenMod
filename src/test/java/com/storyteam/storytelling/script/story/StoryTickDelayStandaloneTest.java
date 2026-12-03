package com.storyteam.storytelling.script.story;

public final class StoryTickDelayStandaloneTest {
   public static void main(String[] args) {
      for (int initial : new int[]{0, 1, 2, 20, 600}) {
         StoryTickDelay original = new StoryTickDelay(initial);
         for (int remaining = initial; remaining >= 0; --remaining) {
            require(!original.isDone(), "finished before zero was consumed");
            var snapshot = original.snapshot();
            require(snapshot.delay() == initial && snapshot.remaining() == remaining, "incorrect snapshot");
            StoryTickDelay restored = new StoryTickDelay(initial + 1);
            restored.restore(snapshot);
            for (int expected = remaining; expected >= 0; --expected) {
               require(!restored.isDone(), "restored wait finished too early");
               require(restored.snapshot().remaining() == expected, "restored wait consumed extra ticks");
               restored.tick();
            }
            require(restored.isDone(), "restored wait never finished");
            restored.reset();
            require(restored.snapshot().equals(new StoryTickDelay.Snapshot(initial, initial)), "rewind used a different delay");
            original.tick();
         }
         require(original.isDone(), "delay must complete on the tick after zero");
      }
      System.out.println("Tick delay: pending zero, continuation tick, checkpoint and rewind verified");
   }

   private static void require(boolean condition, String reason) {
      if (!condition) throw new AssertionError(reason);
   }
}
