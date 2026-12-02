package com.storyteam.storytelling.content.fluids;

import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.init.FluidsST;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.model.DynamicFluidContainerModel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Storytelling.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FluidBucketColors {
   private FluidBucketColors() {
   }

   @SubscribeEvent
   public static void register(RegisterColorHandlersEvent.Item event) {
      event.register(new DynamicFluidContainerModel.Colors(), FluidsST.TOPI_GOO.getBucket(), FluidsST.PINK_WATER.getBucket());
   }
}
