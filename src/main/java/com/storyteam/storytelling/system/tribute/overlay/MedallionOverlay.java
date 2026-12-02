package com.storyteam.storytelling.system.tribute.overlay;

import com.mojang.math.Axis;
import com.storyteam.storytelling.system.time.core.TimeController;
import com.storyteam.storytelling.system.tribute.data.medallion.MedallionStage;
import com.storyteam.storytelling.system.tribute.storage.MedallionStageStorage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

public final class MedallionOverlay {
   public static final int LARGE_TEXTURE_SIZE = 216;
   public static final int SMALL_TEXTURE_SIZE = 62;

   public static void renderMedallion(MedallionStage.TextureSize size, GuiGraphics guiGraphics, int centerX, int centerY, float scale) {
      MedallionStage currentStage = MedallionStageStorage.getStage();
      if (currentStage != null) {
         int textureSize = size == MedallionStage.TextureSize.SMALL ? 62 : 216;
         ResourceLocation wheelTexture = currentStage.getWheelTexture(size);
         ResourceLocation frameTexture = currentStage.getFrameTexture(size);
         long time = TimeController.get().getTime() % 24000L;
         float shifted = (float)((time - 9000L + 24000L) % 24000L);
         float angle = 360.0F - shifted / 24000.0F * 360.0F;
         float scaledSize = (float)textureSize * scale;
         guiGraphics.pose().pushPose();
         guiGraphics.pose().translate((float)centerX, (float)centerY, 0.0F);
         guiGraphics.pose().scale(scale, scale, 1.0F);
         guiGraphics.pose().mulPose(Axis.ZP.rotationDegrees(angle));
         guiGraphics.blit(wheelTexture, -textureSize / 2, -textureSize / 2, 0.0F, 0.0F, textureSize, textureSize, textureSize, textureSize);
         guiGraphics.pose().popPose();
         guiGraphics.pose().pushPose();
         guiGraphics.pose().scale(scale, scale, 1.0F);
         guiGraphics.blit(
            frameTexture,
            (int)(((float)centerX - scaledSize / 2.0F) / scale),
            (int)(((float)centerY - scaledSize / 2.0F) / scale),
            0.0F,
            0.0F,
            textureSize,
            textureSize,
            textureSize,
            textureSize
         );
         guiGraphics.pose().popPose();
      }
   }

}
