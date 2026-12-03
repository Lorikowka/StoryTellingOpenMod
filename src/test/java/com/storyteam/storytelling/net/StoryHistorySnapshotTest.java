package com.storyteam.storytelling.net;

import com.storyteam.storytelling.client.content.overlays.Message;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

public final class StoryHistorySnapshotTest {
   private static final UUID ID = UUID.fromString("40ccf7ce-eb77-46eb-9377-4b03796f7ada");
   private static final int COLOR = 0xA8C9FF;

   public static void main(String[] args) {
      require(roundTrip(List.of()).isEmpty(), "empty snapshot");
      var entries = new ArrayList<Message>();
      for (int i = 0; i < 300; i++) entries.add(line(Integer.toString(i)));
      var recent = roundTrip(entries);
      require(recent.size() == PacketStoryHistory.MAX_MESSAGES, "count limit");
      require(recent.get(0).message().getString().equals("44"), "oldest retained message");
      require(recent.get(255).message().getString().equals("299"), "most recent message");
      require(recent.get(0).speakerName().getStyle().getColor().getValue() == COLOR, "speaker color is preserved");

      entries.clear();
      for (int i = 0; i < 30; i++) entries.add(line(i + ": " + "с".repeat(9000)));
      entries.add(line("too long ".repeat(40000)));
      var limited = roundTrip(entries);
      require(!limited.isEmpty() && limited.size() < 30, "byte limit");
      require(limited.get(limited.size() - 1).message().getString().startsWith("29: "), "recent displayable line preserved");
      System.out.println("Story history: empty, request ID, order, count limit, byte limit, oversized entry, name color.");
   }

   private static Message line(String text) {
      return new Message("archivist", Component.literal("Archivist").withStyle(Style.EMPTY.withColor(COLOR)),
         Component.empty(), 0, 200, 15, Component.literal(text));
   }

   private static List<Message> roundTrip(List<Message> lines) {
      var buf = new FriendlyByteBuf(Unpooled.buffer());
      try {
         new PacketStoryHistory(ID, lines).write(buf);
         require(buf.readableBytes() <= PacketStoryHistory.MAX_BYTES + 18, "payload length");
         var decoded = new PacketStoryHistory();
         decoded.read(buf);
         require(ID.equals(decoded.requestId()) && !buf.isReadable(), "round trip consumes entire payload");
         return decoded.history();
      } finally {
         buf.release();
      }
   }

   private static void require(boolean passed, String label) {
      if (!passed) throw new AssertionError(label);
   }
}
