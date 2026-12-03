package com.storyteam.storytelling.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.script.story.StoryWorkspace;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Local, per-screen PNG overrides. Open the screen again to apply changes. */
final class StoryScreenTheme implements AutoCloseable {
   private static final int MAX_BYTES = 4 * 1024 * 1024;
   private static final int MAX_SIDE = 2048;

   enum ScreenKind {
      HISTORY("chat_history"), CHOICE("choice");

      final String folder;

      ScreenKind(String folder) { this.folder = folder; }
   }

   enum Part {
      PANEL(ScreenKind.HISTORY, "panel"),
      ENTRY(ScreenKind.HISTORY, "entry"),
      AVATAR(ScreenKind.HISTORY, "avatar"),
      SHADOW(ScreenKind.CHOICE, "dialog_shadow"),
      NAMEPLATE(ScreenKind.CHOICE, "dialog_name"),
      TOP(ScreenKind.CHOICE, "answer_top"),
      MID(ScreenKind.CHOICE, "answer_mid"),
      BOTTOM(ScreenKind.CHOICE, "answer_bottom"),
      TOP_SELECTED(ScreenKind.CHOICE, "answer_top_selected"),
      MID_SELECTED(ScreenKind.CHOICE, "answer_mid_selected"),
      BOTTOM_SELECTED(ScreenKind.CHOICE, "answer_bottom_selected");

      final ScreenKind kind;
      final String file;

      Part(ScreenKind kind, String name) {
         this.kind = kind;
         this.file = name + ".png";
      }
   }

   private record Sprite(ResourceLocation id, int width, int height) { }
   private final Minecraft client;
   private final EnumMap<Part, Sprite> overrides = new EnumMap<>(Part.class);

   final StoryGuiPalette palette;

   StoryScreenTheme(Minecraft client, ScreenKind kind) {
      this.client = client;
      Path activeAssets = StoryWorkspace.assets();
      Path primary = StoryWorkspace.guiAssets();
      Path legacy = activeAssets.resolve("gui");
      palette = loadPalette(primary);
      for (Part part : Part.values()) {
         if (part.kind != kind) continue;
         Sprite override = load(primary, part);
         if (override == null && !primary.equals(legacy)) override = load(legacy, part);
         if (override != null) overrides.put(part, override);
      }
   }

   private byte[] read(Path root, Path path, int limit) throws IOException {
      Path game = client.gameDirectory.toPath().toRealPath();
      Path real = path.toRealPath();
      if (!real.startsWith(game) || !real.startsWith(root.toRealPath())) {
         throw new IOException("GUI override is outside the game instance's GUI folder");
      }
      try (var in = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS)) {
         byte[] bytes = in.readNBytes(limit + 1);
         if (bytes.length > limit) throw new IOException("File exceeds " + limit + " bytes");
         return bytes;
      }
   }

   private StoryGuiPalette loadPalette(Path root) {
      Path path = root.resolve("theme.json");
      if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return StoryGuiPalette.DEFAULT;
      try {
         return StoryGuiPalette.parse(new String(read(root, path, 8192), StandardCharsets.UTF_8));
      } catch (IOException | RuntimeException error) {
         Storytelling.LOG.warn("Could not load story GUI theme.json: {}", error.getMessage());
         return StoryGuiPalette.DEFAULT;
      }
   }

   private Sprite load(Path root, Part part) {
      Path path = root.resolve(part.kind.folder).resolve(part.file);
      if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
      try {
         byte[] bytes = read(root, path, MAX_BYTES);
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
               ResourceLocation id = client.getTextureManager().register("tellingengine_theme_" + part.kind.folder, texture);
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
         Storytelling.LOG.warn("Could not load story GUI override {}/{}: {}", part.kind.folder, part.file, error.getMessage());
         return null;
      }
   }

   boolean drawOverride(GuiGraphics graphics, Part part, int x, int y, int width, int height) {
      Sprite sprite = overrides.get(part);
      if (sprite == null) return false;
      EngineGuiTextures.blit(graphics, sprite.id(), x, y, width, height, sprite.width(), sprite.height());
      return true;
   }

   @Override public void close() {
      for (Sprite sprite : overrides.values()) client.getTextureManager().release(sprite.id());
      overrides.clear();
   }
}
