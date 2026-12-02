package com.storyteam.storytelling.mixins.hammerlib;

import com.storyteam.storytelling.EngineProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.zeith.hammerlib.core.scans.ScanRegisters;
import org.zeith.hammerlib.util.mcf.ScanDataHelper.ModAwareAnnotationData;

@Mixin(value = ScanRegisters.class, remap = false)
public abstract class ScanRegistersMixin {
   // Filter before HammerLib resolves and initializes the legacy class.
   @Inject(method = {"handle"}, at = @At("HEAD"), cancellable = true, require = 1)
   private static void storytelling$skipLegacyContent(ModAwareAnnotationData data, CallbackInfo ci) {
      if (EngineProfile.skipLegacyScan(data)) ci.cancel();
   }
}
