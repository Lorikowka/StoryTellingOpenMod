package com.storyteam.storytelling.mixins.hammerlib;

import com.storyteam.storytelling.Storytelling;
import net.minecraftforge.fml.javafmlmod.FMLModContainer;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegisterEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.zeith.hammerlib.core.adapter.RegistryAdapter;

@Mixin(value = RegistryAdapter.class, remap = false)
public abstract class RegistryAdapterItemsMixin {
   // Leave blocks (and their saved instances) intact. Do not generate their legacy inventory forms.
   @Inject(
      method = "register(Lnet/minecraftforge/registries/RegisterEvent;Lnet/minecraftforge/registries/IForgeRegistry;Ljava/lang/Class;Lnet/minecraftforge/fml/javafmlmod/FMLModContainer;Ljava/lang/String;)I",
      at = @At("HEAD"), cancellable = true, require = 1
   )
   private static void storytelling$skipLegacyItems(RegisterEvent event, IForgeRegistry<?> registry,
                                                     Class<?> ownerClass, FMLModContainer owner, String prefix,
                                                     CallbackInfoReturnable<Integer> cir) {
      if (Storytelling.MODID.equals(owner.getModId()) && ForgeRegistries.Keys.ITEMS.equals(event.getRegistryKey())) {
         cir.setReturnValue(0);
      }
   }
}
