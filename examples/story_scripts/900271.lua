-- Два одновременных ожидания: таймер и флаг. Модели не нужны.
story(900271)
part("main")

speaker(1, "Архивариус", "#A8C9FF")
speech(1, "Таймер уже идёт. Напиши «готово» в обычный чат.")
parallel_start("timer")
parallel_start("permission")
wait_chat("готово")
var_set("archive_ready", true)
parallel_join("timer", "permission")
speech(1, "Таймер закончился, и разрешение получено.")

part("timer")
wait_ticks(80)

part("permission")
wait_flag("lua.var.archive_ready")
