local lines = require("dialogue.ru")

story(900280)

-- Модель Minecraft уже установлена: внешние модели или текстуры NPC не нужны.
local guide = npc{
    key = "first_chapter_guide",
    type = "minecraft:villager",
    name = lines.guide,
    name_color = lines.name_color
}

part("main")

-- Координаты для стандартного суперплоского мира 1.20.1. Для своей карты
-- подставьте безопасные точки появления игрока и NPC.
teleport_player(0.5, -60, 0.5, "minecraft:overworld", 0, 0)
guide:spawn(0.5, -60, 3.5)
guide:speaker(1)

quest_create("first_chapter_route", "Первый маршрут", "Поговорите с Эном и выберите дорогу.")
quest_source("first_chapter_route", lines.guide)
quest_task("first_chapter_route", "choose_route", "Выбрать дорогу")
quest_start("first_chapter_route")

speech(1, lines.greeting)
hint("Посмотри историю на Y, затем нажми F8", 160)
wait_f8()
choice("route", lines.prompt, lines.trail, lines.crossing)

-- Выбор записывает номер ответа. Обе цели var_if находятся ниже условия.
var_if("route", 2, "crossing", "trail")
anchor("crossing")
var_set("first_chapter_route_result", "crossing", "world")
speech(1, lines.crossing_reply)
goto_anchor("finish")

anchor("trail")
var_set("first_chapter_route_result", "trail", "world")
speech(1, lines.trail_reply)

anchor("finish")
quest_task_complete("first_chapter_route", "choose_route")
speech(1, lines.farewell)
wait_ticks(40)
guide:remove()
