package com.storyteam.storytelling.client.content.overlays;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

public final class StoryDialogueTest {
   public static void main(String[] args) {
      Component name = Component.literal("Реггир").withStyle(s -> s.withColor(TextColor.fromRgb(0x9BE0B8)));
      Component flavor = Component.literal(" (шёпотом)").withStyle(ChatFormatting.GRAY);
      Component body = Component.literal("Слышишь? ").append(Component.literal("Идём.").withStyle(ChatFormatting.GOLD));
      var message = new Message("glb:models/reggir.gltf", name, flavor, 0, 80, 0, body);
      Component line = StoryDialogue.text(message);
      if (!"Реггир (шёпотом): Слышишь? Идём.".equals(line.getString())) {
         throw new AssertionError("Live/archive text and punctuation differ");
      }
      List<String> styled = new ArrayList<>();
      line.visit((style, text) -> {
         int color = style.getColor() == null ? 0xFFFFFF : style.getColor().getValue();
         styled.add(text + "=" + Integer.toHexString(color));
         return Optional.empty();
      }, Style.EMPTY);
      for (String span : List.of("Реггир=9be0b8", " (шёпотом)=aaaaaa", ":=ffffff", "Слышишь? =ffffff", "Идём.=ffaa00")) {
         if (!styled.contains(span)) throw new AssertionError("Lost message style or name color leaked: " + styled);
      }
      System.out.println("Story dialogue: shared speaker/name/flavor formatting preserves independent colors");
   }
}
