package com.storyteam.storytelling.script.story;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable boundary between the Lua frontend, the checkpoint format and the runtime adapter. */
record LuaStoryPlan(int id, Map<String, List<Step>> parts, Map<String, NpcSpec> npcs) {
   LuaStoryPlan {
      Map<String, List<Step>> frozen = new LinkedHashMap<>();
      parts.forEach((name, actions) -> frozen.put(name, List.copyOf(actions)));
      parts = Map.copyOf(frozen);
      npcs = Map.copyOf(npcs);
   }

   boolean hasPart(String name) {
      return parts.containsKey(name);
   }

   List<Step> requirePart(String name) {
      List<Step> steps = parts.get(name);
      if (steps == null) throw new IllegalArgumentException("Lua story " + id + " has no part " + name);
      return steps;
   }

   boolean isParallelSafePart(String name) {
      return isParallelSafePart(name, parts.get(name));
   }

   static boolean isParallelSafePart(String name, List<Step> steps) {
      return !name.equals("main") && !name.equals("setup") && steps != null && !steps.isEmpty()
         && steps.stream().allMatch(step -> step.type().allowsParallelBranch());
   }

   enum Type {
      SPEAKER, SPEECH, WARNING, HINT, ANCHOR,
      WAIT_F8, WAIT_TICKS, PARALLEL_START, PARALLEL_JOIN, WAIT_CHAT,
      WAIT_FLAG, WAIT_ITEM, THINK, BLACKOUT, FLASH,
      CAMERA_SHOT, CAMERA_FLY_NPC, STORY_ENGINE, WAIT_POS, WAIT_AREA,
      TELEPORT_PLAYER, NPC_SPAWN, NPC_MOVE, NPC_MOVE_TOGETHER, NPC_USE_BLOCK,
      NPC_SET_LEVER, NPC_SET_DOOR, NPC_SET_TRAPDOOR, NPC_TRY_USE_BLOCK, NPC_APPROACH_USE_BLOCK,
      NPC_INTERACT, NPC_REMOVE, NPC_ANIMATION, NPC_ANIMATION_LAYER, NPC_ANIMATION_STOP,
      NPC_LOOK, VAR_SET, VAR_IF, GOTO_ANCHOR, SCENE_RESET,
      NPC_STATE_MIGRATE, CHOICE, CHOICE_IF, NPC_CHOICE, PLAY_SOUND,
      GIVE_ITEM, PARTICLE, PARTICLE_HERE
      ;

      boolean allowsParallelBranch() {
         return this == WAIT_TICKS || this == WAIT_FLAG || this == WAIT_F8 || this == WAIT_CHAT;
      }
   }
   record NpcSpec(String type, String name, String model, float width, float height) { }
   record PositionSpec(String dimension, double x, double y, double z, double radius, boolean ignoreY, double speed) {
      PositionSpec(String dimension, double x, double y, double z, double radius, boolean ignoreY) {
         this(dimension, x, y, z, radius, ignoreY, 0);
      }
   }
   record Step(Type type, int speaker, String text, QuestOperation operation, String[] arguments, PositionSpec position) {
      Step {
         arguments = arguments == null ? null : arguments.clone();
      }

      @Override public String[] arguments() {
         return arguments == null ? null : arguments.clone();
      }

      int argumentCount() {
         return arguments == null ? 0 : arguments.length;
      }

      String argument(int index) {
         return arguments[index];
      }

      Step(Type type, int speaker, String text) {
         this(type, speaker, text, null, null, null);
      }

      Step(Type type, int speaker, String text, QuestOperation operation, String[] arguments) {
         this(type, speaker, text, operation, arguments, null);
      }

      Step(Type type, int speaker, String text, PositionSpec position) {
         this(type, speaker, text, null, null, position);
      }

      Integer speakerNameColor() {
         return type == Type.SPEAKER && arguments != null && arguments.length > 1
            ? Integer.parseInt(arguments[1].substring(1), 16) : null;
      }
   }

}
