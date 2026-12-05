package com.storyteam.storytelling.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

final class EngineGuiTextures {
   static boolean available(Minecraft client, ResourceLocation... textures) {
      if (client == null) return false;
      var resources = client.getResourceManager();
      for (ResourceLocation texture : textures) {
         if (resources.getResource(texture).isEmpty()) return false;
      }
      return true;
   }

   static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                    int width, int height, int texWidth, int texHeight) {
      blitRegion(graphics, texture, x, y, width, height, 0F, 0F, texWidth, texHeight, texWidth, texHeight);
   }

   static void blitRegion(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                          float u, float v, int regionWidth, int regionHeight, int texWidth, int texHeight) {
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      graphics.blit(texture, x, y, width, height, u, v, regionWidth, regionHeight, texWidth, texHeight);
      RenderSystem.disableBlend();
   }

   private EngineGuiTextures() { }
}
