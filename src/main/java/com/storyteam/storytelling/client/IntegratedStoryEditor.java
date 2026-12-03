package com.storyteam.storytelling.client;

import com.storyteam.storytelling.Storytelling;
import com.storyteam.storytelling.api.itf.IStoryServer;
import com.storyteam.storytelling.client.screen.LuaBlocksScreen;
import com.storyteam.storytelling.client.screen.LuaEditorScreen;
import com.storyteam.storytelling.client.screen.ScriptEditorAccess;
import com.storyteam.storytelling.script.story.LuaStoryCompiler;
import com.storyteam.storytelling.script.story.StoryWorkspace;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** Adapts the current integrated-world runtime to the local editors. */
public final class IntegratedStoryEditor {
   public static void open(Minecraft client, boolean blocks) {
      var server = client.getSingleplayerServer();
      if (server == null) return;
      var access = new ScriptEditorAccess(StoryWorkspace.root(), IntegratedStoryEditor::validate, (name, callback) -> {
         server.execute(() -> {
            String result;
            try {
               IStoryServer.get(server).getScriptEnv().reloadLuaStory(name);
               result = "Сценарий " + name + " обновлён";
            } catch (Exception error) {
               result = "Файл сохранён, перезагрузка не удалась: " + error.getMessage();
            }
            String message = result;
            client.execute(() -> {
               if (client.getSingleplayerServer() == server) callback.accept(message);
            });
         });
      });
      client.setScreen(blocks ? new LuaBlocksScreen(access) : new LuaEditorScreen(access));
   }

   private static void validate(String source, String name) {
      int id = LuaStoryCompiler.validate(source, name, key -> ResourceLocation.tryParse(key) != null,
         Storytelling.MODID + ":script_npc");
      if (!name.equals(id + ".lua")) {
         throw new IllegalArgumentException("Имя файла не совпадает с story(" + id + ")");
      }
   }

   private IntegratedStoryEditor() { }
}
