package com.storyteam.storytelling.client.screen;

/** Logical GUI pixels shared by drawing, line wrapping and scrolling. */
record StoryHistoryLayout(int width, int height, int header, int footer, int bodyInset, int bodyPadding) {
   static final int HEADER_TEXTURE_HEIGHT = 34;
   static final int FOOTER_TEXTURE_HEIGHT = 23;

   static StoryHistoryLayout fit(int screenWidth, int screenHeight) {
      int width = Math.min(380, Math.max(1, screenWidth - 18));
      int height = Math.min(250, Math.max(1, screenHeight - 14));
      int header = Math.min(HEADER_TEXTURE_HEIGHT, (height - 1) * 3 / 5);
      int footer = Math.min(FOOTER_TEXTURE_HEIGHT, height - 1 - header);
      int inset = Math.min(10, (width - 1) / 2);
      int padding = Math.min(6, (width - 2 * inset - 1) / 2);
      return new StoryHistoryLayout(width, height, header, footer, inset, padding);
   }

   int bodyWidth() { return width - 2 * bodyInset; }
   int bodyHeight() { return height - header - footer; }
   int listInset() { return bodyInset + bodyPadding; }
   int listWidth() { return width - 2 * listInset(); }
   int centeredRowOffset(int rowWidth) { return (listWidth() - rowWidth) / 2; }
   int textWidth(int textInset) { return Math.max(1, listWidth() - textInset - 9); }
   int rowWidth(int textInset, int measuredTextWidth) {
      return Math.min(Math.max(1, listWidth() - 3), textInset + measuredTextWidth + 5);
   }
}
