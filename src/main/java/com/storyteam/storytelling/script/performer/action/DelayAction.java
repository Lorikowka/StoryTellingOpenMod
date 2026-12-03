package com.storyteam.storytelling.script.performer.action;

import com.storyteam.storytelling.script.performer.Performer;
import com.storyteam.storytelling.script.performer.report.HelpReportBuilder;
import com.storyteam.storytelling.script.story.StoryTickDelay;
import com.storyteam.storytelling.util.ToStringBuilder;
import java.util.function.IntSupplier;
import net.minecraft.nbt.CompoundTag;

public class DelayAction<P extends Performer<P>> extends PerformerAction<P> implements ActionCheckpoint {
   private final StoryTickDelay timer;

   public DelayAction(P performer, IntSupplier ticks) {
      super(performer);
      this.timer = new StoryTickDelay(ticks.getAsInt());
   }

   @Override
   public void tick() {
      this.timer.tick();
   }

   @Override
   public void reset() {
      this.timer.reset();
   }

   @Override
   public void rewindToStage() {
      this.timer.reset();
   }

   @Override
   public boolean isDone() {
      return this.timer.isDone();
   }

   @Override
   public HelpReportBuilder gatherHelpReport(HelpReportBuilder builder) {
      StoryTickDelay.Snapshot state = this.timer.snapshot();
      return builder.append("Ожидание %d тиков. Осталось: %d", state.delay(), state.remaining());
   }

   @Override
   public String toString() {
      return ToStringBuilder.builder(this).append("delay", this.timer.snapshot().delay()).build();
   }

   @Override
   public CompoundTag saveActionState() {
      CompoundTag state = new CompoundTag();
      StoryTickDelay.Snapshot snapshot = this.timer.snapshot();
      state.putInt("delay", snapshot.delay());
      state.putInt("remaining", snapshot.remaining());
      return state;
   }

   @Override
   public void restoreActionState(CompoundTag state) {
      if (state.contains("delay") && state.contains("remaining")) {
         this.timer.restore(new StoryTickDelay.Snapshot(state.getInt("delay"), state.getInt("remaining")));
      }
   }
}
