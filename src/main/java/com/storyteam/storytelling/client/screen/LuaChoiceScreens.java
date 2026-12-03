package com.storyteam.storytelling.client.screen;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Keeps choices received while the world is loading or another screen is open. */
@Mod.EventBusSubscriber(Dist.CLIENT)
public final class LuaChoiceScreens {
   private record Key(int scriptId, int actionIndex) { }
   private static final Map<Key, LuaChoiceScreen> PENDING = new LinkedHashMap<>();

   public static void receive(int scriptId, int actionIndex, UUID token, String prompt, String[] labels) {
      Minecraft client = Minecraft.getInstance();
      Key key = new Key(scriptId, actionIndex);
      if (labels.length == 0) {
         LuaChoiceScreen pending = PENDING.get(key);
         if (pending != null && pending.matches(scriptId, actionIndex, token)) PENDING.remove(key);
         if (client.screen instanceof LuaChoiceScreen screen && screen.matches(scriptId, actionIndex, token)) {
            client.setScreen(null);
         }
      } else if (client.screen instanceof LuaChoiceScreen screen && screen.matches(scriptId, actionIndex)) {
         if (!screen.matches(scriptId, actionIndex, token)) {
            PENDING.remove(key);
            client.setScreen(new LuaChoiceScreen(scriptId, actionIndex, token, prompt, labels));
         }
      } else {
         PENDING.put(key, new LuaChoiceScreen(scriptId, actionIndex, token, prompt, labels));
         showNext(client);
      }
   }

   private static void showNext(Minecraft client) {
      if (client.screen != null || client.level == null || client.player == null || PENDING.isEmpty()) return;
      var pending = PENDING.values().iterator();
      LuaChoiceScreen screen = pending.next();
      pending.remove();
      client.setScreen(screen);
   }

   @SubscribeEvent
   public static void tick(TickEvent.ClientTickEvent event) {
      if (event.phase == TickEvent.Phase.END) showNext(Minecraft.getInstance());
   }

   @SubscribeEvent
   public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
      PENDING.clear();
   }

   private LuaChoiceScreens() { }
}
