package com.storyteam.storytelling.mixins.minecraft;

import com.storyteam.storytelling.Storytelling;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.DataPackConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(MinecraftServer.class)
public abstract class DataPackLegacyIdMixin {
   // Run after Forge discovers packs, but before it adds mandatory mod packs to the enabled list.
   @ModifyVariable(
      method = "configurePackRepository",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/repository/PackRepository;reload()V", shift = At.Shift.AFTER),
      argsOnly = true
   )
   private static DataPackConfig storytelling$migrateBuiltInPack(DataPackConfig config, PackRepository repository) {
      String legacy = "mod:storytelling";
      String current = "mod:" + Storytelling.MODID;
      if (legacy.equals(current) || !config.getEnabled().contains(legacy)
         || repository.isAvailable(legacy) || !repository.isAvailable(current)) {
         return config;
      }

      // Preserve load order and leave all other packs and disabled entries alone.
      List<String> enabled = new ArrayList<>();
      boolean currentPresent = config.getEnabled().contains(current);
      for (String id : config.getEnabled()) {
         if (!legacy.equals(id)) {
            enabled.add(id);
         } else if (!currentPresent) {
            enabled.add(current);
            currentPresent = true;
         }
      }
      return new DataPackConfig(enabled, config.getDisabled());
   }
}
