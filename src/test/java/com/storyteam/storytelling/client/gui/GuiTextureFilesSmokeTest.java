package com.storyteam.storytelling.client.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

public final class GuiTextureFilesSmokeTest {
   public static void main(String[] args) throws IOException {
      var temp = Files.createTempDirectory("telling-gui");
      try {
         var root = temp.resolve("tellingengine/assets/gui");
         var original = temp.resolve("original.png");
         byte[] png = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAACklEQVR4nGNgAAAAAgAB48C0aAAAAABJRU5ErkJggg==");
         Files.write(original, png);

         equal("chat_history/panel.png", GuiTextureFiles.localName("engine/chat_history/panel.png"));
         equal("choice/answer_mid.png", GuiTextureFiles.localName("engine/dialog/answer_mid.png"));
         equal("quests/bg.png", GuiTextureFiles.localName("engine/quests/bg.png"));
         equal("legacy/quests/bg.png", GuiTextureFiles.localName("quests/bg.png"));

         var target = GuiTextureFiles.original(root, "quests/bg.png", original);
         expect(Arrays.equals(png, Files.readAllBytes(target)));
         expect(GuiTextureFiles.readChanged(root, target, original) == null);
         byte[] authored = png.clone();
         // Header-only test of classification; the client separately decodes PNG pixels.
         authored[authored.length - 1] ^= 1;
         Files.write(target, authored);
         GuiTextureFiles.original(root, "quests/bg.png", original);
         expect(Arrays.equals(authored, GuiTextureFiles.readChanged(root, target, original)));

         Files.writeString(target, "not a PNG");
         boolean invalid = false;
         try {
            GuiTextureFiles.readChanged(root, target, original);
         } catch (IOException expected) {
            invalid = true;
         }
         expect(invalid);
         Files.delete(target);
         expect(GuiTextureFiles.readChanged(root, target, original) == null);
         GuiTextureFiles.original(root, "quests/bg.png", original);
         expect(Arrays.equals(png, Files.readAllBytes(target)));
         System.out.println("GUI textures: mapping, export, user file preservation, invalid PNG, and reset passed");
      } finally {
         try (var files = Files.walk(temp)) {
            for (var path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
         }
      }
   }

   private static void equal(String expected, String actual) { expect(expected.equals(actual)); }
   private static void expect(boolean condition) { if (!condition) throw new AssertionError(); }
}
