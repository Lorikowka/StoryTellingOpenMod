package com.storyteam.storytelling.script.story;

/** The quest operations encoded in a compiled Lua story. */
public enum QuestOperation {
   ENSURE_QUEST("ensureQuest", 3),
   EDIT_QUEST("editQuestDescription", 2),
   ADD_TASK("addManualTask", 3),
   ADD_SUBTASK("addManualSubtask", 4),
   ADD_HIDDEN_SUBTASK("addHiddenSubtask", 4),
   START_QUEST("startQuestAll", 1),
   RESET_QUEST("resetQuestAll", 1),
   COMPLETE_TASK("completeTaskAll", 2),
   COMPLETE_SUBTASK("completeSubtaskAll", 3),
   COMPLETE_QUEST("completeQuestAll", 1),
   FAIL_QUEST("failQuestAll", 1),
   NOTIFY("notify", 2),
   SET_QUEST_SOURCE("setQuestSource", 2);

   final String method;
   final int argumentCount;

   QuestOperation(String method, int argumentCount) {
      this.method = method;
      this.argumentCount = argumentCount;
   }
}
