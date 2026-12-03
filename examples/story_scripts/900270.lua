-- Первый сценарий: не требует моделей, ассетов или сторонних модов сверх зависимостей движка.
story(900270)
part("main")

speaker(1, "Рассказчик", "#F7B75D")
speech(1, "Привет! Нажми F8, когда будешь готов.")
wait_f8()
choice("route", "Куда идём?", "На станцию", "К реке")
var_if("route", 1, "station", "river")

anchor("station")
speech(1, "Значит, на станцию.")
goto_anchor("final")

anchor("river")
speech(1, "Значит, к реке.")
