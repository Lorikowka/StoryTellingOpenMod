package com.storyteam.storytelling;

import com.storyteam.storytelling.content.items.ItemEntityOnHand;
import com.storyteam.storytelling.system._core.cloud.CloudIO;
import com.storyteam.storytelling.system._sysofsys.SystemOfSystems;
import com.storyteam.storytelling.system.riddles.handler.RiddlesHandler;
import com.storyteam.storytelling.system.riddles.storage.RiddlesStorage;
import java.util.concurrent.CompletionException;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.IEventBus;

/** Previous-map startup hooks; the standalone engine does not register them. */
final class LegacyStartup {
   static void register(IEventBus gameBus, IEventBus modBus) {
      ItemEntityOnHand.setup();
      // Keep old chat listeners and save files out of the new-map profile.
      gameBus.register(RiddlesHandler.class);
      gameBus.register(RiddlesStorage.class);
      SystemOfSystems.construct(gameBus, modBus);
      gameBus.addListener(LegacyStartup::refreshCloud);
   }

   private static void refreshCloud(ServerStartingEvent event) {
      try {
         CloudIO.createReload().join();
      } catch (CompletionException error) {
         Storytelling.LOG.fatal("Failed to connect to cloud!", error);
      }
   }

   private LegacyStartup() { }
}
