package com.storyteam.storytelling.client.gui;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;

/** The local PNG layout shared by the client pack and the per-screen overlays. */
public final class GuiTextureFiles {
   public static final int MAX_BYTES = 4 * 1024 * 1024;
   public static final int MAX_SIDE = 2048;

   // Exact copies exported by older versions are not user themes.
   private static final Map<String, String> PREVIOUS_DEFAULTS = Map.ofEntries(
      Map.entry("engine/chat_history/background.png", "129b18e86b24a39b337abf5bfbfae3e5124970c38d04c9dcce097b7f37e77545"),
      Map.entry("engine/chat_history/footer.png", "3f3e8f856c0794ac9d1f05dbda1b9c68cf840bc863bdcc6d75b1069629ff07e3"),
      Map.entry("engine/chat_history/header.png", "60dab05740af18115521b91c3c40496339e56643929e2884e359e5ae810fe968"),
      Map.entry("engine/dialog/answer_bottom.png", "736ed5881fe588c45420170704a5ff6936b24b758f517b7c0c4c44d5ca59c921"),
      Map.entry("engine/dialog/answer_bottom_selected.png", "cd774cbfc6c1b12b4709ad3c809a0aaa28ea11b05181167a224ee32a289226ca"),
      Map.entry("engine/dialog/answer_mid.png", "360ab6f0f6afac64afc50ea76398c3e9568a8318429a31219a3b7848c38ec8b6"),
      Map.entry("engine/dialog/answer_mid_selected.png", "11d398b91e272a6fb6a9cd96b5939167f3b43c8cbaa19d8306103434dbf6e388"),
      Map.entry("engine/dialog/answer_top.png", "dd2723187f2f2200c00b398ec6a53094afd965006968f0079116d22fff2935c5"),
      Map.entry("engine/dialog/answer_top_selected.png", "2810ad6cdac1efb250f62c74d5427440b26c4faac78187b9d3ecd70babb882e2"),
      Map.entry("engine/dialog/dialog_name.png", "ded8d1547b0d32448085100e5ead42fb4f8589c48c0f5137cd07335431ead59f"),
      Map.entry("engine/dialog/dialog_shadow.png", "65f07a2960724f0e2c98dc17a44edbb5b3885e8fd66e2808415bd4d13beff195"),
      Map.entry("engine/quests/bg.png", "cd922252b63a889118d156691f6087f353ae24bc9c0bb5dd3d0fccf71a1e4873"),
      Map.entry("engine/quests/button.png", "81f015c9796f3521755eaaf3d3dcb2e25b30f46b8807210cd0cbe8f3af3e2d6b"),
      Map.entry("engine/quests/quest_task_line.png", "61ca49676c7b1d4ee8bbae392fc2a906d1c8ca8d25911bb28f3d7d6481570ffd"),
      Map.entry("engine/quests/quests_completed.png", "6ffe7bbc01d8ee4481e0dadd11f56bfec0d8cbcee8d3cd7676e8566a96c18bff"),
      Map.entry("engine/quests/quests_current.png", "3ee1dad0c87e6ff9f6496b20dc9c5a866d1b8cd8dbb5191b1dbe5a5c738d6e06"),
      Map.entry("engine/quests/quests_failed.png", "d40742172d64f4774e972a613d68ed685d554bb6068659187752039adbb054d5"));

   private GuiTextureFiles() { }

   public static boolean wasBundled(String bundledName, byte[] png) {
      String digest = PREVIOUS_DEFAULTS.get(bundledName);
      if (digest == null) return false;
      try {
         return digest.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png)));
      } catch (NoSuchAlgorithmException impossible) {
         throw new IllegalStateException(impossible);
      }
   }

   public static String localName(String bundledName) {
      if (bundledName.startsWith("engine/dialog/")) return "choice/" + bundledName.substring("engine/dialog/".length());
      if (bundledName.startsWith("engine/")) return bundledName.substring("engine/".length());
      return "legacy/" + bundledName;
   }

   public static Path original(Path root, String localName, Path bundled) throws IOException {
      Path current = root.toAbsolutePath().normalize();
      Path target = current.resolve(localName).normalize();
      if (!target.startsWith(current) || target.equals(current)) throw new IOException("Invalid GUI path");
      // Check every directory before copying, not just the file itself.
      Path parent = target.getRoot();
      for (Path part : target.getParent()) {
         parent = parent.resolve(part);
         if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
            try {
               Files.createDirectory(parent);
            } catch (FileAlreadyExistsException ignored) {
               if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
                  throw new IOException("GUI path contains a symlink or non-directory");
               }
            }
         }
      }
      if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
         try {
            Files.copy(bundled, target);
         } catch (FileAlreadyExistsException ignored) {
            // Another writer may have placed the author's file here first.
         }
      }
      return target;
   }

   public static byte[] readChanged(Path root, Path target, Path bundled) throws IOException {
      if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) return null;
      Path real = target.toRealPath();
      if (!real.startsWith(root.toAbsolutePath().normalize())) throw new IOException("GUI file escapes its folder");
      byte[] bytes;
      try (var in = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS)) {
         bytes = in.readNBytes(MAX_BYTES + 1);
      }
      if (bytes.length > MAX_BYTES) throw new IOException("GUI PNG exceeds 4 MiB");
      if (Files.isRegularFile(bundled) && Files.size(bundled) == bytes.length
          && Arrays.equals(Files.readAllBytes(bundled), bytes)) return null;
      checkPngHeader(bytes);
      return bytes;
   }

   public static void checkPngHeader(byte[] bytes) throws IOException {
      try (var header = new DataInputStream(new ByteArrayInputStream(bytes))) {
         if (header.readLong() != 0x89504E470D0A1A0AL || header.readInt() != 13 || header.readInt() != 0x49484452) {
            throw new IOException("Expected a PNG with an IHDR header");
         }
         int width = header.readInt();
         int height = header.readInt();
         if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE) {
            throw new IOException("GUI PNG dimensions must be between 1 and 2048 pixels");
         }
      }
   }
}
