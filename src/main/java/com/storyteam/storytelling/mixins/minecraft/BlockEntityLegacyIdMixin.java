package com.storyteam.storytelling.mixins.minecraft;

import com.storyteam.storytelling.Storytelling;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(BlockEntity.class)
public abstract class BlockEntityLegacyIdMixin {
   // Forge's level.dat snapshot can omit block-entity types. In that case the
   // old textual ID in a chunk's NBT never reaches MissingMappingsEvent.
   @ModifyArg(
      method = "loadStatic",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;getOptional(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;"),
      index = 0
   )
   private static ResourceLocation storytelling$resolveLegacyBlockEntity(ResourceLocation id) {
      if (Storytelling.MODID.equals("storytelling") || !id.getNamespace().equals("storytelling")
         || BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id)) {
         return id;
      }

      ResourceLocation target = new ResourceLocation(Storytelling.MODID, id.getPath());
      return BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(target) ? target : id;
   }
}
