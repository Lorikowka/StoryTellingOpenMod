package com.storyteam.storytelling.script.story;

/** Runs without the game; checks domain transitions and full storage state. */
public final class QuestJournalStandaloneTest {
   public static void main(String[] args) {
      var journal = new QuestJournal();
      journal.apply(QuestOperation.ENSURE_QUEST, "active", "Main quest", "Description");
      journal.apply(QuestOperation.ENSURE_QUEST, "later", "Second quest", "Not active yet");
      journal.apply(QuestOperation.ADD_TASK, "active", "parent", "Find the key");
      journal.apply(QuestOperation.ADD_HIDDEN_SUBTASK, "active", "parent", "hidden", "Open the chest");
      journal.apply(QuestOperation.START_QUEST, "active");

      var snapshot = journal.exportState();
      if (snapshot.size() != 2 || !snapshot.get(0).tasks().get(1).hidden()) {
         throw new AssertionError("Full save must include inactive quests and hidden tasks");
      }
      var restored = new QuestJournal();
      restored.restoreState(snapshot);
      if (!snapshot.equals(restored.exportState()) || restored.snapshot().get(0).tasks().size() != 1) {
         throw new AssertionError("Restored hidden task must not be displayed before completion");
      }
      restored.apply(QuestOperation.COMPLETE_SUBTASK, "active", "parent", "hidden");
      var visible = restored.snapshot().get(0);
      if (visible.status() != QuestJournal.Status.COMPLETED || visible.tasks().size() != 2) {
         throw new AssertionError("Restored quest did not complete when the hidden task finished");
      }
      if (snapshot.get(0).tasks().get(1).done()) {
         throw new AssertionError("Exported snapshot must not change after a quest advances");
      }
   }
}
