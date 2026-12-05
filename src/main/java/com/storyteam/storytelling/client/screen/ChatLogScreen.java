package com.storyteam.storytelling.client.screen;

import com.storyteam.storytelling.St;
import com.storyteam.storytelling.net.PacketStoryHistoryRequest;
import com.storyteam.storytelling.client.content.overlays.Message;
import com.storyteam.storytelling.script.story.npc.NpcPortraits;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import org.zeith.hammerlib.net.Network;

public final class ChatLogScreen extends Screen {
   private static final ResourceLocation PANEL = St.tx("gui/engine/chat_history/panel");
   private static final ResourceLocation BACKGROUND = St.tx("gui/engine/chat_history/background");
   private static final ResourceLocation HEADER = St.tx("gui/engine/chat_history/header");
   private static final ResourceLocation FOOTER = St.tx("gui/engine/chat_history/footer");
   private static final int HEADER_HEIGHT = 34;
   private static final int FOOTER_HEIGHT = 23;
   private static final ResourceLocation ENTRY = St.tx("gui/engine/chat_history/entry");
   private static final ResourceLocation AVATAR = St.tx("gui/engine/chat_history/avatar");
   private static final int ICON = 22;
   private static final int GAP = 5;
   private static final int NAME = 0xC6D9E7;
   private static final int TEXT = 0xD6E3EB;
   private static final int MUTED = 0x9FB2C4;
   private static final int ACCENT = 0xFFBD935E;
   private List<Message> messages = List.of();
   private List<Row> rows = List.of();
   private StoryScreenTheme theme;
   private boolean legacyBase;
   private boolean layeredSprites;
   private UUID request;
   private int requestTicks;
   private boolean received;
   private int totalHeight;
   private int scrollFromBottom;

   private record Row(Message message, List<FormattedCharSequence> name, List<FormattedCharSequence> body, int height) { }

   public ChatLogScreen() {
      super(Component.translatable("tellingengine.chat_history.title"));
   }

   @Override protected void init() {
      if (theme == null) {
         theme = new StoryScreenTheme(minecraft, StoryScreenTheme.ScreenKind.HISTORY);
         var resources = minecraft.getResourceManager();
         layeredSprites = EngineGuiTextures.available(minecraft, BACKGROUND, HEADER, FOOTER);
         boolean legacyPack = resources.getResourceStack(PANEL).size() > 1
            && List.of(BACKGROUND, HEADER, FOOTER).stream().noneMatch(id -> resources.getResourceStack(id).size() > 1);
         legacyBase = theme.hasOverride(StoryScreenTheme.Part.PANEL) || legacyPack;
         request = UUID.randomUUID();
         requestTicks = 0;
         received = false;
         messages = List.of();
         if (minecraft.getConnection() != null) Network.sendToServer(new PacketStoryHistoryRequest(request));
      }
      measureRows();
   }

   public void receive(UUID id, List<Message> history) {
      if (!id.equals(request)) return;
      received = true;
      messages = history;
      measureRows();
   }

   @Override public void tick() {
      if (!received && ++requestTicks == 22 && minecraft.getConnection() != null) {
         Network.sendToServer(new PacketStoryHistoryRequest(request));
      }
   }

   private void measureRows() {
      int textWidth = Math.max(1, panelWidth() - 24 - rowTextInset() - 5);
      List<Row> measured = new ArrayList<>(messages.size());
      totalHeight = 0;
      for (Message message : messages) {
         // Keep name and body in separate styled components so a name color
         // (including old saved messages) cannot tint the dialogue.
         List<FormattedCharSequence> name = font.split(
            Component.empty().append(message.speakerName()).append(message.flavor()), textWidth
         );
         List<FormattedCharSequence> body = font.split(message.message(), textWidth);
         int lines = name.size() + body.size();
         int rowHeight = Math.max(iconSize() + 12, 12 + lines * font.lineHeight + 3);
         measured.add(new Row(message, name, body, rowHeight));
         totalHeight += rowHeight + GAP;
      }
      rows = List.copyOf(measured);
      totalHeight = Math.max(0, totalHeight - GAP);
   }

   private int panelWidth() { return Math.min(380, Math.max(1, width - 18)); }
   private int panelHeight() { return Math.min(250, Math.max(1, height - 14)); }
   private int iconSize() { return panelWidth() >= 150 ? ICON : 0; }
   private int rowTextInset() { return iconSize() == 0 ? 6 : ICON + 13; }
   private String fitLabel(Component text) {
      return font.plainSubstrByWidth(text.getString(), Math.max(1, panelWidth() - 24));
   }
   private int viewHeight() { return Math.max(1, panelHeight() - HEADER_HEIGHT - FOOTER_HEIGHT); }
   private int maxScroll() { return Math.max(0, totalHeight - viewHeight()); }

   @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      renderBackground(graphics);
      int x = (width - panelWidth()) / 2;
      int y = (height - panelHeight()) / 2;
      int right = x + panelWidth();
      int bottom = y + panelHeight();
      int top = y + HEADER_HEIGHT;
      int end = top + viewHeight();

      drawPanel(graphics, x, y);
      graphics.renderOutline(x, y, panelWidth(), panelHeight(), 0xFF455A70);
      graphics.fill(x + 1, y + 1, right - 1, y + 3, StoryGuiPalette.or(theme.palette.accent(), ACCENT));
      graphics.drawString(font, fitLabel(title), x + 12, y + 11, StoryGuiPalette.or(theme.palette.title(), 0xF5E3C5));
      graphics.drawString(font, fitLabel(Component.translatable("tellingengine.chat_history.subtitle")), x + 12, y + 22, StoryGuiPalette.or(theme.palette.muted(), MUTED), false);
      graphics.fill(x + 9, top - 2, right - 9, top - 1, 0xFF384A60);
      graphics.fill(x + 9, end + 4, right - 9, end + 5, 0xFF384A60);
      graphics.drawCenteredString(font, fitLabel(Component.translatable("tellingengine.chat_history.footer")), width / 2, bottom - 13, StoryGuiPalette.or(theme.palette.muted(), MUTED));

      if (rows.isEmpty()) {
         String state = received ? "empty" : requestTicks < 100 ? "loading" : "unavailable";
         graphics.drawCenteredString(font, fitLabel(Component.translatable("tellingengine.chat_history." + state)),
            width / 2, (top + end) / 2 - 4, StoryGuiPalette.or(theme.palette.text(), TEXT));
         return;
      }

      int maximum = maxScroll();
      scrollFromBottom = Mth.clamp(scrollFromBottom, 0, maximum);
      int drawY = top - maximum + scrollFromBottom;
      graphics.enableScissor(x + 8, top, right - 8, end);
      try {
         for (Row row : rows) {
            if (drawY + row.height() > top && drawY < end) drawRow(graphics, row, x + 9, drawY, panelWidth() - 24);
            drawY += row.height() + GAP;
            if (drawY >= end) break;
         }
      } finally {
         graphics.disableScissor();
      }
      if (maximum > 0) {
         int trackX = right - 11;
         int thumb = Math.max(6, viewHeight() * viewHeight() / totalHeight);
         int thumbY = top + (viewHeight() - thumb) * (maximum - scrollFromBottom) / maximum;
         graphics.fill(trackX, top, trackX + 2, end, 0xFF324055);
         graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumb, StoryGuiPalette.or(theme.palette.accent(), ACCENT));
      }
   }

   private void drawPanel(GuiGraphics graphics, int x, int y) {
      int width = panelWidth();
      int height = panelHeight();
      // A custom legacy panel still provides the background and any unedited edges.
      // An explicitly replaced background opts into the layered theme instead.
      boolean useDefaults = layeredSprites
         && (!legacyBase || theme.hasOverride(StoryScreenTheme.Part.BACKGROUND));
      if (!theme.drawOverride(graphics, StoryScreenTheme.Part.BACKGROUND, x, y, width, height)) {
         if (useDefaults) EngineGuiTextures.blit(graphics, BACKGROUND, x, y, width, height, 64, 64);
         else drawSprite(graphics, StoryScreenTheme.Part.PANEL, PANEL, x, y, width, height, 64, 64);
      }
      int header = Math.min(HEADER_HEIGHT, height);
      int footer = Math.min(FOOTER_HEIGHT, height - header);
      if (header > 0 && !theme.drawOverride(graphics, StoryScreenTheme.Part.HEADER, x, y, width, header) && useDefaults) {
         EngineGuiTextures.blit(graphics, HEADER, x, y, width, header, 64, HEADER_HEIGHT);
      }
      if (footer > 0 && !theme.drawOverride(graphics, StoryScreenTheme.Part.FOOTER, x, y + height - footer, width, footer) && useDefaults) {
         EngineGuiTextures.blit(graphics, FOOTER, x, y + height - footer, width, footer, 64, FOOTER_HEIGHT);
      }
   }

   private void drawRow(GuiGraphics graphics, Row row, int x, int y, int width) {
      drawSprite(graphics, StoryScreenTheme.Part.ENTRY, ENTRY, x, y, width, row.height(), 48, 32);
      graphics.fill(x, y, x + 1, y + row.height(), 0xFF596F86);
      Message message = row.message();
      if (iconSize() > 0) {
         int iconX = x + 6;
         int iconY = y + 6;
         drawSprite(graphics, StoryScreenTheme.Part.AVATAR, AVATAR, iconX, iconY, ICON, ICON, 24, 24);
         if (!NpcPortraits.draw(graphics, message.speaker(), iconX + 1, iconY + 1, ICON - 2, 1F)) {
            String icon = message.speaker();
            if (icon.matches("[a-z0-9_./-]+") && !icon.contains("..")) {
               ResourceLocation legacy = St.tx("gui/chat/" + icon);
               if (minecraft.getResourceManager().getResource(legacy).isPresent()) {
                  EngineGuiTextures.blit(graphics, legacy, iconX + 1, iconY + 1, ICON - 2, ICON - 2, 20, 20);
               }
            }
         }
      }
      int textX = x + rowTextInset();
      int textY = y + 6;
      for (FormattedCharSequence line : row.name()) {
         graphics.drawString(font, line, textX, textY, NAME, false);
         textY += font.lineHeight;
      }
      textY += 3;
      for (FormattedCharSequence line : row.body()) {
         graphics.drawString(font, line, textX, textY, StoryGuiPalette.or(theme.palette.text(), TEXT), false);
         textY += font.lineHeight;
      }
   }

   private void drawSprite(GuiGraphics graphics, StoryScreenTheme.Part part, ResourceLocation fallback,
                           int x, int y, int width, int height, int texWidth, int texHeight) {
      if (!theme.drawOverride(graphics, part, x, y, width, height)) {
         EngineGuiTextures.blit(graphics, fallback, x, y,
            width, height, texWidth, texHeight);
      }
   }

   @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
      if (maxScroll() == 0) return super.mouseScrolled(mouseX, mouseY, delta);
      scrollFromBottom = Mth.clamp(scrollFromBottom + (int)Math.round(delta * 22), 0, maxScroll());
      return true;
   }

   @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
      switch (key) {
         case GLFW.GLFW_KEY_HOME -> scrollFromBottom = maxScroll();
         case GLFW.GLFW_KEY_END -> scrollFromBottom = 0;
         case GLFW.GLFW_KEY_PAGE_UP -> scrollFromBottom = Math.min(maxScroll(), scrollFromBottom + viewHeight());
         case GLFW.GLFW_KEY_PAGE_DOWN -> scrollFromBottom = Math.max(0, scrollFromBottom - viewHeight());
         default -> { return super.keyPressed(key, scanCode, modifiers); }
      }
      return true;
   }

   @Override public void removed() {
      if (theme != null) theme.close();
      theme = null;
      super.removed();
   }

   @Override public boolean isPauseScreen() { return received || requestTicks >= 100; }
}
