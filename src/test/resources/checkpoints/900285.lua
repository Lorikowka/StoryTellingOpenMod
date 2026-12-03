-- Flat world: use the synthetic model in examples/stability_assets.
story(900285)
local guide = npc{key = "cancel_route_guide", model = "engine_smoke.gltf", name = "Route Guide"}

part("main")
guide:spawn(4.5, -60, 8.5)
guide:move(4.5, -60, 26.5, 0.35)
anchor("after_route")
wait_f8()
