-- Обычный плоский мир. Перед запуском: /tp @s 0.5 -60 0.5
story(6)
local guide = npc{key="camera_guide", type="minecraft:villager", name="Проводник"}

part("main")
speaker(1, "TellingEngine")
guide:spawn(0.5, -60, 4.5)
speech(1, "Перед тобой один проводник. Нажми F8, чтобы он прошёл к точке X=6, Z=4.")
wait_f8()
guide:move(6.5, -60, 4.5, 0.7)

speech(1, "Нажми F8 для пролёта камеры. На повторном прогоне выйди в меню, пока камера у проводника.")
wait_f8()
camera_fly_npc("camera_guide", 40, 300, 3.0)

speech(1, "Управление камерой должно вернуться. Проверь, что у точки остался один проводник, затем нажми F8.")
wait_f8()
guide:remove()
