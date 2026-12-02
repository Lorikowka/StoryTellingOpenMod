package com.storyteam.storytelling.mixins.hammerlib;

import com.storyteam.storytelling.EngineProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.zeith.hammerlib.core.scans.ScanSetups;
import org.zeith.hammerlib.util.mcf.ScanDataHelper.ModAwareAnnotationData;

@Mixin(value = ScanSetups.class, remap = false)
public abstract class ScanSetupsMixin {
   // Filter before HammerLib resolves and initializes the legacy class.
   @Inject(method = {"handleSetup", "clientSetup"}, at = @At("HEAD"), cancellable = true, require = 1)
   private static void storytelling$skipLegacyContent(ModAwareAnnotationData data, CallbackInfo ci) {
      if (EngineProfile.skipLegacyScan(data)) ci.cancel();
   }
}
