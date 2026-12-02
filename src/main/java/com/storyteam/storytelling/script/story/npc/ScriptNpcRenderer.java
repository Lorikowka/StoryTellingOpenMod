package com.storyteam.storytelling.script.story.npc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.script.story.StoryWorkspace;
import java.io.IOException;
import java.nio.file.attribute.FileTime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lytharalab.gfbs.gltf.api.animation.AnimationController;
import org.lytharalab.gfbs.gltf.api.animation.AnimationBlendMode;
import org.lytharalab.gfbs.gltf.api.animation.AnimationChannel;
import org.lytharalab.gfbs.gltf.api.animation.AnimationMask;
import org.lytharalab.gfbs.gltf.api.animation.LoopMode;
import org.lytharalab.gfbs.gltf.api.animation.PlaybackOptions;
import org.lytharalab.gfbs.gltf.api.client.GltfInstance;
import org.lytharalab.gfbs.gltf.api.client.GltfRenderer;
import org.lytharalab.gfbs.gltf.api.client.node.GltfNodeState;
import org.lytharalab.gfbs.gltf.api.io.GltfLoader;
import org.lytharalab.gfbs.gltf.api.model.GltfAsset;

/** Renders author supplied glTF models. The model and its named clips live in one file. */
public final class ScriptNpcRenderer extends EntityRenderer<ScriptNpcEntity> {
   private static final ResourceLocation FALLBACK_TEXTURE = new ResourceLocation("minecraft", "textures/entity/villager/villager.png");
   private final VillagerModel<ScriptNpcEntity> fallback;
   private static final float ANIMATION_BLEND_SECONDS = 0.25f;
   private final Map<String, CachedAsset> assets = new HashMap<>();
   private final Map<String, ModelStamp> failed = new HashMap<>();
   private final Map<ScriptNpcEntity, State> instances = new WeakHashMap<>();

   public ScriptNpcRenderer(EntityRendererProvider.Context context) {
      super(context);
      fallback = new VillagerModel<>(context.bakeLayer(ModelLayers.VILLAGER));
      shadowRadius = 0.35f;
   }

   @Override
   public ResourceLocation getTextureLocation(ScriptNpcEntity entity) {
      return FALLBACK_TEXTURE;
   }

   @Override
   public void render(ScriptNpcEntity entity, float yaw, float partialTick, PoseStack pose,
      MultiBufferSource buffers, int packedLight) {
      String model = entity.model();
      if (model.isEmpty()) {
         pose.pushPose();
         pose.mulPose(Axis.YP.rotationDegrees(180f - yaw));
         pose.scale(-1, -1, 1);
         pose.translate(0, -1.501, 0);
         fallback.setupAnim(entity, entity.walkAnimation.position(partialTick), entity.walkAnimation.speed(partialTick),
            entity.tickCount + partialTick, Mth.wrapDegrees(entity.getYHeadRot() - yaw), entity.getViewXRot(partialTick));
         fallback.renderToBuffer(pose, buffers.getBuffer(fallback.renderType(FALLBACK_TEXTURE)), packedLight,
            OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
         pose.popPose();
      } else {
         GltfAsset asset = getAsset(model);
         if (asset != null) {
            State state = instances.get(entity);
            if (state == null || state.instance.asset() != asset) {
               if (state != null) state.instance.close();
               state = new State(new GltfInstance(asset));
               instances.put(entity, state);
            }
            updateAnimation(entity, state, partialTick);
            updateHead(entity, state);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180f - yaw));
            GltfRenderer.render(state.instance, pose, buffers, packedLight, OverlayTexture.NO_OVERLAY);
            pose.popPose();
         }
      }
      super.render(entity, yaw, partialTick, pose, buffers, packedLight);
   }

   private GltfAsset getAsset(String model) {
      ModelStamp stamp;
      try {
         stamp = modelStamp(model);
      } catch (IOException | RuntimeException error) {
         Storytelling.LOG.error("Unable to check story NPC model ST/assets/{}", model, error);
         CachedAsset cached = assets.get(model);
         return cached == null ? null : cached.asset;
      }

      CachedAsset cached = assets.get(model);
      if (cached != null && cached.stamp.equals(stamp)) {
         return cached.asset;
      }
      if (stamp.equals(failed.get(model))) {
         return cached == null ? null : cached.asset;
      }
      try {
         GltfAsset asset = loadModel(model);
         assets.put(model, new CachedAsset(asset, stamp));
         failed.remove(model);
         return asset;
      } catch (IOException | RuntimeException error) {
         failed.put(model, stamp);
         Storytelling.LOG.error("Unable to load story NPC model ST/assets/{}", model, error);
         return cached == null ? null : cached.asset;
      }
   }

   private static ModelStamp modelStamp(String model) throws IOException {
      Path root = StoryWorkspace.assets().toAbsolutePath().normalize();
      Path file = root.resolve(model).normalize();
      if (!file.startsWith(root)) {
         throw new IOException("Model path escapes ST/assets: " + model);
      }
      if (!Files.isRegularFile(file)) {
         return new ModelStamp(false, FileTime.fromMillis(0), 0);
      }
      return new ModelStamp(true, Files.getLastModifiedTime(file), Files.size(file));
   }

   static GltfAsset loadModel(String model) throws IOException {
      if (!model.matches("models/[a-z0-9_/-]+\\.(?:glb|gltf)")) {
         throw new IOException("Invalid model path: " + model);
      }
      ResourceLocation id = new ResourceLocation("tellingengine", model);
      Path root = StoryWorkspace.assets().toAbsolutePath().normalize();
      return GltfLoader.load(id, location -> {
         if (!"tellingengine".equals(location.getNamespace())) {
            throw new IOException("External namespace in glTF asset: " + location);
         }
         Path file = root.resolve(location.getPath()).normalize();
         if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            throw new IOException("Missing or invalid glTF resource: " + location);
         }
         return Files.newInputStream(file);
      });
   }

   private void updateAnimation(ScriptNpcEntity entity, State state, float partialTick) {
      double time = entity.tickCount + partialTick;
      if (state.lastTime >= 0) {
         state.instance.update(Math.max(0, Math.min((time - state.lastTime) / 20.0, 0.25)));
      }
      state.lastTime = time;
      AnimationController controller = state.instance.animations();
      if ("once".equals(state.playingMode) && !state.onceFinished && !controller.isPlaying()) {
         controller.stopLayer(AnimationController.BASE_LAYER, ANIMATION_BLEND_SECONDS);
         state.onceFinished = true;
      }
      String requested = entity.animation();
      if ("auto".equals(requested)) {
         boolean walking = entity.walking();
         requested = walking && state.instance.asset().animation("walk").isPresent() ? "walk" : "idle";
      }
      String mode = entity.animationMode();
      if (!requested.equals(state.playing) || !mode.equals(state.playingMode)) {
         if (state.instance.asset().animation(requested).isPresent()) {
            PlaybackOptions options = switch (mode) {
               case "once" -> new PlaybackOptions(1f, LoopMode.ONCE, ANIMATION_BLEND_SECONDS, 0);
               case "hold" -> new PlaybackOptions(1f, LoopMode.HOLD, ANIMATION_BLEND_SECONDS, 0);
               default -> new PlaybackOptions(1f, LoopMode.LOOP, ANIMATION_BLEND_SECONDS, 0);
            };
            controller.play(requested, options);
            state.playing = requested;
            state.playingMode = mode;
            state.onceFinished = false;
         } else {
            controller.stopLayer(AnimationController.BASE_LAYER, ANIMATION_BLEND_SECONDS);
            state.playing = requested;
            state.playingMode = mode;
            state.onceFinished = false;
         }
      }
      Map<String, String> requestedLayers = entity.animationLayers();
      for (String previous : new java.util.HashSet<>(state.layers.keySet())) {
         if (!requestedLayers.containsKey(previous)) {
            controller.stopLayer(previous, ANIMATION_BLEND_SECONDS);
            state.layers.remove(previous);
            state.finishedLayers.remove(previous);
         }
      }
      for (Map.Entry<String, String> layer : requestedLayers.entrySet()) {
         String clip = layer.getKey();
         String layerMode = layer.getValue();
         if (!state.instance.asset().animation(clip).isPresent()) continue;
         if (!layerMode.equals(state.layers.get(clip))) {
            controller.playLayer(clip, clip, playback(layerMode), 1f, AnimationBlendMode.OVERRIDE,
               clipMask(state.instance.asset(), clip));
            state.layers.put(clip, layerMode);
            state.finishedLayers.remove(clip);
         } else if ("once".equals(layerMode) && !state.finishedLayers.contains(clip)
            && controller.layer(clip).map(value -> !value.playing()).orElse(false)) {
            controller.stopLayer(clip, ANIMATION_BLEND_SECONDS);
            state.finishedLayers.add(clip);
         }
      }
      // The facial clip only moves eyelid and brow nodes, so it can run over idle or walk.
      if (state.instance.asset().animation("face-eyesClosed").isPresent()) {
         if (state.nextBlinkTick == 0) state.nextBlinkTick = entity.tickCount + 50 + Math.floorMod(entity.getId(), 45);
         if (state.blinkEndTick > 0 && entity.tickCount >= state.blinkEndTick) {
            controller.stopLayer("__blink", 0.14f);
            state.blinkEndTick = 0;
            state.nextBlinkTick = entity.tickCount + 75 + Math.floorMod(entity.getId() * 37 + entity.tickCount, 65);
         } else if (state.blinkEndTick == 0 && entity.tickCount >= state.nextBlinkTick) {
            controller.playLayer("__blink", "face-eyesClosed", playback("hold"), 1f,
               AnimationBlendMode.OVERRIDE, clipMask(state.instance.asset(), "face-eyesClosed"));
            state.blinkEndTick = entity.tickCount + 5;
         }
      }
   }

   private static PlaybackOptions playback(String mode) {
      return switch (mode) {
         case "once" -> new PlaybackOptions(1f, LoopMode.ONCE, ANIMATION_BLEND_SECONDS, 0);
         case "hold" -> new PlaybackOptions(1f, LoopMode.HOLD, ANIMATION_BLEND_SECONDS, 0);
         default -> new PlaybackOptions(1f, LoopMode.LOOP, ANIMATION_BLEND_SECONDS, 0);
      };
   }

   /** Overlay only the nodes keyed by this clip; all other nodes keep the base pose. */
   private static AnimationMask clipMask(GltfAsset asset, String clip) {
      int[] nodes = asset.animation(clip).orElseThrow().channels().stream()
         .mapToInt(AnimationChannel::node).distinct().toArray();
      return AnimationMask.ofNodes(asset.nodes().size(), nodes);
   }

   private void updateHead(ScriptNpcEntity entity, State state) {
      if (state.head == null) return;
      float wantedYaw = entity.lookYaw();
      float wantedPitch = entity.lookPitch();
      state.headYaw = Mth.rotLerp(0.2f, state.headYaw, wantedYaw);
      state.headPitch = Mth.lerp(0.2f, state.headPitch, wantedPitch);
      if (Math.abs(state.headYaw) + Math.abs(state.headPitch) < 0.01f) {
         state.head.postTransform(null);
      } else {
         float[] transform = new Matrix4f()
            .rotateY((float) Math.toRadians(-state.headYaw))
            .rotateX((float) Math.toRadians(state.headPitch))
            .get(new float[16]);
         state.head.postTransform(transform);
      }
   }

   private static final class State {
      final GltfInstance instance;
      final GltfNodeState head;
      float headYaw;
      float headPitch;
      String playing = "";
      String playingMode = "";
      boolean onceFinished;
      final Map<String, String> layers = new HashMap<>();
      final java.util.Set<String> finishedLayers = new java.util.HashSet<>();
      int nextBlinkTick;
      int blinkEndTick;
      double lastTime = -1;

      State(GltfInstance instance) {
         this.instance = instance;
         this.head = instance.nodes().all().stream()
            .filter(node -> node.name().equalsIgnoreCase("head") && node.definition().children().length > 0)
            .findFirst().orElse(null);
      }
   }

   private record CachedAsset(GltfAsset asset, ModelStamp stamp) { }
   private record ModelStamp(boolean present, FileTime modified, long size) { }
}
