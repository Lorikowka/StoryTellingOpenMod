package com.storyteam.storytelling.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

/** Shared RGB overrides; missing or invalid values keep the invoking screen's defaults. */
record StoryGuiPalette(Integer title, Integer text, Integer accent, Integer muted) {
   static final StoryGuiPalette DEFAULT = new StoryGuiPalette(null, null, null, null);

   static StoryGuiPalette parse(String source) {
      JsonElement data = JsonParser.parseString(source);
      if (!data.isJsonObject()) throw new JsonSyntaxException("Expected a JSON object");
      JsonObject colors = data.getAsJsonObject();
      return new StoryGuiPalette(color(colors, "title"), color(colors, "text"), color(colors, "accent"),
         color(colors, "muted"));
   }

   private static Integer color(JsonObject colors, String name) {
      JsonElement value = colors.get(name);
      if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return null;
      String hex = value.getAsString();
      if (!hex.matches("#[0-9a-fA-F]{6}")) return null;
      return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
   }

   static int or(Integer color, int fallback) { return color == null ? fallback : color; }
}
