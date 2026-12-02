story(4)
part("main")
speaker(1, "Рассказчик")

quest_create("found_letter", "Найденное письмо", "Отнеси письмо к почтовому ящику.")
quest_task("found_letter", "deliver", "Дойти до почтового ящика")
quest_start("found_letter")

speech(1, "Подбери лист бумаги. В этой сцене он будет письмом.")
wait_f8()
wait_item("minecraft:paper", 1)

choice("letter_answer", "Печать на конверте ещё цела. Что сделаешь?", "Прочитать", "Оставить запечатанным")
var_if("letter_answer", 1, "read_letter", "seal_letter")

anchor("read_letter")
var_set("letter_decision", "read", "scene")
speech(1, "В письме всего одна строка: «Я вернусь к первому снегу».")
wait_f8()
goto_anchor("deliver")

anchor("seal_letter")
var_set("letter_decision", "sealed", "scene")
speech(1, "Ты убираешь конверт в карман. Печать остаётся целой.")
wait_f8()

anchor("deliver")
hint("Почтовый ящик у X=12, Z=0. Перед тем как идти, можно выйти в меню и вернуться.", 200)
wait_area(11, -64, -1, 13, 319, 1)
var_if("letter_decision", "read", "read_ending", "check_sealed", "scene")

anchor("check_sealed")
var_if("letter_decision", "sealed", "sealed_ending", "missing_decision", "scene")

anchor("read_ending")
speech(1, "Ты оставляешь письмо в ящике. Теперь при первом снеге ты будешь ждать вместе с адресатом.")
goto_anchor("finish")

anchor("sealed_ending")
speech(1, "Ты оставляешь письмо в ящике. Адресат первым прочтёт эти строки.")
goto_anchor("finish")

anchor("missing_decision")
speech(1, "Проверка не прошла: движок потерял выбор.")
wait_f8()
goto_anchor("end")

anchor("finish")
quest_task_complete("found_letter", "deliver")
wait_f8()

anchor("end")
