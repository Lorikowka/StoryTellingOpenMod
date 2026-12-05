package com.storyteam.storytelling.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.script.story.StoryWorkspace;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;

/** Only mod-owned GUI PNGs; refreshed by the normal client resource reload. */
public final class LocalGuiTexturePack extends AbstractPackResources {
   private static final String NAMESPACE = "tellingengine";
   private static final String PACK = "tellingengine_local_gui";
   private static final int TOTAL_LIMIT = 64 * 1024 * 1024;
   private static final byte[] METADATA = """
       {"pack":{"pack_format":15,"description":"Telling Engine local GUI textures"}}
       """.getBytes(StandardCharsets.UTF_8);

   private Map<ResourceLocation, byte[]> replacements;

   private LocalGuiTexturePack(String id) { super(id, true); }

   public static void register(AddPackFindersEvent event) {
      if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
      event.addRepositorySource(accept -> {
         Pack pack = Pack.readMetaAndCreate(PACK, Component.literal("Telling Engine GUI"),
             true, LocalGuiTexturePack::new, PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
         if (pack != null) accept.accept(pack);
      });
   }

   public static Path bundledGui() {
      return ModList.get().getModFileById(NAMESPACE).getFile().findResource("assets", NAMESPACE, "textures", "gui");
   }

   private synchronized Map<ResourceLocation, byte[]> replacements() {
      if (replacements != null) return replacements;
      Path bundled = bundledGui();
      Path root = StoryWorkspace.guiAssets();
      Map<ResourceLocation, byte[]> found = new HashMap<>();
      int total = 0;
      try (var files = Files.walk(bundled)) {
         for (Path source : files.filter(Files::isRegularFile).sorted().toList()) {
            String name = bundled.relativize(source).toString().replace('\\', '/');
            if (!name.matches("[a-z0-9_./-]+\\.png")) continue;
            String local = GuiTextureFiles.localName(name);
            try {
               Path output = GuiTextureFiles.original(root, local, source);
               // These screens re-read PNG files at each opening, without a resource reload.
               if (local.startsWith("chat_history/") || local.startsWith("choice/")) continue;
               byte[] image = GuiTextureFiles.readChanged(root, output, source);
               if (image == null) continue;
               if (image.length > TOTAL_LIMIT - total) throw new IOException("GUI overrides exceed 64 MiB total");
               try (NativeImage decoded = NativeImage.read(new ByteArrayInputStream(image))) {
                  // Direct blits use the original pixel coordinates and UV layout.
                  try (NativeImage original = NativeImage.read(Files.newInputStream(source))) {
                     if (decoded.getWidth() != original.getWidth() || decoded.getHeight() != original.getHeight()) {
                        throw new IOException("Keep the original PNG dimensions");
                     }
                  }
               }
               found.put(new ResourceLocation(NAMESPACE, "textures/gui/" + name), image);
               total += image.length;
            } catch (IOException | RuntimeException error) {
               Storytelling.LOG.warn("Ignoring local GUI texture {}: {}", local, error.getMessage());
            }
         }
      } catch (IOException | RuntimeException error) {
         Storytelling.LOG.warn("Could not export bundled GUI textures: {}", error.getMessage());
      }
      replacements = Map.copyOf(found);
      return replacements;
   }

   @Override public IoSupplier<InputStream> getRootResource(String... elements) {
      return elements.length == 1 && elements[0].equals("pack.mcmeta") ? () -> new ByteArrayInputStream(METADATA) : null;
   }

   @Override public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
      if (type != PackType.CLIENT_RESOURCES || !NAMESPACE.equals(location.getNamespace())
          || !location.getPath().startsWith("textures/gui/")) return null;
      byte[] bytes = replacements().get(location);
      return bytes == null ? null : () -> new ByteArrayInputStream(bytes);
   }

   @Override public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
      if (type != PackType.CLIENT_RESOURCES || !NAMESPACE.equals(namespace)) return;
      String prefix = path.endsWith("/") || path.isEmpty() ? path : path + "/";
      replacements().forEach((location, bytes) -> {
         if (location.getPath().startsWith(prefix)) output.accept(location, () -> new ByteArrayInputStream(bytes));
      });
   }

   @Override public Set<String> getNamespaces(PackType type) {
      if (type != PackType.CLIENT_RESOURCES) return Set.of();
      replacements();
      return Set.of(NAMESPACE);
   }

   @Override public void close() { }
}
