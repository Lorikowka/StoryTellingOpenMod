# TellingEngine — Forge MDK

Сюжетный движок TellingEngine для Minecraft 1.20.1 и Forge 47.4.28. Технический mod ID этой версии — `tellingengine`. Профиль `engine-only` предназначен для новых карт; не открывайте им оригиналы старых миров с ID `storytelling`.

- `src/main/java/com/storyteam/storytelling` — Java-код мода.
- `src/main/resources` — ресурсы, данные и метаданные мода.
- `forge-dependencies.json` — исходные ссылки и SHA-256 внешних модов для сборки. Их двоичных копий в исходниках нет.
- `gradle`, `gradlew`, `gradlew.bat`, `build.gradle` и `gradle.properties` — конфигурация Gradle Wrapper и ForgeGradle.
- `build` и `.gradle` — генерируемые файлы, не исходный код.

Для сборки нужны JDK 17 и Python 3.11 или новее для подготовки внешних зависимостей. В PowerShell из этой папки:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
py -3 tools/fetch_forge_dependencies.py
.\gradlew.bat -PengineOnly build
```

В Linux или macOS выполните `python3 tools/fetch_forge_dependencies.py` и `./gradlew -PengineOnly build`. Скрипт загружает три внешних мода напрямую с площадок авторов и проверяет SHA-256. Для офлайн-подготовки передайте `--from-directory <папка с официальными JAR>`; локальный кэш `.gradle/tellingengine-mod-dependencies` повторно используется и не коммитится. Для установки готового мода Python не нужен. При первом запуске Gradle и Forge загружают компоненты. Текущая версия этой ветки — `20.1.34-beta.3`. Для игры нужны TellingEngine, HammerLib, HammerAnimations и GFBS: glTF; версии обязательных зависимостей указаны в `src/main/resources/META-INF/mods.toml`. Портрет NPC из группы `Head` создаётся из glTF-модели и кэшируется. Публичная бета ещё не выпущена: необходимые проверки перечислены в [плане](docs/engine-expansion-plan.md).

Зависимости устанавливаются отдельными JAR-файлами: [HammerLib 20.1.50](https://modrinth.com/mod/hammer-lib/version/20.1.50), [HammerAnimations 20.1.57](https://modrinth.com/mod/hammer-animations/version/5mJx2S6N) и [GFBS: glTF 1.5.1](https://www.curseforge.com/minecraft/mc-mods/gfbs-gltf/files/9511785). HammerLib и HammerAnimations запрещают встраивать их классы в JAR другого мода; сборка TellingEngine их не включает.

Актуальная сводка проекта и подготовки беты: [состояние на 28 ноября 2026 года](docs/project-state-2026-11-28.md). Подробная история: [отчёт alpha.66](docs/progress-report-alpha66.md). Дальнейшие шаги: [план развития](docs/engine-expansion-plan.md). Формат новых пакетов: [Story Pack API 1](docs/story-pack-format.md). Повторное создание NPC: [шаблоны и экземпляры](docs/lua-npc-instances.md). Области переменных: [долговременное состояние](docs/lua-persistent-state.md).

Для нового тестового мира можно собрать [профиль engine-only](docs/engine-only-profile.md) без ресурсов старой карты.

При новой установке Lua-сценарии находятся в папке игры `tellingengine/scripts`, а GLB-модели NPC — в `tellingengine/assets/models`. Если уже существует папка `ST`, мод продолжает использовать `ST/scripts` и `ST/assets/models` без переноса или удаления файлов. Подробности: [docs/story-packs.md](docs/story-packs.md).

## Создание карт

- [Установка beta.3](docs/install-beta3.md)
- [Справочник по Lua-скриптингу](docs/lua-scripting-reference.md)
- [Формат Story Pack](docs/story-pack-format.md)
- [Стартовый Story Pack](examples/starter-story-pack/)
- [Темы сюжетного интерфейса](docs/story-gui-theme.md)
- [Замена PNG интерфейса из папки assets/gui](docs/gui-textures.md)

В родительском каталоге находятся прежние материалы исследования и отдельный экспериментальный `storytelling_rewrite`; они не входят в сборку этого проекта.







