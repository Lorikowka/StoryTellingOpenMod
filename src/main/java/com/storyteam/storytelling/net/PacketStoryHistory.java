package com.storyteam.storytelling.net;

import com.storyteam.storytelling.client.content.overlays.Message;
import com.storyteam.storytelling.client.screen.ChatLogScreen;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.zeith.hammerlib.net.IPacket;
import org.zeith.hammerlib.net.MainThreaded;
import org.zeith.hammerlib.net.PacketContext;

@MainThreaded
public class PacketStoryHistory implements IPacket {
   static final int MAX_MESSAGES = 256;
   static final int MAX_BYTES = 192 * 1024;
   private UUID id;
   private List<Message> messages = List.of();

   public PacketStoryHistory() { }

   public PacketStoryHistory(UUID id, List<Message> messages) {
      this.id = id;
      this.messages = messages;
   }

   UUID requestId() { return id; }
   List<Message> history() { return messages; }

   @Override public void write(FriendlyByteBuf buf) {
      var entries = new ArrayDeque<byte[]>();
      var entry = new FriendlyByteBuf(Unpooled.buffer(256, MAX_BYTES));
      int bytes = 0;
      try {
         for (int i = messages.size() - 1; i >= Math.max(0, messages.size() - MAX_MESSAGES); i--) {
            entry.clear();
            try {
               messages.get(i).toNetwork(entry);
            } catch (EncoderException | IndexOutOfBoundsException ignored) {
               continue; // An entry too large for the wire does not hide the rest of the archive.
            }
            int size = entry.readableBytes();
            if (size > MAX_BYTES - bytes) break;
            byte[] data = new byte[size];
            entry.readBytes(data);
            entries.addFirst(data);
            bytes += size;
         }
      } finally {
         entry.release();
      }
      buf.writeUUID(id);
      buf.writeVarInt(entries.size());
      for (byte[] data : entries) buf.writeBytes(data);
   }

   @Override public void read(FriendlyByteBuf buf) {
      id = buf.readUUID();
      int count = buf.readVarInt();
      if (count < 0 || count > MAX_MESSAGES || buf.readableBytes() > MAX_BYTES) {
         throw new IllegalArgumentException("Invalid story history snapshot");
      }
      List<Message> entries = new ArrayList<>(count);
      for (int i = 0; i < count; i++) entries.add(Message.fromNetwork(buf));
      messages = List.copyOf(entries);
   }

   @OnlyIn(Dist.CLIENT)
   @Override public void clientExecute(PacketContext ctx) {
      if (Minecraft.getInstance().screen instanceof ChatLogScreen screen) screen.receive(id, messages);
   }
}
