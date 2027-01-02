# Visual tests

Scenes for judging how a pack looks, Pumice above all. They are built with commands, so they are the
same on every machine and in every world; any creative world will do. Run them whenever a change can
alter the picture (a pack's lighting, colours, tone curve, fog, or the uniforms and matrices packs
read), once before the change and once after, and for a look that is meant to resemble another
pack, once with that pack too. The reference for Pumice's look is BSL.

Each scene is a list of commands for `rs.dev.commands` and a list of views for `rs.dev.views`
(see "Running and testing" in [`HANDOVER.md`](HANDOVER.md)); every `final` in the views is one
screenshot, in order. The view `off` switches shaders off until `on`: to let time pass, use `gbuffers:0`. Blocks can only
be placed once their chunks are there, so in a fresh world put the `fill` commands among the views, after a few of those. One run per pack: `-PreshaderDev=<pack>` keeps that pack for the whole run.

```bash
./gradlew runClient "--args=--graphicsBackend vulkan --width 1280 --height 720 --vulkanValidation" -PreshaderDev=<pack> -Prs.dev.world=<world> "-Prs.dev.commands=<commands>" "-Prs.dev.views=<views>" -Prs.dev.exit=true
```

Put the shots of before, after and the reference side by side, and write into the DEVLOG entry what
was seen, with the 5th / 50th / 95th percentile of brightness of each shot where the change is about
light or dark. The player's skin differs from run to run; the arm is not part of the comparison.

## Checked against numbers

Six of the scenes below (daylight, cave, sky, lake, ores, glow) also run by themselves: `tools/lookcheck.sh <name> [pack]`
builds them in a flat world, goes through each in a fresh copy of it, takes the shots, and holds their brightness (5th, 50th and 95th
percentile) and mean red, green and blue against the numbers in `tools/looks/<name>.json`. A number more than
8 % and more than 2 levels off fails; two runs of one build were at most 1 level apart. So a change to fog that darkens caves, or to light that turns the water
grey, is told at once, by name of the shot. `tools/check.sh` runs this together with the unit tests and is
run before every build; Scoria's `tools/check.sh` does the same for distant terrain under packs.

- A change that is **meant** to alter the look records anew: `tools/lookcheck.sh pumice --record`, looks at
  the shots in `build/lookcheck/pumice/shots`, and commits the numbers with the change. The DEVLOG entry says which
  shots moved and that it was wanted. Numbers are never recorded to make a check pass.
- Numbers belong to the driver they were taken on: `pumice.json` is lavapipe, `pumice-card.json` a graphics card.
- A scene of your own: `tools/looks/<name>.scene`, five lines (a comment, ticks per view, where the player starts, what is built, views), and a sixth where
  options of the pack are set for it (`ORE_GLOW=true;...`), for what is off by default. Every fix
  of a look adds the shot that shows it. Weather and animals are left out of these, because they differ from run to run.
- Numbers do not see everything: speckle, seams, a shadow in the wrong place leave them alone. Those are looked at.

## 1. Daylight: common blocks, sun, shade and night

Grass, a wall of stone, planks, bricks, cobblestone, spruce logs and deepslate bricks, a tree, sand,
gravel, a furnace and a crafting table, and a roof on posts with a torch under it.

Commands:

```
gamemode creative;time set 6000;weather clear;execute in minecraft:overworld run tp @s 200.5 121 192 0 8;fill 180 119 180 220 119 220 grass_block;fill 180 120 180 220 135 220 air;fill 185 120 215 215 126 215 stone;fill 185 120 214 190 125 214 oak_planks;fill 191 120 214 196 125 214 bricks;fill 197 120 214 202 125 214 cobblestone;fill 203 120 214 208 125 214 spruce_log;fill 209 120 214 215 125 214 deepslate_bricks;fill 190 120 200 192 120 202 dirt;fill 191 121 201 191 125 201 oak_log;fill 189 124 199 193 126 203 oak_leaves;fill 205 120 196 213 120 204 sand;fill 206 124 206 214 124 213 oak_planks;fill 206 120 206 206 123 206 oak_log;fill 214 120 206 214 123 206 oak_log;setblock 210 120 212 torch;fill 196 120 205 200 120 208 gravel;setblock 198 120 203 crafting_table;setblock 200 120 203 furnace;fill 194 120 196 196 120 198 short_grass;clear @s
```

Views (noon; under the roof; late afternoon; midnight):

```
final;/tp @s 210.5 120 203 0 5;final;/time set 11500;/tp @s 200.5 121 192 0 8;final;/time set 18000;final
```

Look at: how far the texels of one texture stand apart; how dark the shade under the roof and the
tree is; whether sunlit surfaces burn out; whether night is dark and still readable.

## 2. Dark cave: stone lit by one kind of light at a time

Eight sealed rooms of stone, 7 by 5 by 10 inside, with no daylight. First row: torches; lanterns
(one standing, one hanging); glowstone (one on the floor, one in the ceiling); coloured lights mixed
(soul lantern, soul torch, redstone torch, copper torch, sea lantern). Second row, one colour each:
soul fire; redstone torches; copper lantern and torch; sea lanterns.

Commands:

```
gamemode creative;time set 6000;weather clear;execute in minecraft:overworld run tp @s 234.5 120 182.5 0 5;fill 230 119 180 262 126 192 stone;fill 231 120 181 237 124 190 air;fill 239 120 181 245 124 190 air;fill 247 120 181 253 124 190 air;fill 255 120 181 261 124 190 air;setblock 233 120 188 torch;setblock 236 120 185 torch;setblock 242 120 188 lantern;setblock 243 124 185 lantern[hanging=true];setblock 250 120 188 glowstone;setblock 251 125 185 glowstone;setblock 256 120 188 soul_lantern;setblock 258 120 188 redstone_torch;setblock 260 120 188 sea_lantern;setblock 257 120 185 copper_torch;setblock 259 120 185 soul_torch;fill 230 119 193 262 126 205 stone;fill 231 120 194 237 124 203 air;fill 239 120 194 245 124 203 air;fill 247 120 194 253 124 203 air;fill 255 120 194 261 124 203 air;setblock 234 120 201 soul_lantern;setblock 232 120 198 soul_torch;setblock 242 120 201 redstone_torch;setblock 244 120 198 redstone_torch;setblock 250 120 201 copper_lantern;setblock 248 120 198 copper_torch;setblock 258 120 201 sea_lantern;setblock 259 125 198 sea_lantern;clear @s
```

Views (the rooms in the order above; then, in the soul, copper and redstone rooms, a wall from close
by with the room's lights behind the camera), with `-Prs.dev.viewTicks=120` so the light has settled:

```
final;/tp @s 242.5 120 182.5 0 5;final;/tp @s 250.5 120 182.5 0 5;final;/tp @s 258.5 120 182.5 0 5;final;/tp @s 234.5 120 195.5 0 5;final;/tp @s 242.5 120 195.5 0 5;final;/tp @s 250.5 120 195.5 0 5;final;/tp @s 258.5 120 195.5 0 5;final;/tp @s 236.5 120 200.5 -90 5;final;/tp @s 252.5 120 200.5 -90 5;final;/tp @s 244.5 120 200.5 -90 5;final
```

Look at: whether each light makes a pool that falls away into darker corners, or lights the room
evenly; how warm the light is; whether the light source itself looks lit; whether a coloured light
colours what is around it, without an edge where the colour stops; whether the warm rooms have
stayed warm, with no colour coming through a wall from the room next door; and whether the three
walls at the end keep the colour of the lights that are out of view.

The player's arm takes up a twentieth of the picture and its skin changes from run to run; it can
move the 95th percentile by ten or more.

## Also worth a shot

Rain (`/weather rain`), the Nether (`/execute in minecraft:the_nether run tp @s 0 80 0`) and the End
(`/execute in minecraft:the_end run tp @s 20 70 0 90 10`). A run that visits another dimension
leaves the player there; the scenes above start by going back to the overworld for that reason.

## Horizon

`time set 12500` in clear weather, from a high place, looking away from the sun and across it: yaw 180 and -60, pitch 5 and 20. Between
the pack's sky and the land there must be no strip or slanted edge of another colour.

## Sky, clouds and weather

High above the land, below the clouds, at noon, morning, evening, after sunset, by night and before sunrise (clouds drift with the age of the world, so two
runs do not show the same ones):

```
/tp @s 300.5 175 182.5 0 -12;/time set 6000;gbuffers:0;gbuffers:0;gbuffers:0;final;/time set 1000;/tp @s 300.5 175 182.5 -90 -8;gbuffers:0;final;/time set 12000;/tp @s 300.5 175 182.5 90 -5;gbuffers:0;final;/time set 12700;gbuffers:0;final;/time set 13400;gbuffers:0;final;/time set 18000;/tp @s 300.5 175 182.5 0 -10;gbuffers:0;final;/time set 23000;/tp @s 300.5 175 182.5 -90 -5;gbuffers:0;final;/time set 6000;/tp @s 300.5 121 182.5 0 2;/weather rain;gbuffers:0;gbuffers:0;gbuffers:0;gbuffers:0;gbuffers:0;gbuffers:0;final;/weather thunder;gbuffers:0;gbuffers:0;gbuffers:0;gbuffers:0;gbuffers:0;final;/weather clear
```

Look at: whether clouds are lit from the side of the sun, fade into the haze and pass behind hills; whether rain by day is grey and not blue. From above
the clouds as well (y 230, looking down). Once with the game's *Clouds* off, once with Better Clouds: there must be none of Pumice's.
In a sealed dark cave there must be no blue haze and no edge in it.

## The Nether and the End

In the world of the test harness (warped forest over a lava sea, a glowstone ceiling, soul sand valley, crimson fires, basalt deltas; the End from its ring of pillars):

```
/execute in minecraft:the_nether run tp @s 185.5 78.5 -90.5 30 5;gbuffers:0;gbuffers:0;gbuffers:0;final;/execute in minecraft:the_nether run tp @s 39.5 87.5 8.5 30 5;gbuffers:0;gbuffers:0;final;/execute in minecraft:the_nether run tp @s -329.5 37.5 371.5 -30 0;gbuffers:0;gbuffers:0;gbuffers:0;final;/execute in minecraft:the_nether run tp @s 87.5 70.5 29.5 120 5;gbuffers:0;gbuffers:0;gbuffers:0;final;/execute in minecraft:the_nether run tp @s 257.5 60.5 -52.5 60 0;gbuffers:0;gbuffers:0;gbuffers:0;final;/execute in minecraft:the_end run tp @s 50 75 0 90 5;gbuffers:0;gbuffers:0;gbuffers:0;final;/execute in minecraft:the_end run tp @s 20 66 20 135 -5;gbuffers:0;final;/execute in minecraft:the_end run tp @s 50 75 0 -90 -20;final;/execute in minecraft:overworld run tp @s 300.5 121 182.5
```

Look at: whether the air has the colour of the biome and is brighter low down than overhead, whether far lava still glows, whether pillars in the End
stand out dark against the sky, and whether the glow of that sky has a seam anywhere all round.

## Fog at the end of the terrain, and in rain

In clear weather at noon, from 30 blocks above the land, pitch 8, several directions: the land must melt into the sky, with no pale rim, no hard
edge and no outline of another colour. Once without Scoria, once with it at a render distance of 6 in a world that is made farther out on one side
than on another. Then `time set 18000` with `/weather rain`, on the ground by a tree: sky, clouds and hills are lost in dark grey fog, what is
within ten blocks is not. Wait for the weather: rain comes and goes over several seconds.

Below about four frames a second the game's own rain fog overshoots after entering a biome where it rains (`fogStart` was seen at -1600), and
everything stands in fog by day. That is the slow machine, not the pack.

## Haze on a dry day

With Scoria and land made at least 700 blocks out. At y 140 with pitch 8 and on the ground in a valley between hills, each at `time set 1000`, `6000` and
`12300`, and from above also at `12700`: beside Complementary and BSL. The land must get paler step by step with distance and the valley before the hilltops,
near things must stay clear, the haze at dusk must be golden and not grey, and there must be no line between haze and sky. Then a cave, the Nether, the End
and rain: nothing may change there. A pack given with `-PreshaderDev` fogs white in day rain on a slow machine where the bundled one did not, so give both
sides of a comparison the same way.

## Sea, near and far

With Scoria. A flat world whose water goes from y 31 to 62, a slab of stone above it (`/fill -60 180 60 59 182 179 stone`, in parts), render
distance 4, `time set 6000`, seen from `0.5 97 -30 0 20`. No line may show in the water's surface at the render distance, 64 blocks ahead, and
the bed must be there under the island. Compare with the same view at render distance 10. For switching between packs:
`final;pack:<another>;final`, whose last picture must look as when the game starts with that pack.

## Distant land in every pack

With Scoria, render distance 6, islands and hills past it, by day, from 40 blocks above the ground: once with each pack to be judged, I Like Vanilla among them,
which multiplies by `gbufferProjection` itself. No land may be missing, black or lost in fog that the land next to it is not in. Then walk with view bobbing on.

## Shadows past the render distance

With Scoria 0.1.18 or newer, render distance 6, detail reach 3, a wood with meadows between, from 40 blocks above the ground, pitch 20: `time set` 3000, 11000,
18000, then 6000 with `/weather rain`. Trees past 96 blocks must have shadows as the near ones do, with no line where they begin, no
stripes on open ground and no black sides. Then fly on in steps of 8 blocks at 11000: no shadow may appear at once. Also with Complementary, whose
map reaches 192 blocks. And with BSL over a dark forest at 6000 and 1500: it asks its shadow map at the
place it works out from `gl_FragCoord.z`, and the far wood must be as dark as the near one, with dark sides under the crowns.

## Distant cliffs in low sun

With Scoria, render distance 2 (at 4 a part of the cliff is the game's own), Super Duper Vanilla on Medium: a steep, rounded, stepped cliff of stone about
100 blocks away, a half ball of 50 blocks' radius will do, `time set 10000`, the sun nearly along its face. Four pictures, each 3 blocks further to the side. No dark blotches or
bands with edges of their own may lie across the steps, and nothing may change shape from one picture to the next. Once more with
`-Prs.shadow.coarse=true` shows the fault. BSL, Complementary and Pumice must look the same with and without that switch.

## Dark places and lit hands

For how dark the dark is, with an iron pickaxe in hand and `--username Tester`, so that the arm keeps its skin. A closed stone room without a light
(`/fill 258 118 178 270 126 190 stone;/fill 260 120 180 268 124 188 air`, seen from `264.5 120 181.5 0 5`); a wide one with few torches
(`/fill 228 118 178 256 126 206 stone;/fill 230 120 180 254 124 204 air`, torches at `242 120 187`, `232 120 194`, `250 120 192`,
`244 120 200` and `238 120 202`, seen from `252.5 120 202.5 135 5` and `242.5 120 185.2 0 8`); a rainy night on grass, a block from a torch;
and noon, which must not change. The arm by a torch must not outshine the ground next to it.

## Small room, one torch

A furnished room of 9 by 4 by 9 with stairs, slabs and many kinds of blocks, lit by one torch on a log. Go to `284.5 120 150.5` first, then build it:

```
/fill 277 117 143 306 126 157 stone;/fill 280 120 146 288 123 154 air;/fill 289 120 150 304 122 150 air;/fill 280 119 146 288 119 154 oak_planks;/fill 280 120 155 288 123 155 stone_bricks;/fill 279 120 146 279 123 154 cobblestone;/fill 289 120 151 289 123 154 white_wool;/fill 289 120 146 289 123 149 bricks;/fill 280 120 145 288 123 145 spruce_planks;/setblock 280 120 154 oak_stairs[facing=west];/setblock 281 120 154 oak_stairs[facing=west];/fill 280 121 154 280 121 154 oak_stairs[facing=west];/setblock 280 120 153 stone_brick_stairs[facing=north];/setblock 280 120 152 crafting_table;/setblock 280 120 151 barrel;/setblock 280 121 151 stone_slab;/fill 287 120 154 288 121 154 bookshelf;/setblock 288 122 154 oak_stairs[facing=east,half=top];/setblock 288 120 153 chest;/setblock 286 120 154 white_concrete;/setblock 284 120 154 iron_block;/setblock 284 121 154 glass;/fill 283 120 152 283 122 152 oak_fence;/setblock 286 120 152 cobblestone_stairs[facing=south];/setblock 286 120 151 cobblestone_slab;/setblock 281 123 154 cobblestone_stairs[facing=south,half=top];/setblock 282 123 154 cobblestone_stairs[facing=south,half=top];/setblock 283 123 154 cobblestone_stairs[facing=south,half=top];/setblock 285 121 153 torch;/setblock 285 120 153 oak_log;/setblock 288 120 146 oak_leaves;/setblock 280 120 146 deepslate_bricks;/setblock 281 120 146 oak_stairs[facing=west];/setblock 282 120 146 quartz_block
```

Views: `284.5 120 147.5 0 12`, `287.5 120 152 125 15` and `283.5 120 153.2 -160 10`, at midnight. Then at noon with a doorway to the outside
(`/fill 277 120 148 279 121 148 air`), with the torch and without it. Look at: how far the light of the torch reaches, how dark the corners and the far
wall are, and how far daylight comes in.

## Glow around lights

A dark hall of stone with one light of each kind. Go to `242.5 120 182.5` first, at midnight:

```
/fill 228 118 178 256 126 206 stone;/fill 230 120 180 254 124 204 air;/fill 240 120 190 240 124 204 stone;/setblock 231 121 190 stone;/setblock 232 121 190 wall_torch[facing=east];/setblock 235 120 196 lantern;/setblock 232 120 200 soul_lantern;/setblock 238 120 200 sea_lantern;/setblock 236 124 192 glowstone
```

View `235.5 120 186.5 0 5`; then a torch and a lantern on open grass at midnight and at noon, the small room above, and in the Nether a pool of lava with
a glowstone block and a soul torch before it. Look at: whether every halo is brightest at its light and fades without an edge (a flat disc of fog means it levels
off too early); whether its colour is that of the light; whether noon stays as it is; whether lava shows bright veins and does not fog the picture.

## Small halos

`tools/looks/glow.scene`: lava with diamond ore beside it, glowstone with a torch and a lantern, a lit furnace, five lights in front of planks at night,
and glowstone and a sea lantern each alone in a dark room. (A shot full of lava has no steady numbers: its texture moves.)
Run it with Super Duper Vanilla too, which is the measure for the glow (`tools/lookcheck.sh <name> <zip>`; it has no numbers, the shots are what counts).
Look at: halos lie close about their lights and do not wash over walls.

## Ores that glow

`tools/looks/ores.scene`, with *Ore Glow* on: dark rooms with the ores in deepslate, in stone and in netherrack, diamonds in the light of a torch, and
ores under the noon sun. Look at: each ore has a faint, small halo in its own colour, about as strong as that of a lit furnace; the pale texels glow too; coal (top left, just out of
the picture) and the rock stay dark; by day hardly a halo. Levels 1 and 5: faint, and not a flat disc.

## Lava, light on blocks, and puddles

Lamps on a stone floor with a wall behind them, in the world of the test harness (go to `340.5 121 160.5 0 14` first):

```
/fill 322 119 150 358 119 184 stone_bricks;/fill 322 120 150 358 137 184 air;/setblock 336 120 172 lantern;/setblock 344 120 174 glowstone;/setblock 340 120 178 soul_lantern;/fill 330 120 180 350 124 180 polished_deepslate;/setblock 348 120 170 campfire
```

At midnight from `340.5 120 162.5 0 8` and along the wall from `330.5 120 179.2 -80 5`; at noon, which must not change; then in rain by day and at night from
`340.5 120 168 40 8`. In the Nether, fire next to lava:

```
/execute in minecraft:the_nether run fill -8 69 -4 8 69 24 polished_blackstone_bricks;/execute in minecraft:the_nether run fill -8 70 -4 8 78 24 air;/execute in minecraft:the_nether run fill -7 69 9 -2 69 15 lava;/execute in minecraft:the_nether run fill 2 69 9 7 69 15 netherrack;/execute in minecraft:the_nether run fill 2 70 9 7 70 15 fire
```

from `0.5 70 0.5 0 10` there. The light on the blocks comes from a grid that fills a block a frame: with a software driver give it `viewTicks` 40 and a few views before the
picture. Puddles take seconds to form. Look at: whether lava glows more than fire; whether the streaks run from the light towards the eye and end softly; whether puddles
mirror the wall and the lamps as a soft, blurred picture, lie few and far apart with wet ground between them, and are nowhere under a roof, on leaves or in a dry biome;
whether the streaks of light have no steps a block long in their edges (from `340.5 121.6 160 -60 12` and `338 121.6 168 -55 10` at midnight, with a campfire or
glowstone on the stone). The ground is as wet as the game's `wetness`, which takes minutes to rise: for a picture of all the puddles there will be, let
`pumiceWet` in a copy of the pack follow `rainStrength`. The camera must stand where it rains: `331 121.6 171` is in a dry biome, `340.5 121.6 160` is not.

## Switching and close-ups

Any change to how terrain is built or drawn: views `final;off;final;on;final` (the `off` and `on`
views do what `K` does). Both `final` views after a switch must show the terrain, plain and with the
pack. Stand at a tree top looking down for the first view: leaves a block or two away must show
square texels, not smooth blobs.

## Lights while the camera moves

A room of stone with only torches and lanterns, seen from many places in quick succession (`-Prs.dev.viewTicks=4`). Build it with
`/fill 229 118 179 249 128 201 stone;/fill 231 120 181 247 125 199 air`, wall torches at `234 122 198` (facing north), `246 122 190`
(west) and `231 123 187` (east), torches at `236 120 194` and `241 120 197`, hanging lanterns at `243 125 194` and `239 125 190`. Then about
25 times `/tp @s <x> 120 <z> <yaw> <pitch>;final;gbuffers:0`, within two or three blocks of `238.5 120 185`, yaw -35 to 35. The walls
must stay the same warm grey in every shot: no red, blue or green patches.

## Shadows that hold still

A white floor with fences, a tree, stairs, coloured glass and a wall. Go to `420.5 128 186.5 0 45` first and let the chunks load, then:

```
/fill 400 118 180 440 135 219 air;/fill 400 119 180 440 119 219 smooth_quartz;/setblock 420 127 186 barrier;/fill 412 120 194 412 122 194 oak_fence;/fill 414 120 196 418 120 196 oak_stairs[facing=south];/fill 414 121 197 418 121 197 oak_stairs[facing=south];/fill 422 120 197 422 123 197 oak_log;/fill 420 123 195 424 125 199 oak_leaves[persistent=true];/fill 428 120 192 428 123 200 oak_fence;/fill 408 120 200 414 124 200 stone_bricks;/fill 416 120 204 419 122 204 red_stained_glass;/fill 410 120 190 416 120 190 oak_fence
```

As a spectator (`gamemode spectator`: no arm, no falling), `advance_time` off, `time set 3000`, `-Prs.dev.viewTicks=14`, a `final` after each step:
ten steps of 0.17 blocks sideways; six turns of 0.7 degrees; six pictures without moving, with a `gbuffers:0` between them; eight times 20 ticks later.
The edges of shadows must stay where they are on the floor and not sparkle, and the shadow of the leaves must not sway. Then `time set` 500, 3000, 6000,
9000, 11500 and 18000: shadows turn from one side to the other and lie right below at noon, without stripes on sunlit floor or walls. The
reference is Complementary.

## Blocks that move

A double dark oak door in a stone wall, a lantern behind it, `time set 18000`, with Fancy World Animations and
`{"door_speed":"0.2","door_easing":"LINEAR"}` in `config/fwa.json`. Open one leaf and take a picture every few ticks: the leaf that swings
must be about as bright as the one that stands. Without the mod: `/summon falling_block ~ ~ ~2 {NoGravity:1b,Time:-32000}`, whose
sides must be darker than its top.

## Speed

To see what a change costs, run the same views twice with `-Prs.dev.profile=true` and
`-Prs.dev.viewTicks=100`, once with and once without the change (for a pack option: a copy of the pack
with the option's `#define` commented out), and read the `Dev harness profile` lines of the log:
frames and seconds per view. Leave the first view out, it includes loading. On lavapipe single views
differ by a tenth from run to run, so do each side at least twice and compare the means.

## Lake: water of every depth

A lake 47 blocks wide with a floor in steps, 1, 2, 5, 9 and 13 blocks deep, sand first and gravel further out, with walls, trees and blocks that
stand in it or behind it to be mirrored. Go there first (`tp @s 305.5 122 176.5 0 12`), let the chunks load (`gbuffers:0` three times), then
build it among the views:

```
/fill 270 104 178 340 119 192 dirt;/fill 270 104 193 340 119 208 dirt;/fill 270 104 209 340 119 224 dirt;/fill 270 104 225 340 119 240 dirt;/fill 270 120 178 340 124 240 air;/fill 270 125 178 340 131 240 air;/fill 270 132 178 340 138 240 air;/fill 270 119 178 340 119 240 grass_block;/fill 282 118 186 328 119 190 sand;/fill 282 117 191 328 119 196 sand;/fill 282 114 197 328 119 203 sand;/fill 282 110 204 328 119 212 gravel;/fill 282 106 213 328 119 226 gravel;/fill 282 119 186 328 119 190 water;/fill 282 118 191 328 119 196 water;/fill 282 115 197 328 119 203 water;/fill 282 111 204 328 119 212 water;/fill 282 107 213 328 119 226 water;/fill 295 120 230 312 127 236 stone;/fill 300 128 232 308 133 236 stone;/fill 288 120 229 288 125 229 oak_log;/fill 286 124 227 290 128 231 oak_leaves;/fill 318 120 229 318 126 229 birch_log;/fill 316 125 227 320 129 231 birch_leaves;/fill 324 120 200 324 124 200 spruce_log;/fill 298 118 199 300 121 201 stone_bricks;/fill 312 120 183 312 121 183 oak_planks;/setblock 309 119 193 oak_log;/setblock 309 118 193 oak_log
```

Views (from the shore; down into the shallows; from above; towards the low sun; night; from under water; rain):

```
/tp @s 305.5 120 183.5 0 12;gbuffers:0;gbuffers:0;final;/tp @s 303.5 120 187.5 20 50;gbuffers:0;final;/tp @s 305.5 136 180.5 0 32;gbuffers:0;final;/tp @s 330.5 121 205.5 90 8;/time set 11800;gbuffers:0;gbuffers:0;final;/tp @s 305.5 120 183.5 0 12;/time set 18000;gbuffers:0;gbuffers:0;final;/time set 6000;/tp @s 305.5 113 206.5 0 -10;gbuffers:0;gbuffers:0;final;/weather rain;/tp @s 305.5 120 183.5 0 12;gbuffers:0;gbuffers:0;gbuffers:0;gbuffers:0;final;/weather clear
```

Look at: whether the water gets darker and bluer step by step and the shallows stay clear; whether walls and trees are mirrored, upright and
without gaps; whether the surface is calm; whether a pale line runs where a block meets the water; whether the shore can be seen
from under water. Mirror images must also hold still while the camera turns: take the shore view from low down at a few directions
(`/tp @s 305.5 120 183.5 0 6`, then `3 6` and `-12 9`) and look for speckle, rings and patches cut off along straight lines. Worth a look besides: a swamp, whose water has another colour, and a sea with Scoria. The reference for water is Complementary.

## Reflections while zoomed in

With Scoria, in a world with a sea and land behind its shore (a new world of the harness has one at `900 70 900`, after a tour that makes the land:
`/tp` in steps of 200 blocks from 500 to 1300 both ways). From low over the water towards a shore, unzoomed and zoomed in on the water below it:

```
/tp @s 900 70 900 180 5;fov:70;final;/tp @s 900 70 900 180 4;fov:23;final;fov:10;final;/tp @s 900 70 900 182 5;fov:7;final
```

Look at: whether houses, hills and trees behind the shore stay in the water at every zoom, upright below what they mirror and without a dark edge;
whether the unzoomed view is as without *Off-Screen Reflection* (`-Prs.mirror.off=true`); whether a shore near by is free of pale patches.

## Enchantment glint

For the glint of a thing in the hand and of armour, under a pack that shifts the picture from frame to frame (Super Duper Vanilla 1.3.9 with its
default anti-aliasing) and under Pumice. A new world of the harness will do.

```
time set noon;weather clear;give @s diamond_sword[enchantments={sharpness:1}];summon armor_stand ~ ~ ~3 {Rotation:[180f],equipment:{chest:{id:diamond_chestplate,components:{enchantments:{protection:1}}},head:{id:diamond_helmet,components:{enchantments:{protection:1}}}}}
```

Views: `final` six times, `-Prs.dev.viewTicks=20 -Prs.dev.settle=200`. Look at the sword at the right edge in every frame: a violet sheen that moves
over it, never in stripes, never beside it. `-Prs.glint.exact=true` is the test from before 0.1.32, under which Super Duper Vanilla's sword has none.

## Effects of other mods on a held thing

For what another mod lays on a thing in the hand: it has to stay on the thing while the player walks. Needs such a mod in the run directory's
`mods/` (Jacaranda from Modrinth was used; never in the repository, and its licence forbids reading it) and the sword of "Enchantment glint".
The view only sways on even ground, so a floor is built in the air first:

```
time set noon;weather clear;fill ~-3 150 ~-3 ~3 150 ~40 stone;tp @s ~ 151 ~ 0 10
```

Views: `walk:on`, `final` eight times, `walk:off`, with `-Prs.dev.viewTicks=14 -Prs.dev.settle=200`. Look at the sword at the right edge: the pale
outline lies round it in every frame. `-Prs.modHand.own=true` is the way before 0.1.33, under which Super Duper Vanilla leaves the outline
well beside the sword in most frames.

## Depth of field

With the pack's depth of field on (off by default in BSL and MakeUp). `/fill -2 58 -10 0 62 -10 oak_planks`, something with fine detail 50 blocks behind it, and
the player at `0.8 60 -11.5 0 0`: the planks are sharp and what is far is blurred. At `1.2 60 -11.5 0 0`, looking past the planks, it is the other way round.

## Lights of every kind

In a closed room of stone at night, `viewTicks=100`: a copper lantern plain, waxed and waxed oxidized, lit candles of two colours, a lit candle cake, a lava cauldron,
a Nether portal. Of the lanterns the glass glows alike; of the candles and the cake the flame, and not the cake; around the warm ones nothing is green.

## Not covered yet

A natural cave with ores and lava,
entities, held lights, and coloured light while the player walks, or places and breaks lights.
