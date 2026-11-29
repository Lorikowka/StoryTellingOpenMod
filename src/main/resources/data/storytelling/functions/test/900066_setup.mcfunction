# Test-only flat-world stage for the 900066 story. Run explicitly before the story.
# Expected surface: grass blocks at Y=-61, player feet at Y=-60.
fill 17 -60 37 23 -58 37 minecraft:stone
fill 17 -60 43 23 -58 43 minecraft:stone
fill 17 -60 38 17 -58 42 minecraft:stone
fill 23 -60 38 23 -58 42 minecraft:stone
fill 18 -58 38 22 -58 42 minecraft:stone
fill 20 -60 37 20 -59 37 minecraft:air
setblock 20 -60 37 minecraft:oak_door[facing=north,half=lower,hinge=left,open=false]
setblock 20 -59 37 minecraft:oak_door[facing=north,half=upper,hinge=left,open=false]
setblock 16 -60 39 minecraft:lever[face=floor,facing=north,powered=false]
setblock 20 -60 40 minecraft:chest[facing=north]
item replace block 20 -60 40 container.0 with minecraft:book 1
setblock 40 -60 20 minecraft:glowstone
