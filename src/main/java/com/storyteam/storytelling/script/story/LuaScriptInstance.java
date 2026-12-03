package com.storyteam.storytelling.script.story;

import com.storyteam.storytelling.api.SaveOnClose;
import com.storyteam.storytelling.api.events.EventType;
import com.storyteam.storytelling.api.itf.IStoryServer;
import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.script.ScriptInstance;
import com.storyteam.storytelling.script.data.ScriptFlagStorage;
import com.storyteam.storytelling.script.performer.ScriptPerformer;
import com.storyteam.storytelling.script.performer.action.PositionEntityAction;
import com.storyteam.storytelling.script.performer.action.RemoveEntityAction;
import com.storyteam.storytelling.script.performer.builder.ScriptPerformerBuilder;
import com.storyteam.storytelling.util.ScriptUtils;
import com.storyteam.storytelling.util.world.Location;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.zeith.hammerlib.api.io.NBTSerializable;

/** One shared Java wrapper for all externally registered Lua stories. */
@SaveOnClose
public final class LuaScriptInstance extends ScriptInstance {
   record ScreenChoice(UUID token, int option) { }
   record ChoiceChat(UUID sender, String message) { }
   static final EventType<ChoiceChat> CHOICE_CHAT = new EventType<>("lua_choice_chat", ChoiceChat.class);

   /** Leave general chat waits unchanged; only the current scene player may answer a choice. */
   public static void postChoiceChat(IStoryServer server, ServerPlayer player, String message) {
      if (player == ScriptUtils.getPlayer(player.server)) {
         server.postStoryEvent(CHOICE_CHAT, new ChoiceChat(player.getUUID(), message));
      }
   }
   static final EventType<ScreenChoice> SCREEN_CHOICE = new EventType<>("lua_screen_choice", ScreenChoice.class);

   private final LuaStory story;
   public final String definitionHash;
   public String runToken = UUID.randomUUID().toString();
   @NBTSerializable
   public final ScriptPerformer mainFlow;
   @NBTSerializable
   public final ScriptFlagStorage sceneVariables = new ScriptFlagStorage();
   private final LuaParallelBranches parallelBranches = new LuaParallelBranches();

   public LuaScriptInstance(ScriptEnvironment env, int id) {
      super(env, id);
      LuaStory story = env.luaStories.get(id);
      if (story == null) {
         throw new IllegalArgumentException("Unregistered Lua story " + id);
      }
      this.story = story;
      this.definitionHash = story.fingerprint();
      ScriptPerformerBuilder builder = new ScriptPerformerBuilder(this);
      var characters = story.createNpcCharacters();
      if (story.hasPart("setup")) {
         story.appendTo(builder, "setup", characters);
      }
      story.appendTo(builder, "main", characters);
      this.mainFlow = builder.build(this::registerMainPerformer);
   }

   @Override public CompoundTag serializeNBT() {
      CompoundTag tag = super.serializeNBT();
      tag.putString("luaRunToken", runToken);
      LuaParallelBranchesNbt.save(parallelBranches, tag, key -> {
         ScriptPerformer performer = getParallelPerformer(key);
         return performer == null ? null : performer.serializeNBT();
      });
      return tag;
   }

   @Override public void deserializeNBT(CompoundTag tag) {
      runToken = readRunToken(tag, runToken);
      super.deserializeNBT(tag);
      LuaParallelBranchesNbt.restore(parallelBranches, tag,
         (key, saved) -> createParallelBranch(key).deserializeNBT(saved));
   }

   /** Route a screen answer to the current main flow; the action checks its own display identity. */
   public void selectChoiceFromScreen(int actionIndex, UUID token, int option) {
      if (actionIndex >= 0 && actionIndex < mainFlow.getActionsAmount()
         && mainFlow.getActionIndex() == actionIndex && option >= 1 && option <= 6) {
         mainFlow.getActions().get(actionIndex).handleEvent(SCREEN_CHOICE, new ScreenChoice(token, option));
      }
   }

   /** Starts a parallel part containing checkpointed waits. */
   void startParallelBranch(String key) {
      parallelBranches.start(key, () -> createParallelBranch(key));
   }

   boolean isParallelBranchDone(String key) {
      parallelBranches.requireStarted(key);
      ScriptPerformer performer = getParallelPerformer(key);
      return performer == null || performer.isCompleted();
   }

   public boolean hasStartedParallelBranches() {
      return parallelBranches.hasStarted();
   }

   /** Branch names for diagnostics, including completed branches. */
   public List<String> startedParallelBranchNames() {
      return parallelBranches.keys();
   }

   private ScriptPerformer createParallelBranch(String key) {
      if (key.equals("main") || key.equals("setup") || !story.isParallelSafePart(key)) {
         throw new IllegalArgumentException("Lua parallel branch contains an unsupported action: " + key);
      }
      ScriptPerformerBuilder builder = new ScriptPerformerBuilder(this);
      story.appendTo(builder, key);
      ScriptPerformer performer = builder.build();
      addParallelPerformer(key, performer);
      return performer;
   }

   static String readRunToken(CompoundTag tag, String fallback) {
      String token = tag.getString("luaRunToken");
      return token.isBlank() ? fallback : token;
   }

   /** Reattach NPCs that were spawned before the saved action index. */
   public void restoreNpcEntities() {
      String prefix = "lua_" + getId() + "_";
      Map<String, Location> spawnedPositions = new HashMap<>();
      int completed = Math.min(mainFlow.getActionIndex(), mainFlow.getActionsAmount());
      for (int i = 0; i < completed; i++) {
         var action = mainFlow.getActions().get(i);
         if (action instanceof PositionEntityAction<?> spawn) {
            String referenceId = spawn.getCharacter().getReferenceId();
            if (referenceId.startsWith(prefix)) spawnedPositions.put(referenceId, spawn.getTargetPosition());
         } else if (action instanceof RemoveEntityAction<?> remove) {
            spawnedPositions.remove(remove.getCharacter().getReferenceId());
         }
      }
      story.createNpcCharacters().values().forEach(character -> {
         String referenceId = character.getReferenceId();
         var controller = env.server.getEntityRepository().get(character);
         Location position = controller == null ? null : controller.getLastRegisteredPos();
         if (position == null) position = spawnedPositions.get(referenceId);
         if (position == null) return;
         var state = getRepository().getOrCreate(character);
         state.setPosition(position);
         state.markForReposition();
         getRepository().getOrCreate(character, true);
         if (controller == null) Storytelling.LOG.info("Restored Lua NPC {} from the last completed spawn", referenceId);
      });
   }
}
