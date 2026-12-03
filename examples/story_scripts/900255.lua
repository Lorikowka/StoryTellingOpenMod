story(900255)

local guide = npc{
    key = "stability_guide",
    name = "Stability guide",
    model = "engine_smoke.gltf"
}

part("main")
quest_create("beta_stability", "Beta stability", "Save and reopen this world during the choice.")
quest_task("beta_stability", "choose", "Choose a route")
quest_start("beta_stability")
guide:spawn(0.5, -60, 5.5)
give_item("minecraft:emerald", 1)
var_set("beta_stability_world", "checkpoint", "world")
var_set("beta_stability_player", 42, "player")
var_set("beta_stability_npc", true, "npc:stability_guide")
guide:speaker(1)
speech(1, "Press F8 once, then save at the choice.")
wait_f8()
choice("route", "Which route should we take?", "Take path A", "Take path B")
var_if("route", 2, "path_b", "path_a")
anchor("path_b")
var_set("beta_stability_route", "B", "world")
goto_anchor("finish")
anchor("path_a")
var_set("beta_stability_route", "A", "world")
anchor("finish")
quest_task_complete("beta_stability", "choose")
quest_complete("beta_stability")
guide:remove()
