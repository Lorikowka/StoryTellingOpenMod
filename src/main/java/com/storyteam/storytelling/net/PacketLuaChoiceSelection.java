package com.storyteam.storytelling.net;

import com.storyteam.storytelling.api.itf.IStoryServer;
import com.storyteam.storytelling.script.ScriptInstance;
import com.storyteam.storytelling.script.story.LuaScriptInstance;
import com.storyteam.storytelling.util.ScriptUtils;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.zeith.hammerlib.net.IPacket;
import org.zeith.hammerlib.net.MainThreaded;
import org.zeith.hammerlib.net.PacketContext;

/** Delivers a button press only to the matching active Lua action. */
@MainThreaded
public class PacketLuaChoiceSelection implements IPacket {
   private int scriptId;
   private int actionIndex;
   private UUID token;
   private int option;

   public PacketLuaChoiceSelection() { }

   public PacketLuaChoiceSelection(int scriptId, int actionIndex, UUID token, int option) {
      this.scriptId = scriptId;
      this.actionIndex = actionIndex;
      this.token = token;
      this.option = option;
   }

   @Override public void write(FriendlyByteBuf buf) {
      buf.writeVarInt(scriptId);
      buf.writeVarInt(actionIndex);
      buf.writeUUID(token);
      buf.writeVarInt(option);
   }

   @Override public void read(FriendlyByteBuf buf) {
      scriptId = buf.readVarInt();
      actionIndex = buf.readVarInt();
      token = buf.readUUID();
      option = buf.readVarInt();
   }

   @Override public void serverExecute(PacketContext ctx) {
      ServerPlayer sender = ctx.getSender();
      if (sender == null || sender != ScriptUtils.getPlayer() || option < 1 || option > 6) return;
      ScriptInstance script = IStoryServer.get(sender.server).getScriptEnv().getScript(scriptId);
      if (script instanceof LuaScriptInstance lua) lua.selectChoiceFromScreen(actionIndex, token, option);
   }
}
