package com.storyteam.storytelling.script.story;

import com.storyteam.storytelling.script.performer.builder.ScriptPerformerBuilder;
import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.api.events.EventType;
import com.storyteam.storytelling.script.performer.action.WaitPlayerPositionAction;
import com.storyteam.storytelling.script.performer.action.WaitPlayerAreaAction;
import com.storyteam.storytelling.script.performer.report.HelpReportBuilder;
import com.storyteam.storytelling.script.performer.action.BlockArea;
import com.storyteam.storytelling.script.performer.action.ScriptPerformerAction;
import com.storyteam.storytelling.script.performer.action.behaviour.EntityPathfinderAction;
import com.storyteam.storytelling.script.story.characters.Character;
import com.storyteam.storytelling.script.story.npc.ScriptNpcEntity;
import com.storyteam.storytelling.script.story.npc.NpcMoveTogetherAction;
import com.storyteam.storytelling.script.story.npc.NpcWorldInteraction;
import com.storyteam.storytelling.script.story.camera.NpcCameraFlightAction;
import com.storyteam.storytelling.script.story.camera.CameraShotAction;
import com.storyteam.storytelling.net.PacketLuaChoiceScreen;
import com.storyteam.storytelling.net.PacketStoryHud;
import com.storyteam.storytelling.system._core.st_cutscene.STCutsceneData;
import com.storyteam.storytelling.system._core.st_cutscene.ServersideCutsceneHandler;
import com.storyteam.storytelling.script.story.EntityRepository;
import com.storyteam.storytelling.script.story.LuaStoryCompiler.Type;
import com.storyteam.storytelling.script.story.LuaStoryCompiler.Step;
import com.storyteam.storytelling.script.story.LuaStoryCompiler.NpcSpec;
import com.storyteam.storytelling.script.story.LuaStoryCompiler.PositionSpec;
import com.storyteam.storytelling.util.ScriptUtils;
import com.storyteam.storytelling.util.world.Location;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.registries.ForgeRegistries;
import org.zeith.hammerlib.net.Network;

/** Loads a Lua story into the existing Java performer without exposing Minecraft internals to Lua. */
public final class LuaStory {
   private final int id;
   private final Map<String, List<Step>> parts;
   private final Map<String, NpcSpec> npcs;
   private final String fingerprint;

   private LuaStory(LuaStoryCompiler.Definition plan) {
      this.id = plan.id();
      this.parts = plan.parts();
      this.npcs = plan.npcs();
      this.fingerprint = LuaCheckpoint.fingerprint(plan);
   }

   public int id() {
      return id;
   }

   /** Identifies the parsed action sequence, independent of comments and whitespace in Lua. */
   public String fingerprint() {
      return fingerprint;
   }

   public boolean hasPart(String name) {
      return parts.containsKey(name);
   }

   /** Parallel branches contain only checkpointed waits and non-consuming flag reads. */
   boolean isParallelSafePart(String name) {
      List<Step> steps = parts.get(name);
      return steps != null && !steps.isEmpty() && steps.stream().allMatch(step ->
         step.type() == Type.WAIT_TICKS || step.type() == Type.WAIT_FLAG
            || step.type() == Type.WAIT_F8 || step.type() == Type.WAIT_CHAT);
   }

   public Map<String, Character<?>> createNpcCharacters() {
      Map<String, Character<?>> characters = new LinkedHashMap<>();
      Map<String, EntityType<?>> types = new LinkedHashMap<>();
      // Validate every declaration before replacing any globally registered character.
      npcs.forEach((key, npc) -> {
         ResourceLocation typeId = ResourceLocation.tryParse(npc.type());
         EntityType<?> type = typeId == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(typeId);
         if (type == null) {
            throw new IllegalArgumentException("Unknown NPC entity type " + npc.type() + " in Lua story " + id);
         }
         String referenceId = "lua_" + id + "_" + key;
         Character<?> character = Character.getById(referenceId);
         if (character != null && character.getType() != type) {
            throw new IllegalStateException("NPC " + referenceId + " changed entity type while a world is loaded");
         }
         types.put(key, type);
      });
      npcs.forEach((key, npc) -> {
         EntityType<?> type = types.get(key);
         String referenceId = "lua_" + id + "_" + key;
         Character<?> character = Character.getById(referenceId);
         if (character == null || !npc.name().equals(character.getName())) {
            if (npc.model() != null) {
               @SuppressWarnings("unchecked") EntityType<ScriptNpcEntity> npcType = (EntityType<ScriptNpcEntity>) type;
               character = Character.builder(referenceId, npcType).name(npc.name())
                  .onCreatedFresh(entity -> {
                     entity.model(npc.model());
                     entity.hitbox(npc.width(), npc.height());
                  }).build();
            } else {
               character = Character.builder(referenceId, type).name(npc.name()).build();
            }
         }
         if (npc.model() != null) {
            character.onCreatedFresh.clear();
            character.onCreatedFresh.add(entity -> {
               if (entity instanceof ScriptNpcEntity scriptNpc) {
                  scriptNpc.model(npc.model());
                  scriptNpc.hitbox(npc.width(), npc.height());
               }
            });
         }
         characters.put(key, character);
      });
      return Map.copyOf(characters);
   }

   public void refreshNpcEntities(EntityRepository repository) {
      Map<String, Character<?>> characters = createNpcCharacters();
      npcs.forEach((key, npc) -> {
         Entity entity = repository.getEntity(characters.get(key));
         if (entity == null) return;
         entity.setCustomName(Component.literal(npc.name()));
         if (entity instanceof ScriptNpcEntity scriptNpc) {
            if (npc.model() != null) {
               scriptNpc.model(npc.model());
               scriptNpc.hitbox(npc.width(), npc.height());
            }
         }
      });
   }

   public void appendTo(ScriptPerformerBuilder builder, String name) {
      appendTo(builder, name, createNpcCharacters());
   }

   public void appendTo(ScriptPerformerBuilder builder, String name, Map<String, Character<?>> characters) {
      List<Step> steps = parts.get(name);
      if (steps == null) {
         throw new IllegalArgumentException("Lua story " + id + " has no part " + name);
      }
      for (Step step : steps) {
         switch (step.type()) {
            case SPEAKER -> {
               String icon = step.arguments() == null ? null : step.arguments()[0];
               if (icon == null) {
                  icon = npcs.values().stream()
                     .filter(npc -> npc.model() != null && npc.name().equals(step.text()))
                     .map(npc -> "glb:" + npc.model()).findFirst().orElse(null);
               }
               Integer nameColor = step.speakerNameColor();
               if (nameColor != null) {
                  if (icon == null) builder.thenSetSpeechEntity(step.speaker(), step.text(), nameColor);
                  else builder.thenSetSpeechEntity(step.speaker(), step.text(), nameColor, icon);
               } else if (icon == null) builder.thenSetSpeechEntity(step.speaker(), step.text());
               else builder.thenSetSpeechEntity(step.speaker(), step.text(), icon);
            }
            case SPEECH -> builder.thenTimedSpeechMessage(step.speaker(), step.text(), 2);
            case WARNING -> builder.sendWebWarning(step.text());
            case HINT -> builder.thenRun(() -> {
               ServerPlayer player = ScriptUtils.getPlayer();
               if (player != null) Network.sendTo(player, new PacketStoryHud(true, step.text(), step.speaker()));
            });
            case ANCHOR -> builder.saveState(step.text());
            case WAIT_F8 -> builder.thenWaitForF8();
            case WAIT_TICKS -> builder.thenDelay(step.speaker());
            case PARALLEL_START -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean started;
               @Override public void tick() {
                  if (!started) {
                     ((LuaScriptInstance) script).startParallelBranch(step.text());
                     started = true;
                  }
               }
               @Override public boolean isDone() { return started; }
               @Override public void reset() { started = false; }
            });
            case PARALLEL_JOIN -> builder.append(performer -> new ScriptPerformerAction(performer) {
               @Override public boolean isDone() {
                  LuaScriptInstance lua = (LuaScriptInstance) script;
                  for (String key : step.arguments()) if (!lua.isParallelBranchDone(key)) return false;
                  return true;
               }
               @Override public HelpReportBuilder gatherHelpReport(HelpReportBuilder builder) {
                  return builder.append("Ожидание завершения параллельных веток");
               }
            });
            case WAIT_CHAT -> builder.thenWaitChatMessage(step.text());
            case WAIT_FLAG -> builder.thenWaitForFlag(step.text());
            case THINK -> builder.thenThink(step.text());
            case BLACKOUT -> builder.blackout(step.speaker());
            case FLASH -> builder.flash(step.speaker());
            case CAMERA_SHOT -> builder.append(performer -> new CameraShotAction(performer,
               Double.parseDouble(step.arguments()[0]), Double.parseDouble(step.arguments()[1]),
               Double.parseDouble(step.arguments()[2]), Float.parseFloat(step.arguments()[3]),
               Float.parseFloat(step.arguments()[4]), Integer.parseInt(step.arguments()[5])));
            case CAMERA_FLY_NPC -> builder.append(performer -> new NpcCameraFlightAction(performer,
               characters.get(step.text()), Integer.parseInt(step.arguments()[0]),
               Integer.parseInt(step.arguments()[1]), Double.parseDouble(step.arguments()[2])));
            case STORY_ENGINE -> builder.thenRun(() -> StoryEngineAdapter.invoke(step.operation(), step.arguments()));
            case WAIT_POS -> builder.append(p -> new WaitPlayerPositionAction(p, step.position().dimension(), step.position().x(),
               step.position().y(), step.position().z(), step.position().radius(), step.position().ignoreY()));
            case WAIT_AREA -> builder.append(p -> new WaitPlayerAreaAction(p, step.text(),
               BlockArea.between(Integer.parseInt(step.arguments()[0]), Integer.parseInt(step.arguments()[1]),
                  Integer.parseInt(step.arguments()[2]), Integer.parseInt(step.arguments()[3]),
                  Integer.parseInt(step.arguments()[4]), Integer.parseInt(step.arguments()[5]))));
            case TELEPORT_PLAYER -> builder.teleportPlayer(() -> teleportLocation(step.arguments()));
            case NPC_SPAWN -> {
               builder.positionEntity(characters.get(step.text()), () -> npcLocation(step.position()));
               NpcSpec spec = npcs.get(step.text());
               if (spec.model() != null) {
                  builder.thenRun(() -> {
                     Entity entity = characters.get(step.text()).repositoryEntity();
                     if (entity instanceof ScriptNpcEntity scriptNpc) {
                        scriptNpc.model(spec.model());
                        scriptNpc.hitbox(spec.width(), spec.height());
                     }
                  });
               }
            }
            case NPC_MOVE -> appendNpcPath(builder, characters.get(step.text()), step.position());
            case NPC_MOVE_TOGETHER -> {
               @SuppressWarnings("unchecked") Character<Mob> first = (Character<Mob>) characters.get(step.text());
               @SuppressWarnings("unchecked") Character<Mob> second = (Character<Mob>) characters.get(step.arguments()[0]);
               PositionSpec other = new PositionSpec(step.position().dimension(),
                  Double.parseDouble(step.arguments()[1]), Double.parseDouble(step.arguments()[2]),
                  Double.parseDouble(step.arguments()[3]), 0, false, Double.parseDouble(step.arguments()[4]));
               builder.append(performer -> new NpcMoveTogetherAction(performer, first, npcLocation(step.position()),
                  step.position().speed(), second, npcLocation(other), other.speed()));
            }
            case NPC_USE_BLOCK -> builder.thenRun(() -> NpcWorldInteraction.useBlock(
               characters.get(step.text()).repositoryEntity(),
               new BlockPos((int) step.position().x(), (int) step.position().y(), (int) step.position().z()),
               step.position().dimension()));
            case NPC_SET_LEVER -> builder.thenRun(() -> NpcWorldInteraction.setLever(
               characters.get(step.text()).repositoryEntity(),
               new BlockPos((int) step.position().x(), (int) step.position().y(), (int) step.position().z()),
               step.position().dimension(), Boolean.parseBoolean(step.arguments()[0])));
            case NPC_SET_DOOR -> builder.thenRun(() -> NpcWorldInteraction.setDoor(
               characters.get(step.text()).repositoryEntity(),
               new BlockPos((int) step.position().x(), (int) step.position().y(), (int) step.position().z()),
               step.position().dimension(), Boolean.parseBoolean(step.arguments()[0])));
            case NPC_SET_TRAPDOOR -> builder.thenRun(() -> NpcWorldInteraction.setTrapdoor(
               characters.get(step.text()).repositoryEntity(),
               new BlockPos((int) step.position().x(), (int) step.position().y(), (int) step.position().z()),
               step.position().dimension(), Boolean.parseBoolean(step.arguments()[0])));
            case NPC_TRY_USE_BLOCK, NPC_APPROACH_USE_BLOCK -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;
               private int waiting;
               private boolean approaching;
               private final Set<BlockPos> attemptedStands = new HashSet<>();
               private String marker() { return "lua.block." + performer.getActionIndex(this); }
               private void finish(boolean success) {
                  Entity npcEntity = characters.get(step.text()).repositoryEntity();
                  if (npcEntity instanceof ScriptNpcEntity npc) {
                     npc.walking(false);
                     if (approaching) {
                        var controller = script.env.server.getEntityRepository().get(characters.get(step.text()));
                        if (controller != null) controller.navigator.stop();
                     }
                  }
                  script.getFlags().set("lua.var." + step.arguments()[0], Boolean.toString(success));
                  script.getFlags().set(marker());
                  applied = true;
               }

               @Override public void tick() {
                  if (script.getFlags().has(marker())) { applied = true; return; }
                  Entity entity = characters.get(step.text()).repositoryEntity();
                  if (entity == null) {
                     if (++waiting > 200) finish(false);
                     return;
                  }
                  BlockPos block = new BlockPos((int) step.position().x(), (int) step.position().y(), (int) step.position().z());
                  if (step.type() == Type.NPC_APPROACH_USE_BLOCK && entity instanceof ScriptNpcEntity npc
                     && npc.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(block)) > 1.5 * 1.5) {
                     if (++waiting > 400) { finish(false); return; }
                     if (!approaching) {
                        if (!(npc.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
                        var controller = script.env.server.getEntityRepository().get(characters.get(step.text()));
                        if (controller == null) { finish(false); return; }
                        List<BlockPos> stands = new ArrayList<>();
                        for (int dy = -2; dy <= 1; dy++) {
                           for (int dx = -4; dx <= 4; dx++) {
                              for (int dz = -4; dz <= 4; dz++) {
                                 if (Math.abs(dx) + Math.abs(dz) < 1 || Math.abs(dx) + Math.abs(dz) > 5) continue;
                                 BlockPos pos = block.offset(dx, dy, dz);
                                 if (new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + npc.getEyeHeight(), pos.getZ() + 0.5)
                                    .distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(block)) > 1.5 * 1.5) continue;
                                 if (attemptedStands.contains(pos) || !level.hasChunkAt(pos)
                                    || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                                    || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                                    || level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()) continue;
                                 stands.add(pos);
                              }
                           }
                        }
                        stands.sort(java.util.Comparator
                           .comparingDouble((BlockPos pos) -> net.minecraft.world.phys.Vec3.atCenterOf(pos)
                              .distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(block)))
                           .thenComparingDouble(pos -> npc.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos))));
                        BlockPos selected = stands.isEmpty() ? null : stands.get(0);
                        if (selected == null) {
                           Storytelling.LOG.info("NPC could not find a reachable stand near block: story={}, npc={}, block={}, pos={}, candidates={}",
                              id, step.text(), block, npc.position(), stands.size());
                           finish(false);
                           return;
                        }
                        attemptedStands.add(selected);
                        controller.navigator.moveByPath(0.8f,
                           new Location(level.dimension(), selected.getX() + 0.5, selected.getY(), selected.getZ() + 0.5));
                        Storytelling.LOG.info("NPC approaching block: story={}, npc={}, stand={}, block={}", id, step.text(), selected, block);
                        npc.walking(true);
                        approaching = true;
                     } else {
                        var controller = script.env.server.getEntityRepository().get(characters.get(step.text()));
                        if (controller == null || controller.navigator.currentJob == null
                           || controller.navigator.currentJob.isStopped()) {
                           if (controller != null) controller.navigator.stop();
                           approaching = false;
                        }
                     }
                     return;
                  }
                  if (approaching && entity instanceof ScriptNpcEntity npc) {
                     var controller = script.env.server.getEntityRepository().get(characters.get(step.text()));
                     if (controller != null) controller.navigator.stop();
                  }
                  boolean success;
                  try {
                     NpcWorldInteraction.useBlock(entity,
                        block,
                        step.position().dimension());
                     success = true;
                  } catch (IllegalStateException failure) {
                     Storytelling.LOG.info("NPC block interaction failed: story={}, npc={}, reason={}", id, step.text(), failure.getMessage());
                     success = false;
                  }
                  finish(success);
               }

               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; waiting = 0; approaching = false; attemptedStands.clear(); }
            });
            case NPC_INTERACT -> builder.thenAwaitEntityClick(characters.get(step.text()));
            case NPC_REMOVE -> builder.removeEntity(characters.get(step.text()));
            case NPC_ANIMATION -> builder.thenRun(() -> {
               Entity entity = characters.get(step.text()).repositoryEntity();
               if (entity instanceof ScriptNpcEntity scriptNpc) scriptNpc.animation(step.arguments()[0], step.arguments()[1]);
            });
            case NPC_ANIMATION_LAYER -> builder.thenRun(() -> {
               Entity entity = characters.get(step.text()).repositoryEntity();
               if (entity instanceof ScriptNpcEntity scriptNpc) scriptNpc.playAnimationLayer(step.arguments()[0], step.arguments()[1]);
            });
            case NPC_ANIMATION_STOP -> builder.thenRun(() -> {
               Entity entity = characters.get(step.text()).repositoryEntity();
               if (entity instanceof ScriptNpcEntity scriptNpc) scriptNpc.stopAnimationLayer(step.arguments()[0]);
            });
            case NPC_LOOK -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;

               @Override public void tick() {
                  if (applied) return;
                  Entity entity = characters.get(step.text()).repositoryEntity();
                  if (entity == null) return;
                  if (!(entity instanceof ScriptNpcEntity scriptNpc)) {
                     throw new IllegalStateException("npc_look expected a model NPC: " + step.text());
                  }
                  scriptNpc.lookMode(step.arguments()[step.arguments().length - 1]);
                  if (step.arguments()[0].equals("player")) scriptNpc.lookAt(ScriptUtils.getPlayer());
                  else if (step.arguments()[0].equals("none")) scriptNpc.clearLook();
                  else scriptNpc.lookAt(Double.parseDouble(step.arguments()[0]),
                     Double.parseDouble(step.arguments()[1]), Double.parseDouble(step.arguments()[2]));
                  Storytelling.LOG.info("NPC look: story={}, npc={}, target={}", id, step.text(),
                     String.join(",", step.arguments()));
                  applied = true;
               }

               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; }
            });
            case VAR_SET -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;

               @Override public void tick() {
                  if (!applied) {
                     String scope = step.arguments()[1];
                     if (scope.equals("player") && ScriptUtils.getPlayer() == null) return;
                     if (scope.equals("script")) script.getFlags().set("lua.var." + step.text(), step.arguments()[0]);
                     else if (scope.equals("scene")) ((LuaScriptInstance) script).sceneVariables.set(step.text(), step.arguments()[0]);
                     else script.env.setVariable(scope, step.text(), step.arguments()[0], ScriptUtils.getPlayer());
                     applied = true;
                  }
               }

               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; }
            });
            case VAR_IF -> builder.append(performer -> new ScriptPerformerAction(performer) {
               @Override public void tick() {
                  String scope = step.arguments()[3];
                  if (scope.equals("player") && ScriptUtils.getPlayer() == null) return;
                  String current = scope.equals("script") ? script.getFlags().get("lua.var." + step.text())
                     : scope.equals("scene") ? ((LuaScriptInstance) script).sceneVariables.get(step.text())
                     : script.env.getVariable(scope, step.text(), ScriptUtils.getPlayer());
                  String destination = step.arguments()[0].equals(current) ? step.arguments()[1] : step.arguments()[2];
                  performer.gotoSavepoint(destination, true);
               }

               @Override public boolean isDone() { return false; }
            });
            case GOTO_ANCHOR -> builder.append(performer -> new ScriptPerformerAction(performer) {
               @Override public void tick() { performer.gotoSavepoint(step.text(), true); }
               @Override public boolean isDone() { return false; }
            });
            case SCENE_RESET -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;
               @Override public void tick() {
                  if (!applied) {
                     ((LuaScriptInstance) script).sceneVariables.getFlags().clear();
                     applied = true;
                  }
               }
               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; }
            });
            case NPC_STATE_MIGRATE -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;
               @Override public void tick() {
                  if (!applied) {
                     script.env.migrateNpcVariables(id, step.text(), step.arguments()[0]);
                     applied = true;
                  }
               }
               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; }
            });
            case CHOICE, CHOICE_IF, NPC_CHOICE -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean displayed;
               private boolean chosen;
               private final LuaChoiceSession display = new LuaChoiceSession();
               private String[] displayedLabels;
               private UUID owner;
               private ServerPlayer connectionPlayer;
               private boolean cameraInterrupted;
               private final int end = step.arguments().length - (step.type() == Type.NPC_CHOICE ? 1 : 0);
               private final NpcCameraFlightAction camera = step.type() == Type.NPC_CHOICE
                  ? new NpcCameraFlightAction(performer, characters.get(step.arguments()[end]), 40, 3.0, () -> chosen)
                  : null;
               private String marker() { return "lua.choice." + performer.getActionIndex(this); }
               private void closeScreen() {
                  UUID token = display.close();
                  displayedLabels = null;
                  if (token != null && connectionPlayer != null && onlineOwner() == connectionPlayer) {
                     Network.sendTo(connectionPlayer, PacketLuaChoiceScreen.close(id, performer.getActionIndex(this), token));
                  }
               }

               private ServerPlayer onlineOwner() {
                  return owner == null ? null : script.env.server.toMinecraftServer().getPlayerList().getPlayer(owner);
               }

               private int stride() { return step.type() == Type.CHOICE_IF ? 4 : 1; }
               private boolean visible(int offset) {
                  if (step.type() != Type.CHOICE_IF || step.arguments()[offset + 1].isEmpty()) return true;
                  String scope = step.arguments()[offset + 3];
                  ServerPlayer player = onlineOwner();
                  if (scope.equals("player") && player == null) return false;
                  String actual = scope.equals("script") ? script.getFlags().get("lua.var." + step.arguments()[offset + 1])
                     : script.env.getVariable(scope, step.arguments()[offset + 1], player);
                  return step.arguments()[offset + 2].equals(actual);
               }

               @Override public void tick() {
                  if (script.getFlags().has(marker())) chosen = true;
                  if (owner == null && !chosen) {
                     ServerPlayer first = ScriptUtils.getPlayer(script.env.server.toMinecraftServer());
                     if (first != null) owner = first.getUUID();
                  }
                  ServerPlayer player = onlineOwner();
                  if (connectionPlayer != null && connectionPlayer != player) {
                     closeScreen();
                     displayed = false;
                     // The old cutscene belongs to a disconnected client. The
                     // same choice can reopen without replaying the camera.
                     if (camera != null) {
                        camera.stop();
                        cameraInterrupted = true;
                     }
                  }
                  connectionPlayer = player;
                  if (player == null) return;
                  if (camera != null && !cameraInterrupted && (!chosen || displayed)) camera.tick();
                  if (chosen || displayed || camera != null && !cameraInterrupted && !camera.isHolding()) return;
                  String[] labels = new String[(end - 1) / stride()];
                  for (int i = 1; i < end; i += stride()) {
                     if (visible(i)) labels[(i - 1) / stride()] = step.arguments()[i];
                  }
                  displayedLabels = labels;
                  Network.sendTo(player, new PacketLuaChoiceScreen(id, performer.getActionIndex(this), display.open(),
                     step.arguments()[0], labels));
                  displayed = true;
               }

               @Override public <T> void handleEvent(EventType<T> type, T event) {
                  if (chosen || !displayed || connectionPlayer == null || onlineOwner() != connectionPlayer) return;
                  int index;
                  if (type == LuaScriptInstance.SCREEN_CHOICE && event instanceof LuaScriptInstance.ScreenChoice selection) {
                     index = selection.option();
                     if (!selection.sender().equals(owner) || !display.matches(selection.token()) || displayedLabels == null
                        || index < 1 || index > displayedLabels.length || displayedLabels[index - 1] == null) return;
                  } else if (type == LuaScriptInstance.CHOICE_CHAT && event instanceof LuaScriptInstance.ChoiceChat chat) {
                     if (!chat.sender().equals(owner)) return;
                     try { index = Integer.parseInt(chat.message().trim()); }
                     catch (NumberFormatException ignored) { return; }
                  } else return;
                  int offset = 1 + (index - 1) * stride();
                  if (index < 1 || index > (end - 1) / stride() || !visible(offset)) return;
                  script.getFlags().set("lua.var." + step.text(), Integer.toString(index));
                  script.getFlags().set(marker());
                  chosen = true;
               }

               @Override public boolean isDone() {
                  return chosen && (camera == null || cameraInterrupted || !displayed || camera.isDone());
               }

               @Override public HelpReportBuilder gatherHelpReport(HelpReportBuilder builder) {
                  if (chosen) return builder.append("Ответ получен");
                  if (displayed) {
                     if (displayedLabels != null) {
                        for (String label : displayedLabels) {
                           if (label != null) return builder.append("Ожидание ответа игрока");
                        }
                     }
                     return builder.append("В окне выбора нет доступных вариантов");
                  }
                  if (owner != null && onlineOwner() == null) return builder.append("Ожидание возвращения игрока");
                  if (camera != null && !cameraInterrupted && !camera.isHolding()) return builder.append("Ожидание камеры перед выбором");
                  return builder.append("Ожидание открытия окна выбора");
               }
               @Override public void stop() {
                  closeScreen();
                  if (camera != null) camera.stop();
               }
               @Override public void onScriptStop() { stop(); }
               @Override public void reset() {
                  closeScreen();
                  if (camera != null) camera.reset();
                  cameraInterrupted = false;
                  owner = null;
                  connectionPlayer = null;
                  displayed = false;
                  chosen = false;
               }
            });
            case PLAY_SOUND -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;
               private String marker() { return "lua.action." + performer.getActionIndex(this); }
               @Override public void tick() {
                  if (script.getFlags().has(marker())) { applied = true; return; }
                  ServerPlayer player = ScriptUtils.getPlayer();
                  if (player == null) return;
                  SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(step.text()));
                  if (sound == null) throw new IllegalArgumentException("Unknown sound: " + step.text());
                  player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), sound,
                     SoundSource.MASTER, Float.parseFloat(step.arguments()[0]), Float.parseFloat(step.arguments()[1]));
                  script.getFlags().set(marker());
                  applied = true;
               }
               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; }
            });
            case GIVE_ITEM -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;
               private String marker() { return "lua.action." + performer.getActionIndex(this); }
               @Override public void tick() {
                  if (script.getFlags().has(marker())) { applied = true; return; }
                  ServerPlayer player = ScriptUtils.getPlayer();
                  if (player == null) return;
                  LuaScriptInstance lua = (LuaScriptInstance) script;
                  int actionIndex = performer.getActionIndex(this);
                  if (LuaItemReceipts.has(player.getPersistentData(), lua.runToken, actionIndex)) {
                     script.getFlags().set(marker());
                     applied = true;
                     return;
                  }
                  Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(step.text()));
                  if (item == null) throw new IllegalArgumentException("Unknown item: " + step.text());
                  ItemStack stack = new ItemStack(item, Integer.parseInt(step.arguments()[0]));
                  player.getInventory().add(stack);
                  if (!stack.isEmpty()) player.drop(stack, false);
                  LuaItemReceipts.record(player.getPersistentData(), lua.runToken, actionIndex);
                  player.server.getPlayerList().saveAll();
                  script.getFlags().set(marker());
                  applied = true;
               }
               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; }
            });
            case WAIT_ITEM -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean found;
               @Override public void tick() {
                  ServerPlayer player = ScriptUtils.getPlayer();
                  if (player == null) return;
                  Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(step.text()));
                  if (item == null) throw new IllegalArgumentException("Unknown item: " + step.text());
                  int count = 0;
                  for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                     ItemStack stack = player.getInventory().getItem(slot);
                     if (stack.is(item)) count += stack.getCount();
                  }
                  found = count >= Integer.parseInt(step.arguments()[0]);
               }
               @Override public boolean isDone() { return found; }
               @Override public void reset() { found = false; }

               @Override
               public HelpReportBuilder gatherHelpReport(HelpReportBuilder builder) {
                  Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(step.text()));
                  String name = item == null ? step.text() : item.getDescription().getString() + " (" + step.text() + ")";
                  return builder.append("Ожидание предмета в инвентаре")
                     .append(name + " ×" + step.arguments()[0]);
               }
            });
            case PARTICLE, PARTICLE_HERE -> builder.append(performer -> new ScriptPerformerAction(performer) {
               private boolean applied;
               private boolean warned;
               private String marker() { return "lua.action." + performer.getActionIndex(this); }
               @Override public void tick() {
                  if (script.getFlags().has(marker())) { applied = true; return; }
                  ServerPlayer player = ScriptUtils.getPlayer();
                  if (player == null) return;
                  ParticleType<?> type = ForgeRegistries.PARTICLE_TYPES.getValue(new ResourceLocation(step.text()));
                  if (!(type instanceof SimpleParticleType simple)) {
                     throw new IllegalArgumentException("Particle must be a registered simple particle: " + step.text());
                  }
                  net.minecraft.world.phys.Vec3 point = step.type() == Type.PARTICLE_HERE
                     ? player.getEyePosition().add(player.getLookAngle().scale(2.0))
                     : new net.minecraft.world.phys.Vec3(Double.parseDouble(step.arguments()[0]),
                        Double.parseDouble(step.arguments()[1]), Double.parseDouble(step.arguments()[2]));
                  int count = Integer.parseInt(step.arguments()[3]);
                  if (!player.serverLevel().sendParticles(player, simple, true, point.x, point.y, point.z,
                     count, 0.3, 0.3, 0.3, 0.02)) {
                     if (!warned) {
                        Storytelling.LOG.warn("Lua particle waiting for player to come within 512 blocks: story={}, point={}, player={}",
                           id, point, player.position());
                        warned = true;
                     }
                     return;
                  }
                  script.getFlags().set(marker());
                  applied = true;
               }
               @Override public boolean isDone() { return applied; }
               @Override public void reset() { applied = false; warned = false; }
            });
         }
      }
   }

   public static Path storyDirectory() {
      return StoryWorkspace.scripts();
   }

   /** Creates an empty authoring directory. Existing user scenarios are left untouched. */
   public static void initializeStoryDirectory(Path directory) throws IOException {
      Files.createDirectories(directory);
   }

   static LuaStorySources sources() {
      return new LuaStorySources(id -> ResourceLocation.tryParse(id) != null, Storytelling.MODID + ":script_npc");
   }

   static LuaStory fromSource(LuaStorySources.Entry entry) {
      return new LuaStory(entry.definition());
   }

   public static LuaStory load(Path file) {
      return fromSource(sources().read(file));
   }

   public static LuaStory parse(String source, String label) {
      return new LuaStory(sources().compile(source, label, null));
   }

   private static Location teleportLocation(String[] values) {
      ServerPlayer player = ScriptUtils.getPlayer();
      float yaw = values[4] == null ? player.getYRot() : Float.parseFloat(values[4]);
      float pitch = values[5] == null ? player.getXRot() : Float.parseFloat(values[5]);
      ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(values[3]));
      return new Location(dimension, Double.parseDouble(values[0]), Double.parseDouble(values[1]), Double.parseDouble(values[2]), yaw, pitch);
   }

   private static Location npcLocation(PositionSpec position) {
      ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(position.dimension()));
      return new Location(dimension, position.x(), position.y(), position.z());
   }

   @SuppressWarnings("unchecked")
   private static void appendNpcPath(ScriptPerformerBuilder builder, Character<?> character, PositionSpec position) {
      // Story NPCs that can walk use Mob navigation, which follows terrain and handles steps.
      Character<Mob> walkingNpc = (Character<Mob>) character;
      builder.append(performer -> new EntityPathfinderAction<>(performer, walkingNpc, position.speed(),
         () -> List.of(npcLocation(position))));
   }

}
