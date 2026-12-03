package com.storyteam.storytelling.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.storyteam.storytelling.St;
import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.script.story.StoryWorkspace;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Local, per-screen PNG overrides. Open the screen again to apply changes. */
final class StoryChatTextures implements AutoCloseable {
   private static final int MAX_BYTES = 4 * 1024 * 1024;
   private static final int MAX_SIDE = 2048;

   enum Part {
      PANEL("panel", 64, 64),
      ENTRY("entry", 48, 32),
      AVATAR("avatar", 24, 24);

      final String file;
      final Sprite fallback;

      Part(String name, int width, int height) {
         file = name + ".png";
         fallback = new Sprite(St.tx("gui/engine/chat_history/" + file), width, height);
      }
   }

   private record Sprite(ResourceLocation id, int width, int height) { }
   private final Minecraft client;
   private final EnumMap<Part, Sprite> overrides = new EnumMap<>(Part.class);

   StoryChatTextures(Minecraft client) {
      this.client = client;
      Path activeAssets = StoryWorkspace.assets();
      Path primary = StoryWorkspace.guiAssets();
      Path legacy = activeAssets.resolve("gui");
      for (Part part : Part.values()) {
         Sprite override = load(primary, part);
         if (override == null && !primary.equals(legacy)) override = load(legacy, part);
         if (override != null) overrides.put(part, override);
      }
   }

   private Sprite load(Path root, Part part) {
      Path path = root.resolve("chat_history").resolve(part.file);
      if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
      try {
         // Do not read through a symlink outside this instance's asset directory.
         Path game = client.gameDirectory.toPath().toRealPath();
         Path real = path.toRealPath();
         if (!real.startsWith(game) || !real.startsWith(root.toRealPath())) {
            throw new IOException("GUI override is outside the game instance's GUI folder");
         }
         byte[] bytes;
         try (var in = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes(MAX_BYTES + 1);
         }
         if (bytes.length > MAX_BYTES) throw new IOException("PNG is larger than 4 MiB");
         try (DataInputStream header = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (header.readLong() != 0x89504E470D0A1A0AL || header.readInt() != 13 || header.readInt() != 0x49484452) {
               throw new IOException("Expected a PNG with an IHDR header");
            }
            int width = header.readInt();
            int height = header.readInt();
            if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE) {
               throw new IOException("PNG dimensions must be between 1 and 2048 pixels");
            }
            NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
            DynamicTexture texture = null;
            boolean registered = false;
            try {
               texture = new DynamicTexture(image);
               ResourceLocation id = client.getTextureManager().register("tellingengine_chat_history", texture);
               registered = true;
               return new Sprite(id, width, height);
            } finally {
               if (!registered) {
                  if (texture != null) texture.close();
                  else image.close();
               }
            }
         }
      } catch (IOException | RuntimeException error) {
         Storytelling.LOG.warn("Could not load story chat GUI override {}: {}", part.file, error.getMessage());
         return null;
      }
   }

   void draw(GuiGraphics graphics, Part part, int x, int y, int width, int height) {
      Sprite sprite = overrides.getOrDefault(part, part.fallback);
      EngineGuiTextures.blit(graphics, sprite.id(), x, y, width, height, sprite.width(), sprite.height());
   }

   @Override public void close() {
      for (Sprite sprite : overrides.values()) client.getTextureManager().release(sprite.id());
      overrides.clear();
   }
}
