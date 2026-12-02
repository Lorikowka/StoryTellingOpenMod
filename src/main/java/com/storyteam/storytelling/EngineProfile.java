package com.storyteam.storytelling;

import org.zeith.hammerlib.util.mcf.ScanDataHelper.ModAwareAnnotationData;

/** Selected by the build, not a setting that can change after the game loads. */
public final class EngineProfile {
   private static final boolean ENGINE_ONLY =
      EngineProfile.class.getResource("/META-INF/tellingengine-engine-only") != null;

   public static boolean engineOnly() {
      return ENGINE_ONLY;
   }

   public static boolean skipLegacyScan(ModAwareAnnotationData data) {
      return engineOnly() && !usesRegistration(data.clazz().getClassName())
         && data.getOwnerMod().filter(owner -> Storytelling.MODID.equals(owner.getModId())).isPresent();
   }

   private static boolean usesRegistration(String className) {
      // NPCs and the script tool are registered directly by Forge, not by this legacy adapter.
      return switch (className) {
         case "com.storyteam.storytelling.init.CapsST",
              "com.storyteam.storytelling.init.CommandArgumentsST",
              "com.storyteam.storytelling.init.EntityDataSerializersST",
              "com.storyteam.storytelling.init.MenuTypesST",
              "com.storyteam.storytelling.init.system.PreferencesST" -> true;
         default -> false;
      };
   }

   private EngineProfile() { }
}
