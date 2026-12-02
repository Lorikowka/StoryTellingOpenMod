package com.storyteam.storytelling.system.navmesh;

import com.storyteam.storytelling.system._sysofsys.ISystem;
import com.storyteam.storytelling.system._sysofsys.SystemRoot;
import net.minecraftforge.eventbus.api.IEventBus;

@SystemRoot("navmesh")
public class NavmeshSystem implements ISystem {
   @Override
   public void subscribe(IEventBus gameBus, IEventBus modBus) {
      gameBus.register(NavmeshProvider.class);
   }

}
