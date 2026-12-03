package com.storyteam.storytelling.script.story;

/** Internal tick countdown shared with the legacy delay action; has no clock of its own. */
public final class StoryTickDelay {
   public record Snapshot(int delay, int remaining) { }

   private int delay;
   private int remaining;

   public StoryTickDelay(int delay) {
      this.delay = delay;
      reset();
   }

   public void tick() {
      --remaining;
   }

   public boolean isDone() {
      // The old performer ticks first, then checks this. Zero is still a pending state.
      return remaining < 0;
   }

   public void reset() {
      remaining = delay;
   }

   public Snapshot snapshot() {
      return new Snapshot(delay, remaining);
   }

   public void restore(Snapshot state) {
      delay = state.delay();
      remaining = state.remaining();
   }
}
