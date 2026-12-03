package com.storyteam.storytelling.script.story;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Minecraft save adapter; keep the existing world format independent of quest rules. */
final class QuestJournalNbt {
   static CompoundTag save(QuestJournal journal) {
      CompoundTag root = new CompoundTag();
      ListTag list = new ListTag();
      for (QuestJournal.SavedQuest quest : journal.exportState()) {
         CompoundTag entry = new CompoundTag();
         entry.putString("id", quest.id());
         entry.putString("title", quest.title());
         entry.putString("source", quest.source());
         entry.putString("description", quest.description());
         entry.putString("status", quest.status().name());
         ListTag tasks = new ListTag();
         for (QuestJournal.SavedTask task : quest.tasks()) {
            CompoundTag item = new CompoundTag();
            item.putString("id", task.id());
            item.putString("title", task.title());
            item.putString("parent", task.parentId());
            item.putBoolean("done", task.done());
            item.putBoolean("hidden", task.hidden());
            tasks.add(item);
         }
         entry.put("tasks", tasks);
         list.add(entry);
      }
      root.put("quests", list);
      return root;
   }

   static void load(QuestJournal journal, CompoundTag root) {
      List<QuestJournal.SavedQuest> quests = new ArrayList<>();
      ListTag list = root.getList("quests", Tag.TAG_COMPOUND);
      for (int i = 0; i < list.size(); i++) {
         CompoundTag entry = list.getCompound(i);
         String id = entry.getString("id");
         if (id.isBlank()) continue;
         QuestJournal.Status status;
         try { status = QuestJournal.Status.valueOf(entry.getString("status")); }
         catch (IllegalArgumentException ignored) { status = QuestJournal.Status.AVAILABLE; }
         List<QuestJournal.SavedTask> tasks = new ArrayList<>();
         ListTag savedTasks = entry.getList("tasks", Tag.TAG_COMPOUND);
         for (int j = 0; j < savedTasks.size(); j++) {
            CompoundTag item = savedTasks.getCompound(j);
            String taskId = item.getString("id");
            if (taskId.isBlank()) continue;
            tasks.add(new QuestJournal.SavedTask(taskId, item.getString("title"), item.getString("parent"),
               item.getBoolean("done"), item.getBoolean("hidden")));
         }
         quests.add(new QuestJournal.SavedQuest(id, entry.getString("title"), entry.getString("source"),
            entry.getString("description"), status, tasks));
      }
      journal.restoreState(quests);
   }

   private QuestJournalNbt() { }
}
