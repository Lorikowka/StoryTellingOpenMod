package com.storyteam.storytelling.script.story;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.LoadState;
import org.luaj.vm2.lib.BaseLib;
import org.luaj.vm2.lib.MathLib;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

/** Converts Lua into an action plan without a game server or a performer. */
public final class LuaStoryCompiler {
   record Definition(int id, Map<String, List<Step>> parts, Map<String, NpcSpec> npcs) { }

   static final int MAX_SOURCE_BYTES = 1024 * 1024;
   private static final int MAX_MODULE_BYTES = 2 * 1024 * 1024;
   private static final int MAX_INSTRUCTIONS = 1_000_000;
   private static final int MAX_CALL_DEPTH = 96;
   private static final long MAX_NANOS = TimeUnit.SECONDS.toNanos(2);

   private LuaStoryCompiler() { }

   /** The installed hook is private to the host; scripts never receive the debug library. */
   static final class Budget extends DebugLib {
      private final LongSupplier clock;
      private final long started;
      private final long maxNanos;
      private final int maxInstructions;
      private final int maxModuleBytes;
      private int instructions;
      private int moduleBytes;
      private int callDepth;
      private String chunk;

      Budget(int maxInstructions, long maxNanos, int maxModuleBytes, LongSupplier clock) {
         if (maxInstructions < 1 || maxNanos < 1 || maxModuleBytes < 0) {
            throw new IllegalArgumentException("Invalid Lua compilation budget");
         }
         this.maxInstructions = maxInstructions;
         this.maxNanos = maxNanos;
         this.maxModuleBytes = maxModuleBytes;
         this.clock = clock;
         this.started = clock.getAsLong();
      }

      void checkTime() {
         if (clock.getAsLong() - started >= maxNanos) abort("time budget exceeded");
      }

      void chargeModule(int bytes, String name) {
         if (bytes > maxModuleBytes - moduleBytes) {
            abort("total module source budget exceeded while reading " + name);
         }
         moduleBytes += bytes;
         checkTime();
      }

      LuaValue evaluate(Globals globals, String source, String label) {
         String previous = chunk;
         chunk = label;
         try {
            checkTime();
            LuaValue code = globals.load(source, label);
            checkTime();
            LuaValue result = code.call();
            checkTime();
            return result;
         } finally {
            chunk = previous;
         }
      }

      @Override public void onCall(LuaFunction function) {
         super.onCall(function);
         callDepth++;
      }

      @Override public void onCall(LuaClosure closure, Varargs args, LuaValue[] stack) {
         super.onCall(closure, args, stack);
         callDepth++;
      }

      @Override public void onReturn() {
         callDepth--;
         super.onReturn();
      }

      @Override public void onInstruction(int pc, Varargs args, int top) {
         if (instructions >= maxInstructions) abort("instruction budget exceeded");
         if (callDepth > MAX_CALL_DEPTH) abort("call depth limit exceeded");
         // Check the deadline periodically and at chunk/module boundaries.
         if ((instructions++ & 1023) == 0) checkTime();
         super.onInstruction(pc, args, top);
      }

      private void abort(String reason) {
         throw new BudgetExceeded("Lua " + reason + (chunk == null ? "" : " in " + chunk));
      }
   }

   /** Private control flow only: Lua pcall catches Exception, so it cannot hide this abort. */
   private static final class BudgetExceeded extends Error {
      BudgetExceeded(String detail) {
         super(detail, null, false, false);
      }
   }

   /** Validate editor input without creating a runtime story instance. */
   public static int validate(String source, String label, Predicate<String> validResourceId, String defaultNpcType) {
      return compile(source, label, null, validResourceId, defaultNpcType).id();
   }

   static Definition compile(String source, String label, Path moduleRoot,
                             Predicate<String> validResourceId, String defaultNpcType) {
      return compile(source, label, moduleRoot, validResourceId, defaultNpcType,
         new Budget(MAX_INSTRUCTIONS, MAX_NANOS, MAX_MODULE_BYTES, System::nanoTime));
   }

   static Definition compile(String source, String label, Path moduleRoot,
                             Predicate<String> validResourceId, String defaultNpcType, Budget budget) {
      if (source.length() > MAX_SOURCE_BYTES || source.getBytes(StandardCharsets.UTF_8).length > MAX_SOURCE_BYTES) {
         throw new IllegalArgumentException("Invalid Lua story " + label + ": source exceeds 1 MiB");
      }
      Builder builder = new Builder(label, validResourceId, defaultNpcType);
      Globals globals = new Globals();
      globals.load(new BaseLib());
      globals.load(new PackageLib());
      globals.load(new TableLib());
      globals.load(new StringLib());
      globals.load(new MathLib());
      LoadState.install(globals);
      LuaC.install(globals);
      globals.load(budget);
      globals.set("debug", LuaValue.NIL);
      globals.set("require", moduleRoot == null ? LuaValue.NIL : new LuaStoryModules(moduleRoot, globals, budget));
      globals.set("package", LuaValue.NIL);
      globals.set("dofile", LuaValue.NIL);
      globals.set("loadfile", LuaValue.NIL);
      globals.set("story", new OneArgFunction() {
         @Override public LuaValue call(LuaValue id) { builder.story(id.checkint()); return NIL; }
      });
      globals.set("part", new OneArgFunction() {
         @Override public LuaValue call(LuaValue name) { builder.part(name.checkjstring()); return NIL; }
      });
      globals.set("scene_reset", new ZeroArgFunction() {
         @Override public LuaValue call() { builder.add(new Step(Type.SCENE_RESET, 0, "")); return NIL; }
      });
      globals.set("anchor", new OneArgFunction() {
         @Override public LuaValue call(LuaValue name) { builder.anchor(nonempty(name)); return NIL; }
      });
      globals.set("var_set", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 2 && args.narg() != 3) throw new IllegalArgumentException("var_set(name, value, [scope]) expected");
            builder.variableSet(nonempty(args.arg(1)), args.arg(2), args.narg() == 3 ? nonempty(args.arg(3)) : "script");
            return NIL;
         }
      });
      globals.set("var_if", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 4 && args.narg() != 5) {
               throw new IllegalArgumentException("var_if(name, value, yes_anchor, no_anchor, [scope]) expects 4 or 5 arguments");
            }
            builder.variableIf(nonempty(args.arg(1)), args.arg(2), nonempty(args.arg(3)), nonempty(args.arg(4)),
               args.narg() == 5 ? nonempty(args.arg(5)) : "script");
            return NIL;
         }
      });
      globals.set("goto_anchor", new OneArgFunction() {
         @Override public LuaValue call(LuaValue name) { builder.gotoAnchor(nonempty(name)); return NIL; }
      });
      globals.set("choice", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 4 || args.narg() > 8) {
               throw new IllegalArgumentException("choice(name, prompt, option1, option2, ...) needs 2–6 options");
            }
            String[] values = new String[args.narg() - 1];
            for (int i = 2; i <= args.narg(); i++) values[i - 2] = nonempty(args.arg(i));
            builder.choice(nonempty(args.arg(1)), values, null);
            return NIL;
         }
      });
      globals.set("npc_choice", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 5 || args.narg() > 9) {
               throw new IllegalArgumentException("npc_choice(npc, name, prompt, option1, option2, ...) needs 2–6 options");
            }
            String key = nonempty(args.arg(1));
            String[] values = new String[args.narg() - 2];
            for (int i = 3; i <= args.narg(); i++) values[i - 3] = nonempty(args.arg(i));
            builder.choice(nonempty(args.arg(2)), values, key);
            return NIL;
         }
      });
      globals.set("choice_if", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 4 || args.narg() > 8) {
               throw new IllegalArgumentException("choice_if(name, prompt, option1, option2, ...) needs 2–6 option tables");
            }
            String[] values = new String[1 + (args.narg() - 2) * 4];
            values[0] = nonempty(args.arg(2));
            boolean unconditional = false;
            for (int i = 3; i <= args.narg(); i++) {
               LuaValue option = args.arg(i).checktable();
               int offset = 1 + (i - 3) * 4;
               values[offset] = nonempty(option.get("text"));
               LuaValue condition = option.get("when");
               values[offset + 1] = condition.isnil() ? "" : nonempty(condition);
               values[offset + 2] = condition.isnil() ? "" : nonempty(option.get("equals"));
               values[offset + 3] = condition.isnil() ? "script" :
                  (option.get("scope").isnil() ? "script" : nonempty(option.get("scope")));
               if (condition.isnil()) unconditional = true;
            }
            if (!unconditional) throw new IllegalArgumentException("choice_if needs at least one unconditional option");
            builder.choiceIf(nonempty(args.arg(1)), values);
            return NIL;
         }
      });
      globals.set("play_sound", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.narg() > 3) throw new IllegalArgumentException("play_sound(id, [volume], [pitch]) expected");
            String id = nonempty(args.arg(1));
            float volume = args.narg() >= 2 ? (float) args.arg(2).checkdouble() : 1f;
            float pitch = args.narg() == 3 ? (float) args.arg(3).checkdouble() : 1f;
            builder.playSound(id, volume, pitch);
            return NIL;
         }
      });
      globals.set("give_item", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.narg() > 2) throw new IllegalArgumentException("give_item(id, [count]) expected");
            builder.giveItem(nonempty(args.arg(1)), args.narg() == 2 ? args.arg(2).checkint() : 1);
            return NIL;
         }
      });
      globals.set("wait_item", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.narg() > 2) throw new IllegalArgumentException("wait_item(id, [count]) expected");
            builder.waitItem(nonempty(args.arg(1)), args.narg() == 2 ? args.arg(2).checkint() : 1);
            return NIL;
         }
      });
      globals.set("spawn_particle", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5) throw new IllegalArgumentException("spawn_particle(id, x, y, z, count) expected");
            builder.particle(nonempty(args.arg(1)), args.arg(2).checkdouble(), args.arg(3).checkdouble(),
               args.arg(4).checkdouble(), args.arg(5).checkint());
            return NIL;
         }
      });
      globals.set("spawn_particle_here", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 2) throw new IllegalArgumentException("spawn_particle_here(id, count) expected");
            builder.particleHere(nonempty(args.arg(1)), args.arg(2).checkint());
            return NIL;
         }
      });
      globals.set("npc", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() == 3) {
               builder.npc(nonempty(args.arg(1)), nonempty(args.arg(2)), nonempty(args.arg(3)));
               return NIL;
            }
            if (args.narg() != 1 || !args.arg(1).istable()) {
               throw new IllegalArgumentException("npc{key=..., model=..., name=...} or npc(key, type, name) expected");
            }
            LuaTable spec = args.arg(1).checktable();
            String key = nonempty(spec.get("key"));
            String name = nonempty(spec.get("name"));
            LuaValue model = spec.get("model");
            LuaValue type = spec.get("type");
            if (model.isnil() == type.isnil()) {
               throw new IllegalArgumentException("NPC object requires exactly one of model or type: " + key);
            }
            if (!model.isnil()) {
               builder.npcModel(key, nonempty(model), name);
               LuaValue width = spec.get("width");
               LuaValue height = spec.get("height");
               if (!width.isnil() || !height.isnil()) {
                  builder.npcHitbox(key, width.isnil() ? 0.6f : (float) width.checkdouble(),
                     height.isnil() ? 1.8f : (float) height.checkdouble());
               }
            } else {
               if (!spec.get("width").isnil() || !spec.get("height").isnil()) {
                  throw new IllegalArgumentException("Custom hitbox requires a glTF model: " + key);
               }
               builder.npc(key, nonempty(type), name);
            }
            String nameColor = optionalNameColor(spec.get("name_color"));
            if (nameColor != null) builder.npcNameColors.put(key, nameColor);
            LuaTable object = new LuaTable();
            object.set("key", LuaValue.valueOf(key));
            object.set("name", LuaValue.valueOf(name));
            if (nameColor != null) object.set("name_color", LuaValue.valueOf(nameColor));
            bindNpcMethod(globals, object, key, "spawn", "npc_spawn");
            bindNpcMethod(globals, object, key, "move", "npc_move");
            bindNpcMethod(globals, object, key, "look", "npc_look");
            bindNpcMethod(globals, object, key, "animate", "npc_animation");
            bindNpcMethod(globals, object, key, "animate_layer", "npc_animation_layer");
            bindNpcMethod(globals, object, key, "stop_animation", "npc_animation_stop");
            bindNpcMethod(globals, object, key, "use_block", "npc_approach_use_block");
            bindNpcMethod(globals, object, key, "try_use_block", "npc_try_use_block");
            bindNpcMethod(globals, object, key, "set_lever", "npc_set_lever");
            bindNpcMethod(globals, object, key, "set_door", "npc_set_door");
            bindNpcMethod(globals, object, key, "set_trapdoor", "npc_set_trapdoor");
            bindNpcMethod(globals, object, key, "wait_interact", "npc_wait_interact");
            bindNpcMethod(globals, object, key, "remove", "npc_remove");
            bindNpcMethod(globals, object, key, "camera", "camera_fly_npc");
            object.set("speaker", new VarArgFunction() {
               @Override public Varargs invoke(Varargs call) {
                  if (call.narg() != 2 || call.arg(1) != object) {
                     throw new IllegalArgumentException("npc:speaker(id) expected");
                  }
                  return globals.get("speaker_npc").call(call.arg(2), LuaValue.valueOf(key));
               }
            });
            object.set("state_set", new VarArgFunction() {
               @Override public Varargs invoke(Varargs call) {
                  if (call.narg() != 3 || call.arg(1) != object) {
                     throw new IllegalArgumentException("npc:state_set(name, value) expected");
                  }
                  builder.variableSet(nonempty(call.arg(2)), call.arg(3), "npc:" + key);
                  return NIL;
               }
            });
            object.set("state_if", new VarArgFunction() {
               @Override public Varargs invoke(Varargs call) {
                  if (call.narg() != 5 || call.arg(1) != object) {
                     throw new IllegalArgumentException("npc:state_if(name, value, yes_anchor, no_anchor) expected");
                  }
                  builder.variableIf(nonempty(call.arg(2)), call.arg(3), nonempty(call.arg(4)),
                     nonempty(call.arg(5)), "npc:" + key);
                  return NIL;
               }
            });
            return object;
         }
      });
      globals.set("npc_instance", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if ((args.narg() != 2 && args.narg() != 3) || !args.arg(1).istable()) {
               throw new IllegalArgumentException("npc_instance(template, key, [name]) expected");
            }
            LuaTable template = args.arg(1).checktable();
            LuaTable spec = new LuaTable();
            for (String field : new String[] {"model", "type", "name", "width", "height", "name_color"}) {
               LuaValue value = template.get(field);
               if (!value.isnil()) spec.set(field, value);
            }
            spec.set("key", LuaValue.valueOf(nonempty(args.arg(2))));
            if (args.narg() == 3) spec.set("name", LuaValue.valueOf(nonempty(args.arg(3))));
            return globals.get("npc").call(spec);
         }
      });
      globals.set("npc_state_migrate", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue oldKey, LuaValue newKey) {
            builder.npcStateMigrate(nonempty(oldKey), nonempty(newKey));
            return NIL;
         }
      });
      globals.set("npc_model", new ThreeArgFunction() {
         @Override public LuaValue call(LuaValue key, LuaValue model, LuaValue name) {
            builder.npcModel(nonempty(key), nonempty(model), nonempty(name));
            return NIL;
         }
      });
      globals.set("npc_hitbox", new ThreeArgFunction() {
         @Override public LuaValue call(LuaValue key, LuaValue width, LuaValue height) {
            builder.npcHitbox(nonempty(key), (float) width.checkdouble(), (float) height.checkdouble());
            return NIL;
         }
      });
      globals.set("npc_animation", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 2 && args.narg() != 3) {
               throw new IllegalArgumentException("npc_animation(key, clip, [mode]) expects 2 or 3 arguments");
            }
            String mode = args.narg() == 3 ? nonempty(args.arg(3)) : "loop";
            builder.npcAnimation(nonempty(args.arg(1)), nonempty(args.arg(2)), mode);
            return NIL;
         }
      });
      globals.set("npc_animation_layer", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 2 && args.narg() != 3)
               throw new IllegalArgumentException("npc_animation_layer(key, clip, [mode]) expected");
            builder.npcAnimationLayer(nonempty(args.arg(1)), nonempty(args.arg(2)),
               args.narg() == 3 ? nonempty(args.arg(3)) : "loop");
            return NIL;
         }
      });
      globals.set("npc_animation_stop", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue key, LuaValue clip) {
            builder.npcAnimationStop(nonempty(key), nonempty(clip));
            return NIL;
         }
      });
      globals.set("npc_look", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() == 2 || args.narg() == 3) {
               String mode = args.narg() == 3 ? nonempty(args.arg(3)) : "auto";
               builder.npcLook(nonempty(args.arg(1)), nonempty(args.arg(2)), mode);
            } else if (args.narg() == 4 || args.narg() == 5) {
               double x = args.arg(2).checkdouble();
               double y = args.arg(3).checkdouble();
               double z = args.arg(4).checkdouble();
               if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                  || Math.abs(x) > 30000000 || Math.abs(y) > 30000000 || Math.abs(z) > 30000000) {
                  throw new IllegalArgumentException("Invalid npc_look coordinates");
               }
               String mode = args.narg() == 5 ? nonempty(args.arg(5)) : "auto";
               builder.npcLook(nonempty(args.arg(1)), Double.toString(x), Double.toString(y), Double.toString(z), mode);
            } else {
               throw new IllegalArgumentException("npc_look(key, 'player'|'none', [mode]) or npc_look(key, x, y, z, [mode]) expected");
            }
            return NIL;
         }
      });
      globals.set("npc_wait_interact", new OneArgFunction() {
         @Override public LuaValue call(LuaValue key) { builder.npcAction(Type.NPC_INTERACT, nonempty(key), null); return NIL; }
      });
      globals.set("npc_remove", new OneArgFunction() {
         @Override public LuaValue call(LuaValue key) { builder.npcAction(Type.NPC_REMOVE, nonempty(key), null); return NIL; }
      });
      globals.set("npc_spawn", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 4 && args.narg() != 5) {
               throw new IllegalArgumentException("npc_spawn(key, x, y, z, [dimension]) expects 4 or 5 arguments");
            }
            String key = nonempty(args.arg(1));
            double x = args.arg(2).checkdouble();
            double y = args.arg(3).checkdouble();
            double z = args.arg(4).checkdouble();
            String dimension = args.narg() == 5 ? nonempty(args.arg(5)) : "minecraft:overworld";
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid npc_spawn coordinates or dimension");
            }
            builder.npcAction(Type.NPC_SPAWN, key, new PositionSpec(dimension, x, y, z, 0, false));
            return NIL;
         }
      });
      globals.set("npc_move", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5 && args.narg() != 6) {
               throw new IllegalArgumentException("npc_move(key, x, y, z, speed, [dimension]) expects 5 or 6 arguments");
            }
            String key = nonempty(args.arg(1));
            double x = args.arg(2).checkdouble();
            double y = args.arg(3).checkdouble();
            double z = args.arg(4).checkdouble();
            double speed = args.arg(5).checkdouble();
            String dimension = args.narg() == 6 ? nonempty(args.arg(6)) : "minecraft:overworld";
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(speed)
               || speed <= 0 || speed > 1 || !validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid npc_move coordinates, speed or dimension");
            }
            builder.npcAction(Type.NPC_MOVE, key, new PositionSpec(dimension, x, y, z, 0, false, speed));
            return NIL;
         }
      });
      globals.set("npc_move_together", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 10 && args.narg() != 11) {
               throw new IllegalArgumentException("npc_move_together(key1,x1,y1,z1,speed1,key2,x2,y2,z2,speed2,[dimension]) expected");
            }
            String first = nonempty(args.arg(1));
            String second = nonempty(args.arg(6));
            double[] values = new double[8];
            for (int i = 0; i < 4; i++) values[i] = args.arg(i + 2).checkdouble();
            for (int i = 0; i < 4; i++) values[i + 4] = args.arg(i + 7).checkdouble();
            String dimension = args.narg() == 11 ? nonempty(args.arg(11)) : "minecraft:overworld";
            if (first.equals(second) || !validResourceId.test(dimension)
               || Arrays.stream(values).anyMatch(value -> !Double.isFinite(value))
               || values[3] <= 0 || values[3] > 1 || values[7] <= 0 || values[7] > 1) {
               throw new IllegalArgumentException("npc_move_together needs two different NPCs, finite coordinates and speeds (0,1]");
            }
            builder.npcMoveTogether(first, new PositionSpec(dimension, values[0], values[1], values[2], 0, false, values[3]),
               second, new PositionSpec(dimension, values[4], values[5], values[6], 0, false, values[7]));
            return NIL;
         }
      });
      globals.set("npc_use_block", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 4 && args.narg() != 5) {
               throw new IllegalArgumentException("npc_use_block(key, x, y, z, [dimension]) expects 4 or 5 arguments");
            }
            String key = nonempty(args.arg(1));
            int x = blockCoordinate(args.arg(2));
            int y = blockCoordinate(args.arg(3));
            int z = blockCoordinate(args.arg(4));
            String dimension = args.narg() == 5 ? nonempty(args.arg(5)) : "minecraft:overworld";
            if (!validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid npc_use_block dimension: " + dimension);
            }
            builder.npcAction(Type.NPC_USE_BLOCK, key, new PositionSpec(dimension, x, y, z, 0, false));
            return NIL;
         }
      });
      globals.set("npc_set_lever", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5 && args.narg() != 6)
               throw new IllegalArgumentException("npc_set_lever(key, x, y, z, powered, [dimension]) expected");
            String key = nonempty(args.arg(1));
            int x = blockCoordinate(args.arg(2));
            int y = blockCoordinate(args.arg(3));
            int z = blockCoordinate(args.arg(4));
            boolean powered = args.arg(5).checkboolean();
            String dimension = args.narg() == 6 ? nonempty(args.arg(6)) : "minecraft:overworld";
            if (!validResourceId.test(dimension))
               throw new IllegalArgumentException("Invalid npc_set_lever dimension: " + dimension);
            builder.npcLever(key, new PositionSpec(dimension, x, y, z, 0, false), powered);
            return NIL;
         }
      });
      globals.set("npc_set_door", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5 && args.narg() != 6)
               throw new IllegalArgumentException("npc_set_door(key, x, y, z, open, [dimension]) expected");
            String key = nonempty(args.arg(1));
            int x = blockCoordinate(args.arg(2));
            int y = blockCoordinate(args.arg(3));
            int z = blockCoordinate(args.arg(4));
            boolean open = args.arg(5).checkboolean();
            String dimension = args.narg() == 6 ? nonempty(args.arg(6)) : "minecraft:overworld";
            if (!validResourceId.test(dimension))
               throw new IllegalArgumentException("Invalid npc_set_door dimension: " + dimension);
            builder.npcDoor(key, new PositionSpec(dimension, x, y, z, 0, false), open);
            return NIL;
         }
      });
      globals.set("npc_set_trapdoor", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5 && args.narg() != 6)
               throw new IllegalArgumentException("npc_set_trapdoor(key, x, y, z, open, [dimension]) expected");
            String key = nonempty(args.arg(1));
            int x = blockCoordinate(args.arg(2));
            int y = blockCoordinate(args.arg(3));
            int z = blockCoordinate(args.arg(4));
            boolean open = args.arg(5).checkboolean();
            String dimension = args.narg() == 6 ? nonempty(args.arg(6)) : "minecraft:overworld";
            if (!validResourceId.test(dimension))
               throw new IllegalArgumentException("Invalid npc_set_trapdoor dimension: " + dimension);
            builder.npcTrapdoor(key, new PositionSpec(dimension, x, y, z, 0, false), open);
            return NIL;
         }
      });
      globals.set("npc_try_use_block", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5 && args.narg() != 6) {
               throw new IllegalArgumentException("npc_try_use_block(key, x, y, z, result_name, [dimension]) expects 5 or 6 arguments");
            }
            String key = nonempty(args.arg(1));
            int x = blockCoordinate(args.arg(2));
            int y = blockCoordinate(args.arg(3));
            int z = blockCoordinate(args.arg(4));
            String result = nonempty(args.arg(5));
            String dimension = args.narg() == 6 ? nonempty(args.arg(6)) : "minecraft:overworld";
            if (!result.matches("[a-z][a-z0-9_]*") || !validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid npc_try_use_block result name or dimension");
            }
            builder.npcBlockResult(key, new PositionSpec(dimension, x, y, z, 0, false), result);
            return NIL;
         }
      });
      globals.set("npc_approach_use_block", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 5 && args.narg() != 6) {
               throw new IllegalArgumentException("npc_approach_use_block(key, x, y, z, result_name, [dimension]) expected");
            }
            String key = nonempty(args.arg(1));
            int x = blockCoordinate(args.arg(2));
            int y = blockCoordinate(args.arg(3));
            int z = blockCoordinate(args.arg(4));
            String result = nonempty(args.arg(5));
            String dimension = args.narg() == 6 ? nonempty(args.arg(6)) : "minecraft:overworld";
            if (!result.matches("[a-z][a-z0-9_]*") || !validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid npc_approach_use_block result name or dimension");
            }
            builder.npcBlockResult(Type.NPC_APPROACH_USE_BLOCK, key, new PositionSpec(dimension, x, y, z, 0, false), result);
            return NIL;
         }
      });
      globals.set("speaker", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 2 || args.narg() > 3) {
               throw new IllegalArgumentException("speaker(id, name, [name_color]) expected");
            }
            builder.speaker(args.arg(1).checkint(), args.arg(2).checkjstring(), null, optionalNameColor(args.arg(3)));
            return NIL;
         }
      });
      globals.set("speaker_npc", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue key) {
            builder.speakerNpc(id.checkint(), nonempty(key));
            return NIL;
         }
      });
      globals.set("speech", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue text) { builder.add(new Step(Type.SPEECH, id.checkint(), text.checkjstring())); return NIL; }
      });
      globals.set("warning", new OneArgFunction() {
         @Override public LuaValue call(LuaValue text) { builder.add(new Step(Type.WARNING, 0, text.checkjstring())); return NIL; }
      });
      globals.set("hint", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.narg() > 2) throw new IllegalArgumentException("hint requires text and optional duration in ticks");
            String text = nonempty(args.arg(1));
            if (text.length() > 512) throw new IllegalArgumentException("hint text must be at most 512 characters");
            int ticks = args.narg() == 2 ? args.arg(2).checkint() : 100;
            if (ticks < 20 || ticks > 600) throw new IllegalArgumentException("hint duration must be 20–600 ticks");
            builder.add(new Step(Type.HINT, ticks, text));
            return NIL;
         }
      });
      globals.set("wait_f8", new ZeroArgFunction() {
         @Override public LuaValue call() { builder.add(new Step(Type.WAIT_F8, 0, "")); return NIL; }
      });
      globals.set("wait_ticks", new OneArgFunction() {
         @Override public LuaValue call(LuaValue ticks) { builder.add(new Step(Type.WAIT_TICKS, positiveTicks(ticks), "")); return NIL; }
      });
      globals.set("parallel_start", new OneArgFunction() {
         @Override public LuaValue call(LuaValue key) {
            builder.add(new Step(Type.PARALLEL_START, 0, nonempty(key)));
            return NIL;
         }
      });
      globals.set("parallel_join", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.narg() > 8) {
               throw new IllegalArgumentException("parallel_join needs 1–8 branch keys");
            }
            String[] keys = new String[args.narg()];
            for (int i = 0; i < keys.length; i++) keys[i] = nonempty(args.arg(i + 1));
            builder.add(new Step(Type.PARALLEL_JOIN, 0, "", null, keys));
            return NIL;
         }
      });
      globals.set("wait_chat", new OneArgFunction() {
         @Override public LuaValue call(LuaValue text) { builder.add(new Step(Type.WAIT_CHAT, 0, nonempty(text))); return NIL; }
      });
      globals.set("wait_flag", new OneArgFunction() {
         @Override public LuaValue call(LuaValue name) { builder.add(new Step(Type.WAIT_FLAG, 0, nonempty(name))); return NIL; }
      });
      globals.set("think", new OneArgFunction() {
         @Override public LuaValue call(LuaValue text) { builder.add(new Step(Type.THINK, 0, nonempty(text))); return NIL; }
      });
      globals.set("blackout", new OneArgFunction() {
         @Override public LuaValue call(LuaValue ticks) { builder.add(new Step(Type.BLACKOUT, positiveTicks(ticks), "")); return NIL; }
      });
      globals.set("flash", new OneArgFunction() {
         @Override public LuaValue call(LuaValue ticks) { builder.add(new Step(Type.FLASH, positiveTicks(ticks), "")); return NIL; }
      });
      globals.set("camera_shot", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 6) throw new IllegalArgumentException("camera_shot(x, y, z, yaw, pitch, ticks) expected");
            builder.cameraShot(args.arg(1).checkdouble(), args.arg(2).checkdouble(), args.arg(3).checkdouble(),
               args.arg(4).checkdouble(), args.arg(5).checkdouble(), args.arg(6).checkint());
            return NIL;
         }
      });
      globals.set("camera_fly_npc", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.narg() > 4) {
               throw new IllegalArgumentException("camera_fly_npc(key, [flight_ticks], [hold_ticks], [distance]) expects 1 to 4 arguments");
            }
            builder.cameraFlyNpc(nonempty(args.arg(1)), args.narg() >= 2 ? args.arg(2).checkint() : 40,
               args.narg() >= 3 ? args.arg(3).checkint() : 40,
               args.narg() >= 4 ? args.arg(4).checkdouble() : 1.6);
            return NIL;
         }
      });
      globals.set("wait_pos", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 4 || args.narg() > 6) {
               throw new IllegalArgumentException("wait_pos(x, y, z, radius, [dimension], [ignore_y]) expects 4 to 6 arguments");
            }
            double x = args.arg(1).checkdouble();
            double y = args.arg(2).checkdouble();
            double z = args.arg(3).checkdouble();
            double radius = args.arg(4).checkdouble();
            String dimension = args.narg() >= 5 ? nonempty(args.arg(5)) : "minecraft:overworld";
            boolean ignoreY = args.narg() == 6 && args.arg(6).checkboolean();
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(radius)
               || radius <= 0.0 || !validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid wait_pos coordinates, radius or dimension");
            }
            builder.add(new Step(Type.WAIT_POS, 0, "", new PositionSpec(dimension, x, y, z, radius, ignoreY)));
            return NIL;
         }
      });
      globals.set("wait_area", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 6 || args.narg() > 7) {
               throw new IllegalArgumentException("wait_area(x1, y1, z1, x2, y2, z2, [dimension]) expects 6 or 7 arguments");
            }
            int[] coordinates = new int[6];
            for (int i = 0; i < coordinates.length; i++) coordinates[i] = args.arg(i + 1).checkint();
            String dimension = args.narg() == 7 ? nonempty(args.arg(7)) : "minecraft:overworld";
            if (!validResourceId.test(dimension)) {
               throw new IllegalArgumentException("Invalid wait_area dimension: " + dimension);
            }
            builder.add(new Step(Type.WAIT_AREA, 0, dimension, null,
               Arrays.stream(coordinates).mapToObj(Integer::toString).toArray(String[]::new)));
            return NIL;
         }
      });
      globals.set("teleport_player", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 3 && args.narg() != 4 && args.narg() != 6) {
               throw new IllegalArgumentException("teleport_player(x, y, z, [dimension], [yaw, pitch]) expects 3, 4 or 6 arguments");
            }
            double x = args.arg(1).checkdouble();
            double y = args.arg(2).checkdouble();
            double z = args.arg(3).checkdouble();
            String dimension = args.narg() >= 4 ? nonempty(args.arg(4)) : "minecraft:overworld";
            float yaw = args.narg() == 6 ? (float) args.arg(5).checkdouble() : Float.NaN;
            float pitch = args.narg() == 6 ? (float) args.arg(6).checkdouble() : Float.NaN;
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
               || !validResourceId.test(dimension) || (args.narg() == 6 && (!Float.isFinite(yaw) || !Float.isFinite(pitch)))) {
               throw new IllegalArgumentException("Invalid teleport_player coordinates, dimension or rotation");
            }
            builder.add(new Step(Type.TELEPORT_PLAYER, 0, "", null,
               new String[] {Double.toString(x), Double.toString(y), Double.toString(z), dimension,
                  Float.isNaN(yaw) ? null : Float.toString(yaw), Float.isNaN(pitch) ? null : Float.toString(pitch)}));
            return NIL;
         }
      });
      globals.set("quest_start", new OneArgFunction() {
         @Override public LuaValue call(LuaValue id) { external(builder, QuestOperation.START_QUEST, id); return NIL; }
      });
      globals.set("quest_reset", new OneArgFunction() {
         @Override public LuaValue call(LuaValue id) { external(builder, QuestOperation.RESET_QUEST, id); return NIL; }
      });
      globals.set("quest_complete", new OneArgFunction() {
         @Override public LuaValue call(LuaValue id) { external(builder, QuestOperation.COMPLETE_QUEST, id); return NIL; }
      });
      globals.set("quest_fail", new OneArgFunction() {
         @Override public LuaValue call(LuaValue id) { external(builder, QuestOperation.FAIL_QUEST, id); return NIL; }
      });
      globals.set("quest_edit", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue description) { external(builder, QuestOperation.EDIT_QUEST, id, description); return NIL; }
      });
      globals.set("quest_task_complete", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue task) { external(builder, QuestOperation.COMPLETE_TASK, id, task); return NIL; }
      });
      globals.set("quest_subtask_complete", new ThreeArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue parent, LuaValue child) {
            external(builder, QuestOperation.COMPLETE_SUBTASK, id, parent, child);
            return NIL;
         }
      });
      globals.set("quest_notify", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue title, LuaValue message) { external(builder, QuestOperation.NOTIFY, title, message); return NIL; }
      });
      globals.set("quest_create", new ThreeArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue title, LuaValue description) { external(builder, QuestOperation.ENSURE_QUEST, id, title, description); return NIL; }
      });
      globals.set("quest_source", new TwoArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue source) { external(builder, QuestOperation.SET_QUEST_SOURCE, id, source); return NIL; }
      });
      globals.set("quest_task", new ThreeArgFunction() {
         @Override public LuaValue call(LuaValue id, LuaValue task, LuaValue title) { external(builder, QuestOperation.ADD_TASK, id, task, title); return NIL; }
      });
      globals.set("quest_subtask", new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() != 4 && args.narg() != 5)
               throw new IllegalArgumentException("quest_subtask requires quest, parent, ID, title and optional hidden flag");
            boolean hidden = args.narg() == 5 && args.arg(5).checkboolean();
            external(builder, hidden ? QuestOperation.ADD_HIDDEN_SUBTASK : QuestOperation.ADD_SUBTASK,
               args.arg(1), args.arg(2), args.arg(3), args.arg(4));
            return NIL;
         }
      });
      try {
         budget.evaluate(globals, source, label);
         return builder.build();
      } catch (LuaError | IllegalArgumentException | BudgetExceeded e) {
         throw new IllegalArgumentException("Invalid Lua story " + label + ": " + e.getMessage(), e);
      } catch (StackOverflowError e) {
         throw new IllegalArgumentException("Invalid Lua story " + label + ": Lua nesting/stack limit exceeded", e);
      }
   }

   private static void bindNpcMethod(Globals globals, LuaTable object, String key,
                                     String method, String legacyFunction) {
      object.set(method, new VarArgFunction() {
         @Override public Varargs invoke(Varargs args) {
            if (args.narg() < 1 || args.arg(1) != object) {
               throw new IllegalArgumentException("Use npc:" + method + "(...) with a colon");
            }
            LuaValue[] forwarded = new LuaValue[args.narg()];
            forwarded[0] = LuaValue.valueOf(key);
            for (int i = 2; i <= args.narg(); i++) forwarded[i - 1] = args.arg(i);
            return globals.get(legacyFunction).invoke(LuaValue.varargsOf(forwarded));
         }
      });
   }

   private static int positiveTicks(LuaValue value) {
      int ticks = value.checkint();
      if (ticks < 1 || ticks > 72000) {
         throw new IllegalArgumentException("Ticks must be between 1 and 72000");
      }
      return ticks;
   }

   private static int blockCoordinate(LuaValue value) {
      double number = value.checkdouble();
      if (!Double.isFinite(number) || number != Math.rint(number)
         || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
         throw new IllegalArgumentException("npc_use_block coordinates must be whole numbers within the integer range");
      }
      return (int) number;
   }

   private static String optionalNameColor(LuaValue value) {
      if (value.isnil()) return null;
      if (value.type() != LuaValue.TSTRING || !value.checkjstring().matches("#[0-9A-Fa-f]{6}")) {
         throw new IllegalArgumentException("name_color must be a string in #RRGGBB format");
      }
      return value.checkjstring().toUpperCase(java.util.Locale.ROOT);
   }

   private static String nonempty(LuaValue value) {
      String text = value.checkjstring();
      if (text.isBlank()) {
         throw new IllegalArgumentException("Text must not be empty");
      }
      return text;
   }

   private static void external(Builder builder, QuestOperation operation, LuaValue... values) {
      String[] arguments = new String[values.length];
      for (int i = 0; i < values.length; i++) {
         arguments[i] = nonempty(values[i]);
      }
      builder.add(new Step(Type.STORY_ENGINE, 0, "", operation, arguments));
   }

   enum Type { SPEAKER, SPEECH, WARNING, HINT, ANCHOR, WAIT_F8, WAIT_TICKS, PARALLEL_START, PARALLEL_JOIN, WAIT_CHAT, WAIT_FLAG, WAIT_ITEM, THINK, BLACKOUT, FLASH, CAMERA_SHOT, CAMERA_FLY_NPC, STORY_ENGINE, WAIT_POS, WAIT_AREA, TELEPORT_PLAYER, NPC_SPAWN, NPC_MOVE, NPC_MOVE_TOGETHER, NPC_USE_BLOCK, NPC_SET_LEVER, NPC_SET_DOOR, NPC_SET_TRAPDOOR, NPC_TRY_USE_BLOCK, NPC_APPROACH_USE_BLOCK, NPC_INTERACT, NPC_REMOVE, NPC_ANIMATION, NPC_ANIMATION_LAYER, NPC_ANIMATION_STOP, NPC_LOOK, VAR_SET, VAR_IF, GOTO_ANCHOR, SCENE_RESET, NPC_STATE_MIGRATE, CHOICE, CHOICE_IF, NPC_CHOICE, PLAY_SOUND, GIVE_ITEM, PARTICLE, PARTICLE_HERE }
   record NpcSpec(String type, String name, String model, float width, float height) { }
   record PositionSpec(String dimension, double x, double y, double z, double radius, boolean ignoreY, double speed) {
      PositionSpec(String dimension, double x, double y, double z, double radius, boolean ignoreY) {
         this(dimension, x, y, z, radius, ignoreY, 0);
      }
   }
   record Step(Type type, int speaker, String text, QuestOperation operation, String[] arguments, PositionSpec position) {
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

   private static final class Builder {
      private final String label;
      private final Map<String, List<Step>> parts = new LinkedHashMap<>();
      private final Map<String, NpcSpec> npcs = new LinkedHashMap<>();
      private final Map<String, String> npcNameColors = new LinkedHashMap<>();
      private final Set<String> anchors = new HashSet<>();
      private int id;
      private String currentPart;

      private final Predicate<String> validResourceId;
      private final String defaultNpcType;

      private Builder(String label, Predicate<String> validResourceId, String defaultNpcType) {
         this.label = label;
         this.validResourceId = validResourceId;
         this.defaultNpcType = defaultNpcType;
      }

      private void story(int id) {
         if (this.id != 0 || id <= 0 || !parts.isEmpty()) {
            throw new IllegalArgumentException("story(id) must appear once, with a positive ID, before any part");
         }
         this.id = id;
      }

      private void part(String name) {
         if (id == 0 || !name.matches("[a-z][a-z0-9_]*") || parts.containsKey(name)) {
            throw new IllegalArgumentException("Invalid or duplicate part " + name + " in " + label);
         }
         currentPart = name;
         parts.put(name, new ArrayList<>());
      }

      private void npc(String key, String type, String name) {
         if (id == 0 || !parts.isEmpty() || !key.matches("[a-z][a-z0-9_]*") || !validResourceId.test(type) || npcs.containsKey(key)) {
            throw new IllegalArgumentException("Invalid or duplicate NPC definition " + key + " in " + label);
         }
         npcs.put(key, new NpcSpec(type, name, null, 0.6f, 1.8f));
      }

      private void npcModel(String key, String model, String name) {
         if (!model.matches("[a-z0-9_/-]+\\.(?:glb|gltf)") || model.contains("..")) {
            throw new IllegalArgumentException("NPC model must be a .glb or .gltf file in ST/assets/models: " + model);
         }
         npc(key, defaultNpcType, name);
         npcs.put(key, new NpcSpec(defaultNpcType, name, "models/" + model, 0.6f, 1.8f));
      }

      private void npcHitbox(String key, float width, float height) {
         NpcSpec spec = npcs.get(key);
         if (spec == null || spec.model == null || !parts.isEmpty()
            || !Float.isFinite(width) || !Float.isFinite(height)
            || width < 0.1f || width > 8f || height < 0.1f || height > 16f) {
            throw new IllegalArgumentException("npc_hitbox requires a declared npc_model before part; width 0.1–8, height 0.1–16: " + key);
         }
         npcs.put(key, new NpcSpec(spec.type, spec.name, spec.model, width, height));
      }

      private void npcAnimation(String key, String animation, String mode) {
         NpcSpec spec = npcs.get(key);
         if (spec == null || spec.model == null || animation.length() > 128
            || !Set.of("once", "hold", "loop").contains(mode)) {
            throw new IllegalArgumentException("npc_animation requires a declared npc_model, a clip name up to 128 characters, and mode once, hold or loop: " + key);
         }
         add(new Step(Type.NPC_ANIMATION, 0, key, null, new String[] {animation, mode}));
      }

      private void npcAnimationLayer(String key, String clip, String mode) {
         if (!npcs.containsKey(key) || clip.length() > 128 || clip.indexOf('\n') >= 0 || clip.indexOf('\t') >= 0
            || !Set.of("once", "hold", "loop").contains(mode)) {
            throw new IllegalArgumentException("npc_animation_layer requires a declared NPC, clip and mode once, hold or loop");
         }
         add(new Step(Type.NPC_ANIMATION_LAYER, 0, key, null, new String[] {clip, mode}));
      }

      private void npcAnimationStop(String key, String clip) {
         if (!npcs.containsKey(key) || clip.length() > 128 || clip.indexOf('\n') >= 0 || clip.indexOf('\t') >= 0)
            throw new IllegalArgumentException("npc_animation_stop requires a declared NPC and clip");
         add(new Step(Type.NPC_ANIMATION_STOP, 0, key, null, new String[] {clip}));
      }

      private void npcLook(String key, String... target) {
         NpcSpec spec = npcs.get(key);
         if (spec == null || spec.model == null || !Set.of("auto", "head", "body").contains(target[target.length - 1])
            || (target.length == 2 && !Set.of("player", "none").contains(target[0]))
            || (target.length != 2 && target.length != 4)) {
            throw new IllegalArgumentException("npc_look requires npc_model, target and mode auto, head or body: " + key);
         }
         add(new Step(Type.NPC_LOOK, 0, key, null, target));
      }

      private void anchor(String name) {
         if (currentPart == null || !name.matches("[a-z][a-z0-9_]*") || name.equals("start") || name.equals("final") || !anchors.add(name)) {
            throw new IllegalArgumentException("Invalid or duplicate anchor " + name + " in " + label);
         }
         add(new Step(Type.ANCHOR, 0, name));
      }

      private void variableSet(String name, LuaValue value, String scope) {
         if (!name.matches("[a-z][a-z0-9_]*")
            || value.isnil() || (!value.isstring() && !value.isnumber() && !value.isboolean())) {
            throw new IllegalArgumentException("var_set requires a simple name and string, number or boolean value");
         }
         add(new Step(Type.VAR_SET, 0, name, null, new String[] {value.tojstring(), variableScope(scope)}));
      }

      private void variableIf(String name, LuaValue value, String yes, String no, String scope) {
         if (!name.matches("[a-z][a-z0-9_]*")
            || value.isnil() || (!value.isstring() && !value.isnumber() && !value.isboolean())) {
            throw new IllegalArgumentException("var_if requires a simple name and string, number or boolean value");
         }
         add(new Step(Type.VAR_IF, 0, name, null, new String[] {value.tojstring(), yes, no, variableScope(scope)}));
      }

      private String variableScope(String scope) {
         if (Set.of("script", "scene", "world", "player").contains(scope)) return scope;
         if (scope.startsWith("npc:")) {
            String key = scope.substring(4);
            if (npcs.containsKey(key)) return "npc:lua_" + id + "_" + key;
         }
         throw new IllegalArgumentException("Unknown variable scope or NPC: " + scope);
      }

      private void npcStateMigrate(String oldKey, String newKey) {
         if (!oldKey.matches("[a-z][a-z0-9_]*") || !npcs.containsKey(newKey) || oldKey.equals(newKey)) {
            throw new IllegalArgumentException("npc_state_migrate requires an old key and a declared, different new NPC key");
         }
         add(new Step(Type.NPC_STATE_MIGRATE, 0, oldKey, null, new String[] {newKey}));
      }

      private void gotoAnchor(String name) {
         add(new Step(Type.GOTO_ANCHOR, 0, name));
      }

      private void choice(String name, String[] values, String npc) {
         if (!name.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("Invalid choice variable: " + name);
         for (String value : values) if (value.length() > 256) throw new IllegalArgumentException("Choice text must be at most 256 characters");
         if (npc == null) {
            add(new Step(Type.CHOICE, 0, name, null, values));
            return;
         }
         if (!npcs.containsKey(npc)) throw new IllegalArgumentException("Unknown NPC for npc_choice: " + npc);
         String[] arguments = java.util.Arrays.copyOf(values, values.length + 1);
         arguments[values.length] = npc;
         add(new Step(Type.NPC_CHOICE, 0, name, null, arguments));
      }

      private void choiceIf(String name, String[] values) {
         if (!name.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("Invalid choice variable: " + name);
         if (values[0].length() > 256) throw new IllegalArgumentException("Choice prompt must be at most 256 characters");
         for (int i = 1; i < values.length; i += 4) {
            if (values[i].length() > 256) throw new IllegalArgumentException("Choice text must be at most 256 characters");
            if (!values[i + 1].isEmpty() && (!values[i + 1].matches("[a-z][a-z0-9_]*")
               || !Set.of("script", "world", "player").contains(values[i + 3]))) {
               throw new IllegalArgumentException("Invalid choice_if condition or scope for option " + ((i - 1) / 4 + 1));
            }
         }
         add(new Step(Type.CHOICE_IF, 0, name, null, values));
      }

      private void playSound(String id, float volume, float pitch) {
         if (!validResourceId.test(id) || !Float.isFinite(volume) || volume < 0f || volume > 4f
            || !Float.isFinite(pitch) || pitch < 0.5f || pitch > 2f) {
            throw new IllegalArgumentException("play_sound requires a sound ID, volume 0–4 and pitch 0.5–2");
         }
         add(new Step(Type.PLAY_SOUND, 0, id, null, new String[] {Float.toString(volume), Float.toString(pitch)}));
      }

      private void giveItem(String id, int count) {
         if (!validResourceId.test(id) || count < 1 || count > 64) {
            throw new IllegalArgumentException("give_item requires an item ID and count 1–64");
         }
         add(new Step(Type.GIVE_ITEM, 0, id, null, new String[] {Integer.toString(count)}));
      }

      private void waitItem(String id, int count) {
         if (!validResourceId.test(id) || count < 1 || count > 2304)
            throw new IllegalArgumentException("wait_item requires an item ID and count 1–2304");
         add(new Step(Type.WAIT_ITEM, 0, id, null, new String[] {Integer.toString(count)}));
      }

      private void particle(String id, double x, double y, double z, int count) {
         if (!validResourceId.test(id) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
            || Math.abs(x) > 30000000 || Math.abs(y) > 30000000 || Math.abs(z) > 30000000
            || count < 1 || count > 200) {
            throw new IllegalArgumentException("spawn_particle requires particle ID, finite coordinates and count 1–200");
         }
         add(new Step(Type.PARTICLE, 0, id, null,
            new String[] {Double.toString(x), Double.toString(y), Double.toString(z), Integer.toString(count)}));
      }

      private void particleHere(String id, int count) {
         if (!validResourceId.test(id) || count < 1 || count > 200) {
            throw new IllegalArgumentException("spawn_particle_here requires particle ID and count 1–200");
         }
         add(new Step(Type.PARTICLE_HERE, 0, id, null, new String[] {"0", "0", "0", Integer.toString(count)}));
      }

      private void cameraShot(double x, double y, double z, double yaw, double pitch, int ticks) {
         if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
            || Math.abs(x) > 30000000 || Math.abs(y) > 30000000 || Math.abs(z) > 30000000
            || !Double.isFinite(yaw) || !Double.isFinite(pitch) || Math.abs(yaw) > 3600
            || pitch < -90 || pitch > 90 || ticks < 2 || ticks > 72000) {
            throw new IllegalArgumentException("camera_shot requires finite coordinates, yaw within ±3600, pitch -90..90 and 2..72000 ticks");
         }
         add(new Step(Type.CAMERA_SHOT, 0, "", null, new String[] {
            Double.toString(x), Double.toString(y), Double.toString(z),
            Double.toString(yaw), Double.toString(pitch), Integer.toString(ticks)}));
      }

      private void cameraFlyNpc(String key, int flightTicks, int holdTicks, double distance) {
         if (!npcs.containsKey(key) || flightTicks < 2 || flightTicks > 1200
            || holdTicks < 0 || holdTicks > 72000 || !Double.isFinite(distance)
            || distance < 0.5 || distance > 8) {
            throw new IllegalArgumentException("camera_fly_npc requires a declared NPC, flight 2–1200 ticks, hold 0–72000 ticks and distance 0.5–8 blocks: " + key);
         }
         add(new Step(Type.CAMERA_FLY_NPC, 0, key, null,
            new String[] {Integer.toString(flightTicks), Integer.toString(holdTicks), Double.toString(distance)}));
      }

      private void npcAction(Type type, String key, PositionSpec position) {
         if (!npcs.containsKey(key)) {
            throw new IllegalArgumentException("NPC " + key + " must be defined before its actions in " + label);
         }
         add(new Step(type, 0, key, position));
      }

      private void npcMoveTogether(String first, PositionSpec firstPosition, String second, PositionSpec secondPosition) {
         if (!npcs.containsKey(first) || !npcs.containsKey(second)) {
            throw new IllegalArgumentException("Both NPCs must be declared before npc_move_together");
         }
         add(new Step(Type.NPC_MOVE_TOGETHER, 0, first, null,
            new String[] {second, Double.toString(secondPosition.x), Double.toString(secondPosition.y),
               Double.toString(secondPosition.z), Double.toString(secondPosition.speed)}, firstPosition));
      }

      private void npcLever(String key, PositionSpec position, boolean powered) {
         if (!npcs.containsKey(key)) throw new IllegalArgumentException("Unknown NPC for npc_set_lever: " + key);
         add(new Step(Type.NPC_SET_LEVER, 0, key, null,
            new String[] {Boolean.toString(powered)}, position));
      }

      private void npcDoor(String key, PositionSpec position, boolean open) {
         if (!npcs.containsKey(key)) throw new IllegalArgumentException("Unknown NPC for npc_set_door: " + key);
         add(new Step(Type.NPC_SET_DOOR, 0, key, null,
            new String[] {Boolean.toString(open)}, position));
      }

      private void npcTrapdoor(String key, PositionSpec position, boolean open) {
         if (!npcs.containsKey(key)) throw new IllegalArgumentException("Unknown NPC for npc_set_trapdoor: " + key);
         add(new Step(Type.NPC_SET_TRAPDOOR, 0, key, null,
            new String[] {Boolean.toString(open)}, position));
      }

      private void npcBlockResult(String key, PositionSpec position, String result) {
         npcBlockResult(Type.NPC_TRY_USE_BLOCK, key, position, result);
      }

      private void npcBlockResult(Type type, String key, PositionSpec position, String result) {
         if (!npcs.containsKey(key)) throw new IllegalArgumentException("Unknown NPC for npc_try_use_block: " + key);
         add(new Step(type, 0, key, null, new String[] {result}, position));
      }

      private void speaker(int id, String name, String icon, String nameColor) {
         // Uncolored definitions keep exactly the original checkpoint argument shape.
         add(new Step(Type.SPEAKER, id, name, null,
            nameColor != null ? new String[] {icon, nameColor} : icon == null ? null : new String[] {icon}));
      }

      private void speakerNpc(int id, String key) {
         NpcSpec spec = npcs.get(key);
         if (spec == null) throw new IllegalArgumentException("Unknown NPC for speaker_npc: " + key);
         speaker(id, spec.name, spec.model == null ? "unknown" : "glb:" + spec.model, npcNameColors.get(key));
      }

      private void add(Step step) {
         if (currentPart == null) {
            throw new IllegalArgumentException("Call part(name) before story actions in " + label);
         }
         List<Step> actions = parts.get(currentPart);
         if (actions.size() >= 10000) {
            throw new IllegalArgumentException("Too many actions in " + label);
         }
         actions.add(step);
      }

      private Definition build() {
         if (id == 0 || !parts.containsKey("main") || parts.get("main").isEmpty()) {
            throw new IllegalArgumentException("Lua story needs story(id) and a nonempty main part: " + label);
         }
         Set<String> startedBranches = new HashSet<>();
         Set<String> joinedBranches = new HashSet<>();
         Set<String> activeBranches = new HashSet<>();
         parts.forEach((partName, actions) -> {
            if (!partName.equals("main") && actions.stream().anyMatch(step ->
               step.type == Type.PARALLEL_START || step.type == Type.PARALLEL_JOIN)) {
               throw new IllegalArgumentException("parallel_start and parallel_join belong in main: " + partName);
            }
         });
         for (Step step : parts.get("main")) {
            if (step.type == Type.PARALLEL_START) {
               List<Step> branch = parts.get(step.text);
               if (step.text.equals("main") || step.text.equals("setup") || branch == null || branch.isEmpty()
                  || branch.stream().anyMatch(action -> action.type != Type.WAIT_TICKS && action.type != Type.WAIT_FLAG
                     && action.type != Type.WAIT_F8 && action.type != Type.WAIT_CHAT)) {
                  throw new IllegalArgumentException("Parallel branch contains an unsupported action: " + step.text);
               }
               if (!startedBranches.add(step.text)) {
                  throw new IllegalArgumentException("Parallel branch started twice: " + step.text);
               }
               for (String other : activeBranches) {
                  List<Step> otherSteps = parts.get(other);
                  if (branch.stream().anyMatch(action -> action.type == Type.WAIT_F8)
                     && otherSteps.stream().anyMatch(action -> action.type == Type.WAIT_F8)
                     || branch.stream().anyMatch(action -> action.type == Type.WAIT_CHAT)
                     && otherSteps.stream().anyMatch(action -> action.type == Type.WAIT_CHAT)) {
                     throw new IllegalArgumentException("Ambiguous parallel event wait: " + other + " and " + step.text);
                  }
               }
               activeBranches.add(step.text);
            } else if (step.type == Type.PARALLEL_JOIN) {
               for (String key : step.arguments) {
                  if (!startedBranches.contains(key) || !joinedBranches.add(key)) {
                     throw new IllegalArgumentException("Parallel branch is missing, repeated or already joined: " + key);
                  }
                  activeBranches.remove(key);
               }
            } else if (!activeBranches.isEmpty()) {
               if (step.type == Type.ANCHOR || step.type == Type.VAR_IF || step.type == Type.GOTO_ANCHOR) {
                  throw new IllegalArgumentException("Anchors and jumps cannot run while parallel branches are active: " + label);
               }
               boolean branchWaitsF8 = activeBranches.stream().anyMatch(key -> parts.get(key).stream()
                  .anyMatch(action -> action.type == Type.WAIT_F8));
               boolean branchWaitsChat = activeBranches.stream().anyMatch(key -> parts.get(key).stream()
                  .anyMatch(action -> action.type == Type.WAIT_CHAT));
               if (branchWaitsF8 && (step.type == Type.WAIT_F8 || step.type == Type.SPEECH
                  || step.type == Type.CHOICE || step.type == Type.CHOICE_IF || step.type == Type.NPC_CHOICE)
                  || branchWaitsChat && step.type == Type.WAIT_CHAT) {
                  throw new IllegalArgumentException("Main action conflicts with a parallel event wait: " + step.type);
               }
            }
         }
         if (!startedBranches.equals(joinedBranches)) {
            throw new IllegalArgumentException("Every started parallel branch needs parallel_join: " + label);
         }
         Set<Integer> declaredSpeakers = new HashSet<>();
         parts.values().forEach(actions -> actions.stream()
            .filter(step -> step.type == Type.SPEAKER)
            .forEach(step -> declaredSpeakers.add(step.speaker)));
         parts.forEach((partName, actions) -> actions.stream()
            .filter(step -> step.type == Type.SPEECH && step.speaker != 0 && !declaredSpeakers.contains(step.speaker))
            .findFirst().ifPresent(step -> {
               throw new IllegalArgumentException("Speaker " + step.speaker + " is not declared for speech in " + partName);
            }));
         parts.forEach((partName, actions) -> {
            for (int index = 0; index < actions.size(); index++) {
               Step step = actions.get(index);
               if (step.type != Type.VAR_IF && step.type != Type.GOTO_ANCHOR) continue;
               String[] targets = step.type == Type.GOTO_ANCHOR ? new String[] {step.text} :
                  new String[] {step.arguments[1], step.arguments[2]};
               for (String anchor : targets) {
                  if (anchor.equals("final")) continue;
                  int found = -1;
                  for (int i = index + 1; i < actions.size(); i++) {
                     if (actions.get(i).type == Type.ANCHOR && anchor.equals(actions.get(i).text)) {
                        found = i;
                        break;
                     }
                  }
                  if (found < 0) throw new IllegalArgumentException("Forward anchor in " + partName + " is missing: " + anchor);
                  int end = anchor.equals("final") ? actions.size() : found;
                  for (int i = index + 1; i < end; i++) {
                     Type skipped = actions.get(i).type;
                     if (skipped == Type.PARALLEL_START || skipped == Type.PARALLEL_JOIN) {
                        throw new IllegalArgumentException("Jump would skip a parallel boundary in " + partName + ": " + anchor);
                     }
                  }
               }
            }
         });
         Map<String, List<Step>> frozen = new LinkedHashMap<>();
         parts.forEach((name, actions) -> frozen.put(name, List.copyOf(actions)));
         return new Definition(id, Map.copyOf(frozen), Map.copyOf(npcs));
      }
   }
}
