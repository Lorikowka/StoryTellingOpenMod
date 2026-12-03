package com.storyteam.storytelling.net;

import com.storyteam.storytelling.api.itf.IStoryServer;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.zeith.hammerlib.net.IPacket;
import org.zeith.hammerlib.net.MainThreaded;
import org.zeith.hammerlib.net.Network;
import org.zeith.hammerlib.net.PacketContext;

@MainThreaded
public class PacketStoryHistoryRequest implements IPacket {
   private static final Map<ServerPlayer, Long> LAST_REQUEST = new WeakHashMap<>();
   private static final long COOLDOWN_NANOS = 750_000_000L;
   private UUID id;

   public PacketStoryHistoryRequest() { }
   public PacketStoryHistoryRequest(UUID id) { this.id = id; }

   @Override public void read(FriendlyByteBuf buf) { id = buf.readUUID(); }
   @Override public void write(FriendlyByteBuf buf) { buf.writeUUID(id); }

   @Override public void serverExecute(PacketContext ctx) {
      ServerPlayer player = ctx.getSender();
      if (player == null) return;
      IStoryServer server = IStoryServer.get(player.server);
      if (server == null) return;
      long now = System.nanoTime();
      Long last = LAST_REQUEST.get(player);
      if (last != null && now - last < COOLDOWN_NANOS) return;
      LAST_REQUEST.put(player, now);
      Network.sendTo(player, new PacketStoryHistory(id,
         server.getScriptEnv().getRecentChatHistory(PacketStoryHistory.MAX_MESSAGES)));
   }
}
