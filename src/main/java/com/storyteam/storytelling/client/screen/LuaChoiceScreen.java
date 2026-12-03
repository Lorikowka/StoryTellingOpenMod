package com.storyteam.storytelling.client.screen;

import com.storyteam.storytelling.EngineProfile;
import com.storyteam.storytelling.client.screen.StoryScreenTheme.Part;
import com.storyteam.storytelling.St;
import com.storyteam.storytelling.net.PacketLuaChoiceSelection;
import com.storyteam.storytelling.util.RenderTools;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.zeith.hammerlib.net.Network;

/** Lua choices styled after the original Storytelling dialog, without its old dialog lifecycle. */
public final class LuaChoiceScreen extends Screen {
   private static final ResourceLocation SHADOW = dialogTexture("dialog_shadow");
   private static final ResourceLocation NAMEPLATE = dialogTexture("dialog_name");
   private static final int TEXT_COLOR = 0x42C7FF;
   private final int scriptId;
   private final int actionIndex;
   private final UUID token;
   private final String[] labels;
   private final List<ChoiceButton> buttons = new ArrayList<>();
   private int contentHeight;
   private int scroll;
   private boolean textured;
   private StoryScreenTheme theme;

   public LuaChoiceScreen(int scriptId, int actionIndex, UUID token, String prompt, String[] labels) {
      super(Component.literal(prompt));
      this.scriptId = scriptId;
      this.actionIndex = actionIndex;
      this.token = token;
      this.labels = labels;
   }

   public boolean matches(int scriptId, int actionIndex) {
      return this.scriptId == scriptId && this.actionIndex == actionIndex;
   }

   boolean matches(int scriptId, int actionIndex, UUID token) {
      return matches(scriptId, actionIndex) && this.token.equals(token);
   }

   private static ResourceLocation dialogTexture(String name) {
      return St.tx((EngineProfile.engineOnly() ? "gui/engine/dialog/" : "gui/dialog/") + name);
   }

   @Override protected void init() {
      if (theme == null) theme = new StoryScreenTheme(minecraft, StoryScreenTheme.ScreenKind.CHOICE);
      textured = !EngineProfile.engineOnly() || EngineGuiTextures.available(minecraft, SHADOW, NAMEPLATE,
         ChoiceButton.TOP, ChoiceButton.MID, ChoiceButton.BOTTOM,
         ChoiceButton.TOP_SELECTED, ChoiceButton.MID_SELECTED, ChoiceButton.BOTTOM_SELECTED);
      buttons.clear();
      int y = 8;
      for (int i = 0; i < labels.length; i++) {
         if (labels[i] == null) continue;
         int number = i + 1;
         ChoiceButton button = new ChoiceButton(8, y, Component.literal(number + ". " + labels[i]), textured, theme, b -> {
            Network.sendToServer(new PacketLuaChoiceSelection(scriptId, actionIndex, token, number));
            onClose();
         });
         buttons.add(addRenderableWidget(button));
         y += button.getHeight() + 5;
      }
      contentHeight = y;
      positionButtons();
   }

   private void positionButtons() {
      int y = 8 - scroll;
      for (ChoiceButton button : buttons) {
         button.setY(y);
         button.active = y + button.getHeight() <= height - 80 && y >= 0;
         y += button.getHeight() + 5;
      }
   }

   @Override public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
      int maxScroll = Math.max(0, contentHeight - (height - 80));
      scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(amount) * 20));
      positionButtons();
      return true;
   }

   @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      int shadowHeight = Math.min(270, height);
      if (!theme.drawOverride(graphics, Part.SHADOW, 0, height - shadowHeight, width, shadowHeight)) {
         if (textured) drawTexture(graphics, SHADOW, 0, height - shadowHeight, width, shadowHeight, 480, 270);
         else {
            graphics.fill(0, height - 79, width, height, 0xEB101C28);
            graphics.fill(0, height - 79, width, height - 78, 0xFF3B647E);
         }
      }
      if (!theme.drawOverride(graphics, Part.NAMEPLATE, 28, height - 62, 103, 3)) {
         if (theme.palette.accent() != null) {
            graphics.fill(28, height - 62, 131, height - 59, theme.palette.accent());
         } else if (textured) {
            drawTexture(graphics, NAMEPLATE, 28, height - 62, 103, 3, 103, 3);
         }
      }
      graphics.drawCenteredString(font, Component.literal("ВЫБОР"), 80, height - 72,
         StoryGuiPalette.or(theme.palette.title(), TEXT_COLOR));
      List<FormattedCharSequence> prompt = font.split(title, Math.max(100, width - 160));
      for (int i = 0; i < prompt.size() && i < 4; i++) {
         graphics.drawString(font, prompt.get(i), 36, height - 50 + i * 9, StoryGuiPalette.or(theme.palette.text(), TEXT_COLOR), false);
      }
      graphics.enableScissor(0, 0, width, Math.max(0, height - 80));
      try {
         super.render(graphics, mouseX, mouseY, partialTick);
      } finally {
         graphics.disableScissor();
      }
   }

   private static void drawTexture(GuiGraphics graphics, ResourceLocation texture, int x, int y,
                                   int width, int height, int texWidth, int texHeight) {
      if (EngineProfile.engineOnly()) {
         EngineGuiTextures.blit(graphics, texture, x, y, width, height, texWidth, texHeight);
      } else {
         RenderTools.bindText(texture);
         RenderTools.blitWithBlend(graphics, x, y, width, height, 0, 0, texWidth, texHeight, texWidth, texHeight, 1);
      }
   }

   @Override public void removed() {
      if (theme != null) theme.close();
      theme = null;
      super.removed();
   }

   @Override public boolean isPauseScreen() { return false; }

   private static final class ChoiceButton extends Button {
      private static final ResourceLocation TOP = dialogTexture("answer_top");
      private static final ResourceLocation MID = dialogTexture("answer_mid");
      private static final ResourceLocation BOTTOM = dialogTexture("answer_bottom");
      private static final ResourceLocation TOP_SELECTED = dialogTexture("answer_top_selected");
      private static final ResourceLocation MID_SELECTED = dialogTexture("answer_mid_selected");
      private static final ResourceLocation BOTTOM_SELECTED = dialogTexture("answer_bottom_selected");
      private final List<FormattedCharSequence> lines;

      private final boolean textured;
      private final StoryScreenTheme theme;

      ChoiceButton(int x, int y, Component label, boolean textured, StoryScreenTheme theme, OnPress onPress) {
         super(x, y, 166, buttonHeight(label), label, onPress, DEFAULT_NARRATION);
         this.textured = textured;
         this.theme = theme;
         lines = Minecraft.getInstance().font.split(label, 139);
      }

      private static int buttonHeight(Component label) {
         return 30 + Minecraft.getInstance().font.split(label, 139).size() * 9;
      }

      @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
         boolean selected = isHoveredOrFocused();
         if (!textured) {
            int x = getX(), y = getY();
            graphics.fill(x, y, x + getWidth(), y + getHeight(), selected ? 0xFF5ABCE4 : 0xFF385569);
            graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1,
               selected ? 0xF029495D : 0xE8172734);
         }
         drawSegment(graphics, selected ? Part.TOP_SELECTED : Part.TOP, selected ? TOP_SELECTED : TOP, getY(), 16);
         drawSegment(graphics, selected ? Part.MID_SELECTED : Part.MID, selected ? MID_SELECTED : MID,
            getY() + 16, getHeight() - 32);
         drawSegment(graphics, selected ? Part.BOTTOM_SELECTED : Part.BOTTOM, selected ? BOTTOM_SELECTED : BOTTOM,
            getY() + getHeight() - 16, 16);
         int textY = getY() + 15;
         for (FormattedCharSequence line : lines) {
            graphics.drawString(Minecraft.getInstance().font, line, getX() + 15, textY, StoryGuiPalette.or(theme.palette.text(), TEXT_COLOR), false);
            textY += 9;
         }
      }

      private void drawSegment(GuiGraphics graphics, Part part, ResourceLocation texture, int y, int segmentHeight) {
         if (segmentHeight <= 0) return;
         if (!theme.drawOverride(graphics, part, getX(), y, getWidth(), segmentHeight) && textured) {
            drawTexture(graphics, texture, getX(), y, getWidth(), segmentHeight, 166, 16);
         }
      }
   }
}
