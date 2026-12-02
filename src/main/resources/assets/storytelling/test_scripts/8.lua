-- Обычный плоский мир. Перед запуском: /tp @s 0.5 -60 0.5
story(8)
local guide = npc{key="resume_guide", type="storytelling:script_npc", name="Проводник"}

part("main")
guide:spawn(0.5, -60, 4.5)
guide:speaker(1)
speech(1, "Нажми F8. Я пройду к X=6, Z=4.")
wait_f8()
guide:move(6.5, -60, 4.5, 0.7)

speech(1, "Теперь выйди в меню и вернись в этот мир. Проверь, что у цели по-прежнему один проводник. Затем нажми F8.")
wait_f8()
guide:remove()
