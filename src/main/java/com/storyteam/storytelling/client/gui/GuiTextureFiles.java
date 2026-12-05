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

   private static final Map<String, String> PREVIOUS_HISTORY_DEFAULTS = Map.of(
      "engine/chat_history/background.png", "129b18e86b24a39b337abf5bfbfae3e5124970c38d04c9dcce097b7f37e77545",
      "engine/chat_history/header.png", "60dab05740af18115521b91c3c40496339e56643929e2884e359e5ae810fe968",
      "engine/chat_history/footer.png", "3f3e8f856c0794ac9d1f05dbda1b9c68cf840bc863bdcc6d75b1069629ff07e3");

   private GuiTextureFiles() { }

   public static boolean wasBundled(String bundledName, byte[] png) {
      String digest = PREVIOUS_HISTORY_DEFAULTS.get(bundledName);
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
