package com.storyteam.storytelling.client.content.overlays;

import com.mojang.blaze3d.systems.RenderSystem;
import com.storyteam.storytelling.EngineProfile;
import com.storyteam.storytelling.St;
import com.storyteam.storytelling.script.story.npc.NpcPortraits;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Shared presentation for a live story line and the same line in the archive. */
public final class StoryDialogue {
   public static final int PORTRAIT_SIZE = 20;

   private StoryDialogue() { }

   public static Component text(Message message) {
      // Siblings keep independent styles: the NPC name must not tint the dialogue.
      return Component.empty().append(message.speakerName()).append(message.flavor())
         .append(Component.literal(":").withStyle(ChatFormatting.WHITE)).append(" ").append(message.message());
   }

   public static void drawPortrait(GuiGraphics graphics, Font font, String speaker, int x, int y, float alpha) {
      if (NpcPortraits.draw(graphics, speaker, x, y, PORTRAIT_SIZE, alpha)) return;
      String icon = speaker != null && speaker.startsWith("glb:") ? "unknown" : speaker;
      if (EngineProfile.engineOnly() || icon == null || !icon.matches("[a-z0-9_./-]+") || icon.contains("..")) {
         graphics.drawCenteredString(font, "?", x + PORTRAIT_SIZE / 2, y + PORTRAIT_SIZE / 2 - 4,
            Math.max(4, (int) (alpha * 255)) << 24 | 0xFFFFFF);
         return;
      }
      ResourceLocation texture = St.id("textures/gui/chat/" + icon + ".png");
      RenderSystem.enableBlend();
      RenderSystem.setShaderTexture(0, texture);
      RenderSystem.setShader(GameRenderer::getPositionTexShader);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
      graphics.blit(texture, x, y, 0.0F, 0.0F, PORTRAIT_SIZE, PORTRAIT_SIZE, 20, 20);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      RenderSystem.disableBlend();
   }
}
