package com.storyteam.storytelling.init;

import com.storyteam.storytelling.Storytelling;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ScriptTools {
   private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Storytelling.MODID);
   public static final RegistryObject<Item> SCRIPT_RELOADER = ITEMS.register("script_reloader",
      () -> new Item(new Item.Properties().stacksTo(1)) {
         @Override
         public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
               if (!serverPlayer.hasPermissions(2)) {
                  serverPlayer.displayClientMessage(Component.translatable("item.tellingengine.script_reloader.denied"), true);
                  return InteractionResultHolder.fail(stack);
               }
               serverPlayer.server.getCommands().performPrefixedCommand(serverPlayer.createCommandSourceStack(), "script reload");
               serverPlayer.getCooldowns().addCooldown(this, 10);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
         }
      });

   private ScriptTools() { }

   public static void register(IEventBus bus) {
      ITEMS.register(bus);
      bus.addListener(ScriptTools::addToOperatorTab);
   }

   private static void addToOperatorTab(BuildCreativeModeTabContentsEvent event) {
      if (event.getTabKey().equals(CreativeModeTabs.OP_BLOCKS) && event.hasPermissions()) {
         event.accept(SCRIPT_RELOADER);
      }
   }
}
