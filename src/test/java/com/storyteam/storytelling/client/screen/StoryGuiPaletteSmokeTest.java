package com.storyteam.storytelling.client.screen;

import com.google.gson.JsonParseException;

public final class StoryGuiPaletteSmokeTest {
   public static void main(String[] args) {
      require(StoryGuiPalette.DEFAULT.equals(StoryGuiPalette.parse("{}")), "Empty theme changed defaults");
      StoryGuiPalette theme = StoryGuiPalette.parse("""
         {
           "title": "#f0D090",
           "text": "broken",
           "accent": "#40AF20",
           "muted": 35,
           "future_key": ["don't reject unknown fields"]
         }
         """);
      require(StoryGuiPalette.or(theme.title(), 0) == 0xFFF0D090, "Failed to parse mixed-case RGB");
      require(StoryGuiPalette.or(theme.text(), 49) == 49, "Invalid field did not fall back");
      require(StoryGuiPalette.or(theme.accent(), 0) == 0xFF40AF20, "Valid sibling was discarded");
      require(theme.muted() == null, "Numeric values were accepted");
      require(StoryGuiPalette.parse("{\"text\": \"#000000\"}").text() == 0xFF000000,
         "Black must not turn transparent");
      require(StoryGuiPalette.parse("{\"text\": \"#AABBCCDD\"}").text() == null,
         "Alpha hex should be rejected");
      for (String invalid : new String[] {"[]", "false", "{\"accent\":"}) {
         try {
            StoryGuiPalette.parse(invalid);
            throw new AssertionError("Invalid theme was accepted");
         } catch (JsonParseException expected) { }
      }
   }

   private static void require(boolean result, String message) {
      if (!result) throw new AssertionError(message);
   }
}
