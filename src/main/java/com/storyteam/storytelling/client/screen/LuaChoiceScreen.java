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
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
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
   private int promptScroll;
   private List<FormattedCharSequence> promptLines = List.of();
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
      int buttonWidth = Math.max(1, Math.min(166, width - 18));
      promptLines = font.split(title, Math.max(1, width - 2 * promptX() - 10));
      promptScroll = Mth.clamp(promptScroll, 0, maxPromptScroll());
      int y = 8;
      for (int i = 0; i < labels.length; i++) {
         if (labels[i] == null) continue;
         int number = i + 1;
         ChoiceButton button = new ChoiceButton(8, y, buttonWidth, Component.literal(number + ". " + labels[i]), textured, theme, b -> {
            Network.sendToServer(new PacketLuaChoiceSelection(scriptId, actionIndex, token, number));
            onClose();
         });
         buttons.add(addRenderableWidget(button));
         y += button.getHeight() + 5;
      }
      contentHeight = y;
      positionButtons();
   }

   private int footerHeight() { return Math.min(80, Math.max(24, height / 2)); }
   private int choiceHeight() { return Math.max(1, height - footerHeight()); }
   private int promptX() { return Math.min(36, Math.max(6, width / 10)); }
   private int promptY() { return choiceHeight() + Math.min(30, Math.max(16, footerHeight() / 2)); }
   private int promptVisibleLines() { return Math.max(1, (height - promptY() - 3) / font.lineHeight); }
   private int maxPromptScroll() { return Math.max(0, promptLines.size() - promptVisibleLines()); }
   private int maxChoiceScroll() { return Math.max(0, contentHeight - choiceHeight()); }

   private void positionButtons() {
      scroll = Mth.clamp(scroll, 0, maxChoiceScroll());
      int y = 8 - scroll;
      for (ChoiceButton button : buttons) {
         button.setY(y);
         y += button.getHeight() + 5;
      }
   }

   @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
      return mouseY >= 0 && mouseY < choiceHeight() && super.mouseClicked(mouseX, mouseY, button);
   }

   @Override public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
      int direction = (int) Math.signum(amount);
      if (mouseY >= choiceHeight()) promptScroll = Mth.clamp(promptScroll - direction, 0, maxPromptScroll());
      else {
         scroll -= direction * 20;
         positionButtons();
      }
      return direction != 0;
   }

   @Override public void setFocused(GuiEventListener focused) {
      super.setFocused(focused);
      if (focused instanceof ChoiceButton button) {
         if (button.getY() < 0 || button.getHeight() >= choiceHeight()) scroll += button.getY();
         else if (button.getY() + button.getHeight() > choiceHeight()) {
            scroll += button.getY() + button.getHeight() - choiceHeight();
         }
         positionButtons();
      }
   }

   @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
      int direction = switch (key) {
         case GLFW.GLFW_KEY_PAGE_UP -> -1;
         case GLFW.GLFW_KEY_PAGE_DOWN -> 1;
         default -> 0;
      };
      if (direction == 0) return super.keyPressed(key, scanCode, modifiers);
      if (hasShiftDown()) promptScroll = Mth.clamp(promptScroll + direction * promptVisibleLines(), 0, maxPromptScroll());
      else {
         scroll += direction * Math.max(10, choiceHeight() - 10);
         positionButtons();
      }
      return true;
   }

   @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      int shadowHeight = Math.min(270, height);
      if (!theme.drawOverride(graphics, Part.SHADOW, 0, height - shadowHeight, width, shadowHeight)) {
         if (textured) drawTexture(graphics, SHADOW, 0, height - shadowHeight, width, shadowHeight, 480, 270);
         else {
            graphics.fill(0, choiceHeight(), width, height, 0xEB101C28);
            graphics.fill(0, choiceHeight(), width, choiceHeight() + 1, 0xFF3B647E);
         }
      }
      int titleX = Math.min(80, width / 2);
      int plateWidth = Math.min(103, Math.max(1, width - 12));
      int plateX = Math.max(6, titleX - plateWidth / 2);
      int plateY = Math.min(choiceHeight() + 18, promptY() - 4);
      if (!theme.drawOverride(graphics, Part.NAMEPLATE, plateX, plateY, plateWidth, 3)) {
         if (theme.palette.accent() != null) {
            graphics.fill(plateX, plateY, plateX + plateWidth, plateY + 3, theme.palette.accent());
         } else if (textured) {
            drawTexture(graphics, NAMEPLATE, plateX, plateY, plateWidth, 3, 103, 3);
         }
      }
      graphics.drawCenteredString(font, Component.literal("ВЫБОР"), titleX, choiceHeight() + 5,
         StoryGuiPalette.or(theme.palette.title(), TEXT_COLOR));
      graphics.enableScissor(0, promptY(), width, height);
      try {
         int end = Math.min(promptLines.size(), promptScroll + promptVisibleLines());
         for (int i = promptScroll; i < end; i++) {
            graphics.drawString(font, promptLines.get(i), promptX(), promptY() + (i - promptScroll) * font.lineHeight,
               StoryGuiPalette.or(theme.palette.text(), TEXT_COLOR), false);
         }
         drawScrollBar(graphics, width - 5, promptY(), height - promptY(), maxPromptScroll(), promptScroll);
      } finally {
         graphics.disableScissor();
      }
      graphics.enableScissor(0, 0, width, choiceHeight());
      try {
         super.render(graphics, mouseX, mouseY < choiceHeight() ? mouseY : -1, partialTick);
      } finally {
         graphics.disableScissor();
      }
      drawScrollBar(graphics, buttons.isEmpty() ? width - 5 : buttons.get(0).getWidth() + 12,
         0, choiceHeight(), maxChoiceScroll(), scroll);
   }

   private void drawScrollBar(GuiGraphics graphics, int x, int top, int span, int maximum, int value) {
      if (maximum <= 0 || span <= 0) return;
      int size = Math.min(span, Math.max(4, span * span / (span + maximum)));
      int y = top + (span - size) * value / maximum;
      graphics.fill(x, top, x + 2, top + span, 0xFF324055);
      graphics.fill(x, y, x + 2, y + size, StoryGuiPalette.or(theme.palette.accent(), 0xFFBD935E));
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

      ChoiceButton(int x, int y, int width, Component label, boolean textured, StoryScreenTheme theme, OnPress onPress) {
         super(x, y, width, 1, label, onPress, DEFAULT_NARRATION);
         this.textured = textured;
         this.theme = theme;
         var font = Minecraft.getInstance().font;
         lines = font.split(label, Math.max(1, width - 27));
         setHeight(30 + lines.size() * font.lineHeight);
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
            textY += Minecraft.getInstance().font.lineHeight;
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
