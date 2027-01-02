# ReShader

A shader pack loader for Minecraft Java 26.3+ that runs on the game's Vulkan and OpenGL backends.

ReShader loads Iris/OptiFine-format shader packs and drives them through Mojang's
RenderPearl rendering API, so it works on either backend and alongside Sodium. (Iris has
run on Vulkan as well since its version 1.12.3; ReShader is an independent implementation.)

Status: **beta**. It runs the packs listed below and the modpack it was built for. It has been run
on software Vulkan and OpenGL drivers and, on both, one NVIDIA card, and started on one AMD card. A [startup problem on that AMD card](docs/issues/0001-startup-freeze-amd-vulkan.md)
(a freeze, later a flashing screen) went away when the driver's shader cache was reset in AMD's software.

**[Download](https://github.com/LachieLab/ReShader-Vulkan/releases)** ·
**[Step-by-step install guide](docs/INSTALL.md)** ·
**[Report a problem](https://github.com/LachieLab/ReShader-Vulkan/issues)**

## Installing, in short

1. Minecraft 26.3 with Fabric Loader and Fabric API; no Iris.
2. Put the ReShader jar into `mods`.
3. Either setting of *Options → Video Settings → Graphics API* will do. ReShader was made for
   Vulkan and has been run far more there; on OpenGL it is new, and on a real card only tried on one (an RTX 5090).
4. Press `O` in a world to choose a shader pack. The bundled pack, Pumice, is selected to
   begin with.

The [install guide](docs/INSTALL.md) has every step, the keys, and what to do when something
is wrong.

This project is not affiliated with Iris, Sodium, OptiFine or Complementary.

## Choosing a pack

Shader packs go into the `shaderpacks` folder of the game directory, as zip files or folders.
The shader pack screen lists them, switches shaders on and off and opens a pack's settings
(profiles, sub-pages, sliders and descriptions as the pack defines them). It is reached

- with the `O` key in the game,
- from Sodium's video settings (*ReShader → General*; with Reese's Sodium Options, under the heading "General"), or the "Shader Packs..." button of the
  game's own video settings when Sodium is not installed,
- from Mod Menu's settings button.

`K` switches shaders on and off and `R` reloads the pack; all three keys can be changed under
Controls. Packs can also be dropped onto the shader pack screen to install them.

## Pumice, the bundled pack

ReShader comes with its own light shader pack, Pumice (`shaderpack/Pumice` in this repository).
Pumice has the same version as the ReShader it comes with, in its file name and in the first
line of its `shaders/shaders.properties`. It is installed as `shaderpacks/Pumice-<version>.zip`
when the game starts and is selected on a new installation that has no other pack. A newer
ReShader removes the Pumice an older one installed (`Pumice.zip` up to 0.1.0-alpha.7), and the
settings made for it, and the choice of it, go on to the new file. To change the pack, copy it
under another name first: the bundled file is put back whenever it differs from the one inside
the mod.

Pumice draws soft, coloured shadows, 192 blocks out by default (*Shadow Distance*) and fading over the last half of that, that hold still and fall straight down at noon (*Sun Angle* tilts them), a sky and fog built from the game's own colours (so
biomes, weather and other mods' changes carry through), clear water that mirrors the world, waving plants,
warm block light with a held-light effect, coloured light around lights that are not warm (soul
fire, redstone, copper, sea lanterns), glowing light sources, new chunks that come out of
the fog rather than appear at once, bloom, tone mapping, edge smoothing and sharpening.
Haze gathers towards the end of what is drawn and hides it: that is the render distance, or, with
Scoria 0.1.9 or newer, where its distant terrain ends in each direction. In rain the fog is thick, most of all at night.
On a dry day a light haze lies over the land as well, thickest low down and while the sun is low, and lit by the sun (*Haze Level*, 0 to 300 %, 100 % by default).
Water tints what lies below it by the depth and the biome's water colour, has a thin pale line where the shore or a
block stands in it (*Foam Line*), and mirrors what is on screen (*World Reflection*; off in the Low profile). With Scoria 0.1.33 or newer the sea also mirrors land that is
not on screen (*Off-Screen Reflection*; off in the Low profile), so a reflection no longer vanishes when you zoom in on it; lakes above or below sea level, creatures and clouds are mirrored only while they are on screen.
Caves and nights are dark, and a torch lights a warm pool around it and has a small, soft halo (*Bloom Strength*, a slider on the first page of the options, 0 to 400 %, 30 % by default; the Low profile has bloom off); *Cave Brightness* sets how much is seen where no light reaches. The textures of blocks are softened; *Texture Softness* (Image) sets how much, 40 % by default, 0 % leaves them as they are.
It draws clouds of its own after the game's pattern, with rounded edges and in the light of the sun, the sky or the moon; the game's *Clouds* setting
switches them off. Rain by day is grey, and a clear night sky dark blue.
A low sun warms the light and the horizon, and once it has set only a band above the land still glows. The sky of the End has a violet glow, faint rays
and stars, and the air of the Nether glows in the colour of the biome. Lava glows more than any other light.
With *Light Reflections* (under Lighting, off by default; needs *Coloured Light*) blocks that are looked along throw back the light of lamps, fire and lava as a soft
streak. It is rough: the streak lies where the glow of the lights is, not exactly below them, and can show through a wall.
In rain the ground gets wet, and here and there, some tens of blocks apart, puddles gather on level ground under the open sky; they mirror the world
and the sky as a blurred picture, and dry up afterwards (*Puddles*, under Atmosphere). There are none while the player stands in a biome where it does not rain. The Low profile has them off.
Shafts of light and ambient occlusion are optional. Almost
all of the work is done while the world is drawn; with the default settings only the sky,
the reflections, bloom and the final image need passes of their own. The Nether and the End have their own
lighting, and the Nether needs no shadow pass at all.

Coloured light: the game tells a pack how much block light reaches a spot, not what colour it has,
so Pumice remembers the lights it has seen, in a grid of 64 by 32 by 64 blocks around the player.
A light has to have been in view once; from then on it colours its surroundings from out of view
too, until the block is seen without it. Colour spreads through the space the player has looked
into and not through walls, a block a frame. Torches, lanterns, fire and other warm lights always give
the same warm light. Held lights, glowing mobs and other mods' light blocks
have no colour. It can be turned off under *Lighting*, and the Low profile has it off.

Pumice is an ordinary pack in the Iris/OptiFine format and holds no code from other packs.

## Pack compatibility

Checked so far, besides the bundled Pumice: Complementary Reimagined r5.10, Complementary
Unbound, BSL, BSL Classic, MakeUp UltraFast, Sildur's Vibrant, Super Duper Vanilla, Photon,
Bliss, Kappa, Nostalgia, Solas, Mellow, Insanity, Potato, Vanilla Plus, AstraLex, Aurora's,
Bloop, Body Camera, DrDestens, Hysteria, I Like Vanilla, Lite, Lux, Miniature, Pastel, Pixel
Perfect, RedHat, Spooklementary and VanillAA. Every program of these packs translates and
compiles for all three dimensions, and each pack draws the Overworld in a test instance.

Not usable, because they cannot do without compute shaders, images or storage buffers (see
below): Clarity, FastPBR, Noble, Pegasus, RenderPearl (the pack of that name), Rethinking
Voxels, Shrimple and Visual Vibrance.

Other packs in the format are expected to work to the degree they stay within what is
supported:

- gbuffers, shadow, shadowcomp, begin, prepare, deferred, composite and final programs, per
  dimension (`dimension.properties` or the `world0`/`world-1`/`world1` folders);
- pack settings, profiles and screens, `shaders.properties` with its conditions, custom
  uniforms (with the functions of both Iris and OptiFine), `block.properties`,
  `item.properties` and `entity.properties`;
- shader code as loose as other loaders take it: older GLSL versions, conditions that make no
  sense read as false, a pack's own copies of functions the language has since gained, texel
  offsets worked out while drawing;
- custom textures: images, plain pixel data, textures of one dimension and of three (kept one
  texel high and as an atlas of their slices, since the renderer has neither) and the game's own
  textures by name;
- colour buffers in the formats and sizes packs ask for (`size.buffer`, `scale`, `flip`), with
  mip levels where a program enables them. A pass of the renderer takes eight colour buffers;
  packs that write to more get a set for the sky, one for the world and one for the hands;
- the hands drawn where packs expect them: ahead of the deferred programs, or after everything
  else for a hand that holds a see-through block;
- the enchantment glint drawn by the pack's `gbuffers_armor_glint` program. The game itself
  now draws an enchanted thing and its glint in one go; with a pack it is drawn a second time
  for the glint alone, which is what packs are written for. It holds still on things in the hand
  under packs that shift the picture a little each frame to smooth edges, such as Super Duper Vanilla;
- new chunks fading in, for packs that do it themselves (`mc_chunkFade`): from the game's own
  terrain and from Sodium's alike.

The game's Vulkan renderer has no compute shaders, images, storage buffers, geometry shaders or
tessellation shaders, so neither has ReShader:

- A pack that says it cannot do without one of these (`iris.features.required`) is not used,
  and the shader pack screen says what it needs.
- A pack setting that does nothing but switch compute programs on stays off and is shown as
  unavailable in the pack's settings: Photon's coloured lights, for one.
- Anything else that cannot be compiled falls back to the game's own shader and is reported in
  the log. `setup` programs are not run.

Some packs build parts of the picture up over several frames (clouds, exposure); those take a
moment to settle after a pack is loaded.

`./gradlew test -PreshaderTestPacks=<pack>[:<pack>...]` translates and compiles every program of
the packs given, without starting the game.

## Using it in place of Iris

Remove Iris, add ReShader. Nothing else has to change:

- Packs are read from the same `shaderpacks` folder, and a pack's settings from the same
  `shaderpacks/<pack>.txt` file Iris and OptiFine use.
- On first start ReShader takes over the pack selected in `config/iris.properties`; without
  one, a pack that is alone in the folder is selected. Its own settings live in
  `config/reshader.properties`.
- ReShader and Iris cannot be installed together.

## Other mods

Pipelines other mods build on the game's own shaders are recognised by what they draw and get
the matching pack program without those mods having to do anything. Mods that already cooperate
with Iris through its public API (`net.irisshaders.iris.api.v0`: is a pack in use, is the shadow
pass being drawn, which program a custom pipeline belongs to) find the same API in ReShader.
ReShader does not claim to *be* Iris, though: mods that reach into Iris's internals when they
detect it simply see that Iris is absent.

What another mod draws on a thing in your hand with shaders of its own (the outline Jacaranda puts round an
enchanted item, say) is drawn by the pack's hand program, so it stays on the item under packs that move the
hand while you walk. The pack lights it, which can look a little different from the mod's own.

Water of other mods (the rivers of Streams Reflowing, say) looks like the pack's water unless the pack names it itself.

Sodium is supported (terrain is drawn by Sodium, shaded by the pack). So is Better Clouds: with it, Pumice
leaves the clouds to that mod. With any other pack that draws clouds of its own, switch one of the two off.

Distant terrain drawn by Scoria is lit by the pack too, with Scoria 0.1.7 or newer (not public
yet). Its land goes through the pack's terrain programs and its water through the pack's water
program, and packs are told a `far` that lies where the distant terrain ends. With Scoria 0.1.18 or
newer it also casts shadows into the pack's shadow map, is dimmed past the end of that map where hills and trees hide the sun, and its leaves are
lit as leaves. Not there yet: ice and stained glass in the distance are treated as water, and a pack's
own programs for distant terrain (`dh_terrain` and the like) are not used. Since 0.1.34 shadows also
fall on it under packs that place them by the depth of a pixel, such as BSL. Since 0.1.36 only its leaves cast
shadows under packs with a coarse shadow map (Super Duper Vanilla below Ultra): far cliffs had dark bands on them. Since 0.1.38, with Scoria
0.1.41 or newer, its water is in the shadow map too, so the bed of shallow distant water is lit in the water's colour, as Complementary does near the
player. Seen working with Pumice, Complementary
Reimagined, BSL, MakeUp UltraFast and, since 0.1.25, I Like Vanilla.

## Performance

- **Shadow casters are culled by the camera's view.** Only chunk sections and entities that lie
  between something on screen and the light are drawn into the shadow map; in most directions
  that is less than half of what the shadow map covers. Packs can steer this with
  `shadow.culling` as in Iris; a pack that records the blocks around the player while drawing
  the shadow map keeps every caster in range. A pack that gives no sunlight to
  places without sky light can also have caves left out, with
  `reshader.shadowSunlessTerrain=false` in its `shaders.properties`, as Pumice does.
- **Pipelines are compiled on background threads.** A pack's fullscreen programs are compiled
  side by side when it loads. The pack's version of each of the game's pipelines is built when
  the pipeline first draws something; ReShader remembers which ones those were
  (`config/reshader-pipelines.txt`, safe to delete) and from then on starts them ahead of time
  whenever a pack, a dimension or the game is loaded.

## Development

Start with [`CLAUDE.md`](CLAUDE.md): every change is written up in [`docs/DEVLOG.md`](docs/DEVLOG.md) and
keeps [`docs/HANDOVER.md`](docs/HANDOVER.md) true, in the same commit, so the next person or session can
carry on from the repository alone.

`-Dreshader.debug.pipelines=true` logs which pack program every pipeline is routed to, which is
the first thing to look at when another mod's geometry is not shaded as expected.

Start the game with the program argument `--vulkanValidation` (and Vulkan's validation layers
installed) before a release, and look for `Validation Error` in the log: the software driver
ReShader is developed on accepts calls that a real one may freeze on.

## Building

Requires JDK 25.

```
./gradlew build
```

The mod is written to `build/libs`, the pack on its own to `build/shaderpacks/Pumice-<version>.zip`.

## License

LGPL-3.0-only. See `LICENSE`.
