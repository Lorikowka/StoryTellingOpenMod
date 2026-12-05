package com.storyteam.storytelling.client.screen;

import com.storyteam.storytelling.St;
import com.storyteam.storytelling.net.PacketStoryHistoryRequest;
import com.storyteam.storytelling.client.content.overlays.Message;
import com.storyteam.storytelling.client.content.overlays.StoryDialogue;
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
   private static final int ICON = StoryDialogue.PORTRAIT_SIZE;
   private static final int GAP = 5;
   private static final int TEXT = 0xD6E3EB;
   private static final int MUTED = 0x9FB2C4;
   private static final int ACCENT = 0xFF7892A2;
   private static final int REPLY_BACKGROUND = 0xA0191D22;
   private List<Message> messages = List.of();
   private List<Row> rows = List.of();
   private StoryScreenTheme theme;
   private StoryHistoryLayout layout;
   private boolean legacyBase;
   private boolean layeredSprites;
   private boolean packBackground;
   private UUID request;
   private int requestTicks;
   private boolean received;
   private int totalHeight;
   private int scrollFromBottom;

   private record Row(Message message, List<FormattedCharSequence> lines, int height, int width) { }

   public ChatLogScreen() {
      super(Component.literal("История чата"));
   }

   @Override protected void init() {
      layout = StoryHistoryLayout.fit(width, height);
      if (theme == null) {
         theme = new StoryScreenTheme(minecraft, StoryScreenTheme.ScreenKind.HISTORY);
         var resources = minecraft.getResourceManager();
         layeredSprites = EngineGuiTextures.available(minecraft, BACKGROUND, HEADER, FOOTER);
         packBackground = resources.getResourceStack(BACKGROUND).size() > 1;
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
      int textWidth = layout.textWidth(rowTextInset());
      List<Row> measured = new ArrayList<>(messages.size());
      totalHeight = 0;
      for (Message message : messages) {
         List<FormattedCharSequence> lines = font.split(StoryDialogue.text(message), textWidth);
         int rowHeight = Math.max(iconSize(), lines.size() * font.lineHeight) + 4;
         int longest = lines.stream().mapToInt(line -> font.width(line)).max().orElse(0);
         measured.add(new Row(message, lines, rowHeight, layout.rowWidth(rowTextInset(), longest)));
         totalHeight += rowHeight + GAP;
      }
      rows = List.copyOf(measured);
      totalHeight = Math.max(0, totalHeight - GAP);
   }

   private int iconSize() { return layout.listWidth() >= 120 ? ICON : 0; }
   private int rowTextInset() { return iconSize() == 0 ? 3 : ICON + 6; }
   private String fitLabel(Component text) {
      return font.plainSubstrByWidth(text.getString(), Math.max(1, layout.width() - 24));
   }
   private int viewHeight() { return layout.bodyHeight(); }
   private int maxScroll() { return Math.max(0, totalHeight - viewHeight()); }

   @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      renderBackground(graphics);
      int x = (width - layout.width()) / 2;
      int y = (height - layout.height()) / 2;
      int top = y + layout.header();
      int end = top + viewHeight();
      int listLeft = x + layout.listInset();
      int listRight = listLeft + layout.listWidth();

      drawPanel(graphics, x, y);
      if (layout.header() >= font.lineHeight) {
         graphics.drawCenteredString(font, fitLabel(title), width / 2,
            y + (layout.header() - font.lineHeight) / 2, StoryGuiPalette.or(theme.palette.title(), 0xF5E3C5));
      }
      if (layout.footer() >= font.lineHeight) {
         graphics.drawCenteredString(font, fitLabel(Component.translatable("tellingengine.chat_history.footer")),
            width / 2, end + (layout.footer() - font.lineHeight) / 2 + 2, StoryGuiPalette.or(theme.palette.muted(), MUTED));
      }

      if (rows.isEmpty()) {
         String state = received ? "empty" : requestTicks < 100 ? "loading" : "unavailable";
         graphics.drawCenteredString(font, fitLabel(Component.translatable("tellingengine.chat_history." + state)),
            width / 2, (top + end) / 2 - 4, StoryGuiPalette.or(theme.palette.text(), TEXT));
         return;
      }

      int maximum = maxScroll();
      scrollFromBottom = Mth.clamp(scrollFromBottom, 0, maximum);
      int drawY = top - maximum + scrollFromBottom;
      graphics.enableScissor(listLeft, top, listRight, end);
      try {
         for (Row row : rows) {
            if (drawY + row.height() > top && drawY < end) {
               drawRow(graphics, row, listLeft + layout.centeredRowOffset(row.width()), drawY);
            }
            drawY += row.height() + GAP;
            if (drawY >= end) break;
         }
      } finally {
         graphics.disableScissor();
      }
      if (maximum > 0 && layout.listWidth() > 3) {
         int trackX = listRight - 2;
         int thumb = Math.min(viewHeight(), Math.max(6, viewHeight() * viewHeight() / totalHeight));
         int thumbY = top + (viewHeight() - thumb) * (maximum - scrollFromBottom) / maximum;
         graphics.fill(trackX, top, trackX + 2, end, 0xFF324055);
         graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumb, StoryGuiPalette.or(theme.palette.accent(), ACCENT));
      }
   }

   private void drawPanel(GuiGraphics graphics, int x, int y) {
      int width = layout.width();
      int height = layout.height();
      int header = layout.header();
      int footer = layout.footer();
      boolean authoredBackground = theme.hasOverride(StoryScreenTheme.Part.BACKGROUND);
      boolean useDefaults = layeredSprites && (!legacyBase || authoredBackground);
      if (useDefaults || authoredBackground) {
         int bodyX = x + layout.bodyInset();
         int bodyY = y + header;
         int bodyWidth = layout.bodyWidth();
         int bodyHeight = layout.bodyHeight();
         if (!theme.drawOverride(graphics, StoryScreenTheme.Part.BACKGROUND, bodyX, bodyY, bodyWidth, bodyHeight)) {
            if (packBackground) EngineGuiTextures.blit(graphics, BACKGROUND, bodyX, bodyY, bodyWidth, bodyHeight, 64, 64);
            else EngineGuiTextures.blitRegion(graphics, BACKGROUND, bodyX, bodyY, bodyWidth, bodyHeight, 3F, 10F, 58, 46, 64, 64);
         }
      } else {
         // Old single-PNG themes retain their original composition.
         drawSprite(graphics, StoryScreenTheme.Part.PANEL, PANEL, x, y, width, height, 64, 64);
      }
      if (header > 0 && !theme.drawOverride(graphics, StoryScreenTheme.Part.HEADER, x, y, width, header) && useDefaults) {
         EngineGuiTextures.blit(graphics, HEADER, x, y, width, header, 64, StoryHistoryLayout.HEADER_TEXTURE_HEIGHT);
      }
      if (footer > 0 && !theme.drawOverride(graphics, StoryScreenTheme.Part.FOOTER, x, y + height - footer, width, footer) && useDefaults) {
         EngineGuiTextures.blit(graphics, FOOTER, x, y + height - footer, width, footer, 64, StoryHistoryLayout.FOOTER_TEXTURE_HEIGHT);
      }
   }

   private void drawRow(GuiGraphics graphics, Row row, int x, int y) {
      graphics.fill(x, y, x + row.width(), y + row.height(), REPLY_BACKGROUND);
      if (iconSize() > 0) {
         StoryDialogue.drawPortrait(graphics, font, row.message().speaker(), x + 3,
            y + (row.height() - ICON) / 2, 1.0F);
      }
      int textX = x + rowTextInset();
      int textY = y + (row.height() - row.lines().size() * font.lineHeight) / 2;
      for (FormattedCharSequence line : row.lines()) {
         graphics.drawString(font, line, textX, textY, StoryGuiPalette.or(theme.palette.text(), 0xFFFFFF), false);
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
