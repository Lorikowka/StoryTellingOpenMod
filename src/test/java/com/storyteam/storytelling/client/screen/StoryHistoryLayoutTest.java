package com.storyteam.storytelling.client.screen;

public final class StoryHistoryLayoutTest {
   public static void main(String[] args) {
      var layout = StoryHistoryLayout.fit(420, 300);
      require(layout.width() == 380 && layout.height() == 250, "Normal GUI size changed");
      require(layout.bodyWidth() == 360 && layout.bodyInset() == 10, "Body must be narrower than both edges");
      require(layout.header() == 34 && layout.bodyHeight() == 193 && layout.footer() == 23,
         "Background must occupy only the interval between header and footer");
      for (int w : new int[] {1, 24, 84, 180, 420, 1200}) {
         for (int h : new int[] {1, 15, 50, 90, 300, 540}) {
            var fit = StoryHistoryLayout.fit(w, h);
            require(fit.bodyWidth() > 0 && fit.bodyHeight() > 0 && fit.listWidth() > 0, "Empty drawing region");
            require(fit.header() + fit.bodyHeight() + fit.footer() == fit.height(), "Vertical bands overlap");
            require(fit.listInset() * 2 + fit.listWidth() == fit.width(), "List must be centered");
            require(fit.listWidth() <= fit.bodyWidth(), "List escaped background");
            for (int indent : new int[] {3, 26}) {
               require(fit.textWidth(indent) > 0, "No width for wrapping");
               for (int measured : new int[] {0, 42, 170, 1000}) {
                  int row = fit.rowWidth(indent, measured);
                  int left = fit.centeredRowOffset(row);
                  int right = fit.listWidth() - row - left;
                  require(left >= 0 && right >= 0 && Math.abs(left - right) <= 1,
                     "Row must be centered inside its clipping region");
               }
            }
         }
      }
      require(layout.rowWidth(26, 42) < layout.rowWidth(26, 170), "Backings should fit their text");
      System.out.println("Story history: centered, non-overlapping bands; narrower body and individually centered row backings");
   }

   private static void require(boolean valid, String reason) {
      if (!valid) throw new AssertionError(reason);
   }
}
