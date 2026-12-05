# Установка TellingEngine beta.3

Эта сборка движка предназначена для **новых карт**. Не открывайте ей единственный
экземпляр старого мира на `storytelling`: сначала сделайте резервную копию.

1. Создайте профиль **Minecraft 1.20.1**, **Forge 47.4.28**, **Java 17**.
2. Скачайте три отдельные зависимости с площадок их авторов:
   [HammerLib 20.1.50](https://modrinth.com/mod/hammer-lib/version/20.1.50),
   [HammerAnimations 20.1.57](https://modrinth.com/mod/hammer-animations/version/5mJx2S6N)
   и [GFBS: glTF 1.5.1](https://www.curseforge.com/minecraft/mc-mods/gfbs-gltf/files/9511785).
3. В `mods/` положите эти три файла и один
   `tellingengine-20.1.34-beta.3-engine-only.jar`. Уберите из **тестового** профиля
   предыдущий JAR TellingEngine/Storytelling, чтобы рядом не лежали две версии.
   Не добавляйте отдельные LuaJ или MixinExtras: нужные версии уже в сборке.
4. Запустите Minecraft и создайте отдельный мир для проверки. При игре на сервере
   поставьте тот же JAR и те же зависимости на сервер и на каждый клиент.
5. Положите первый сценарий из [справочника](lua-scripting-reference.md)
   в `tellingengine/scripts/`. Если установка уже использует `ST/`, не смешивайте
   два каталога: раскладку см. в [справочнике](lua-scripting-reference.md).
   Выполните `/script validate`, `/script reload` и `/script start 900270`.

**Дальше:** [стартовый Story Pack](../examples/starter-story-pack/) показывает NPC,
диалог, развилку, квест и необязательную клиентскую тему. Движок не устанавливает
тему другому игроку автоматически.

**Проверка загрузки:** SHA-256 можно получить через `Get-FileHash -Algorithm SHA256`
в PowerShell или `sha256sum` в Linux и сравнить с контрольной суммой, которая
поставляется вместе с файлом. Для установки готового JAR не нужны Gradle и Python.
