story(900254)

local guide = npc{
    key = "twilight_guide",
    type = "minecraft:villager",
    name = "Проводник",
    name_color = "#A8C9FF"
}

part("main")

guide:speaker(1)
speech(1, "У моего имени голубой оттенок, а эта реплика осталась обычной.")
wait_ticks(50)

speaker(2, "Рассказчик", "#F7B75D")
speech(2, "Мне можно задать свой цвет отдельно.")
wait_ticks(50)

speaker(3, "Без цвета")
speech(3, "У меня сохранился стандартный цвет имени.")
wait_ticks(50)
