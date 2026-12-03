-- Responsive GUI smoke: use a small window, GUI scale 2, and then scale 1.
story(900257)
part("main")

speaker(1, "The patient archivist", "#A8C9FF")
local sentence = "The road bends behind the hill, follows the river, and reaches the old station. "
speech(1, "HISTORY START. " .. string.rep(sentence, 8) .. "HISTORY END.")
wait_f8()
local wide = "WATCH THE STATION AND CROSS THE RIVER AFTER THE LANTERNS GO OUT. "
choice("answer",
    "PROMPT START. " .. string.rep(wide, 3) .. "PROMPT END.",
    "FIRST START. " .. string.rep(wide, 3) .. "FIRST END.",
    "Take the path by the station.",
    "Check the trail from the bridge.",
    "Wait for the other travellers.",
    "Review the map before leaving.",
    "SIXTH ANSWER: enter the archive.")
var_if("answer", 6, "sixth", "other")
anchor("sixth")
var_set("responsive_choice", "6", "world")
goto_anchor("finish")
anchor("other")
var_set("responsive_choice", "other", "world")
anchor("finish")
speech(1, "RESPONSIVE TEST COMPLETE.")
