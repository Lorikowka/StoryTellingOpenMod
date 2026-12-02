-- Обычный плоский мир. Перед запуском: /tp @s 0.5 -60 0.5
story(7)
local guide = npc{key="guide", type="storytelling:script_npc", name="Проводник"}

part("main")
guide:spawn(0.5, -60, 4.5)
guide:speaker(1)
speech(1, "Нажми F8 и выбери, куда отправимся.")
wait_f8()
npc_choice("guide", "route", "Куда отправимся?", "К реке", "В лес")
var_if("route", 1, "river", "forest")

anchor("river")
speech(1, "Тогда идём к реке.")
wait_f8()
goto_anchor("finish")

anchor("forest")
speech(1, "Тогда идём в лес.")
wait_f8()

anchor("finish")
guide:remove()
