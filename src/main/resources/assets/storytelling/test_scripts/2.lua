story(2)
part("main")
speaker(1, "TellingEngine")

var_if("route", "left", "stale", "check_right", "scene")

anchor("check_right")
var_if("route", "right", "stale", "choose", "scene")

anchor("stale")
speech(1, "Ошибка: сохранился выбор с предыдущего запуска.")
wait_f8()
goto_anchor("finish")

anchor("choose")
choice("answer", "Куда пойдём?", "Налево", "Направо")
var_if("answer", 1, "left", "right")

anchor("left")
var_set("route", "left", "scene")
speech(1, "Ты выбрал левый путь.")
wait_f8()
goto_anchor("finish")

anchor("right")
var_set("route", "right", "scene")
speech(1, "Ты выбрал правый путь.")
wait_f8()

anchor("finish")
