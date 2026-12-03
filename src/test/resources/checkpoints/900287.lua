-- Flat world with examples/stability_assets/engine_smoke.{gltf,png}.
story(900287)
local guide = npc{key = "flight_contract_guide", model = "engine_smoke.gltf", name = "Flight Guide"}
part("main")
guide:spawn(6.5, -60, 10.5)
guide:look("player", "body")
camera_fly_npc("flight_contract_guide", 120, 160, 1.8)
anchor("after_flight")
wait_f8()
