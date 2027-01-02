# Development log

Newest first. One entry per change or piece of work, written in the same commit; the form and the
rule are in [`CLAUDE.md`](../CLAUDE.md). Releases have their own notes in `docs/releases/`, and the
state of things now is in [`HANDOVER.md`](HANDOVER.md). Entries before 2026-12-10 were not kept; for
those, read `git log` and the release notes.

## 2027-01-02: Release 0.1.39
*Where: cloud session; published from the owner's computer. Commit: this one.*

- **What and why.** The owner's rule since today: each new version goes to `main` and out as a pre-release. He said yes to this one. `main` goes forward from 0.1.14 to 0.1.39
  without a merge commit; every branch on GitHub is in it. Notes for all since 0.1.5 in `docs/releases/v0.1.39.md`. No code changed since the entry below.
- **Checked.** The results of the entry below stand, since only documents changed. Both instance packs made from those of 0.1.5: new jar and version text, the rest byte for byte the same.
- **Not checked.** This version on a graphics card; the instance packs in a launcher, they still name Sodium 0.9.2. No release-files branch was made: it only carries files.

## 2027-01-02: Softer block textures in Pumice
*Where: cloud session. Commit: this one, on `fix/pumice-ore-glow`. Still 0.1.39: that was not handed out before.*

- **What and why.** The owner: textures look nicer with Super Duper Vanilla, "a bit more smoothed out, where pumice makes the textures look too contrasty and sharp". Measured,
  the texels of a texture stood 1.1 to 1.9 times as far apart in Pumice, against the brightness of the surface.
  - New option *Texture Softness* (`TEXTURE_SOFTNESS`, 0 to 80 %, 40 by default): a texel comes closer to the brightness of its whole texture and keeps its
    colour. The brightness of a block stays. Leaves, plants and all that has holes are left alone.
  - *Sharpening* is off by default (was Subtle).
  - `PumiceDefaultsTest.texturesAreSoftAndNotSharpened` keeps both defaults.
- **Checked.** Lavapipe on Vulkan, 854 by 480. Spread of brightness over its mean, before, now, Super Duper Vanilla: stone wall by day 0.132 0.094 0.073; grass 0.087 0.056 0.076;
  deepslate wall 0.362 0.232 0.235, floor 0.210 0.132 0.155. Mean brightness within 1 level of before. With Sodium 0.9.3 the same numbers, and the glow scene looks the same too.
  Unit tests pass. `tools/lookcheck.sh pumice`: one shot of 39 differed, the glowstone room (95th percentile 45 to 41, the softer stone), recorded anew. NOT RUN look of other packs.
- **Not checked.** A graphics card, speed (one more texture read a pixel), OpenGL, resource packs with larger textures, near blocks beside Scoria's distant ones.
- **Left open.** Creatures, items and plants are not softened.

## 2027-01-02: Lava, glowstone and sea lanterns have Super Duper Vanilla's halos
*Where: cloud session. Commit: this one, on `fix/pumice-ore-glow` (on a3bdc9a). Still 0.1.39: that was not handed out before.*

- **What and why.** The owner: "make the bloom/glow of lava, sea lanterns, and glowstone match those of superdupervanilla". The owner plays at Bloom Strength 30, so that is where
  they match, and 30 is the default now (was 80).
  - Each of the three has a halo colour and strength of its own (`LAVA_HALO`, `GLOWSTONE_HALO`, `SEA_LANTERN_HALO`), not from how bright they are drawn, so *Glow Strength* no
    longer makes their halo larger. Lava's is the same for every texel, or it would come and go with the moving texture. Glowstone and the sea lantern have block ids and materials of their own for it.
  - The glow levels off after the strength is applied and not before (`GLOW_KNEE` 0.5, was 1.4): before, a halo could not get steeper than a low plateau. So the
    halos of other lights and of ores are somewhat brighter close to them at 30 than in the entry below, still below Super Duper Vanilla's furnace.
- **Checked.** Lavapipe on Vulkan, `tools/looks/glow.scene` with two new dark rooms (and a third with a lava pool, left out again: its shot differs from run to run). Light added around the block, linear, in thousandths, green for the sea lantern and red for
  the others, 1, 5, 9, 13, 19 and 27 pixels from its edge, Super Duper Vanilla 1.3.9.h2 first:
  glowstone 157 97 58 45 27 14 and 157 100 57 39 19 7; sea lantern 285 184 120 87 52 26 and 273 198 132 91 48 23.
  Lava there swells and fades: 130 104 75 58 51 32 at its darkest and 499 388 290 207 155 93 in another shot; Pumice holds 257 213 157 104 70 39, between the two.
  Unit tests pass. `tools/lookcheck.sh pumice`: only the two dark rooms of ores differed, dimmer, for the default of 30; those and the new shots recorded anew. NOT RUN look of other packs.
- **Not checked.** A graphics card, speed, OpenGL, Sodium, the Nether and its lava sea, Bloom Strength far above 30.
- **Left open.** The surface of lava keeps Pumice's own pattern; Super Duper Vanilla's is smoother and has dark spots.

## 2027-01-02: Pumice's glow is much weaker, and ores have some of it
*Where: cloud session. Commit: this one, on `fix/pumice-ore-glow` (on `fix/far-water-tints-sunlight` f1c643d, 0.1.38).*

- **What and why.** The owner, with a picture of deepslate diamond ore beside lava: "Ore doesn't seem to glow" (*Ore Glow* on, level 3, Bloom Strength 30). Then:
  "make all bloom/glow in pumice much weaker -> more akin to superdupervanilla", and for ores "values used for furnaces when they're smelting something". Version 0.1.39.
  - Cause of the ores: the option only made the mineral's texels brighter. Since 0.1.20 the wide glow is gathered from light blocks alone, by their
    material, and ores have none; the other bloom starts at a brightness ores do not reach. Now the mineral has a material of its own (`MAT_ORE`, only
    with the option on), and `program/bloom.glsl` gathers it in its colour, by the level and not by luma. The pale texels of diamond, emerald and
    redstone glow as well.
  - The glow: the three sizes of it at 2.0, 0.5 and 0.15 (were 9, 13 and 9), what it casts on things at 1.0 (4.5), the bloom of bright things at 0.16 (0.32). The default
    of *Bloom Strength* stays 80, so a strength set by hand is much weaker too.
  - Super Duper Vanilla 1.3.9.h2 was run and looked at; its code was not opened. Of ores only redstone glows there.
  - `tools/looks/ores.scene` and `glow.scene` are new, and a scene can set options of the pack (sixth line).
- **Checked.** Lavapipe on Vulkan, 854 by 480, glow scene beside Super Duper Vanilla, at Bloom Strength 80 and 30. Brightness below the lit furnace, in steps of 5
  pixels: 125 94 75 61 50 47 there, 107 91 75 59 45 40 in Pumice; below the diamonds in the dark 50 36 25 18 13 10.
  The unit tests pass. `tools/lookcheck.sh pumice` told of the eight rooms lit by lamps in the cave scene (95th percentile 128 to 75 at the most, the middle as it was);
  those were recorded anew, because that is what was asked for. Daylight, sky, lake and the other cave shots pass by their old numbers.
  NOT RUN look of other packs.
- **Not checked.** A graphics card, speed, OpenGL, Sodium, the Nether, resource packs that change ores, Scoria's distant terrain (its ores do not glow by this).
  Levels 1 and 5 of *Ore Glow Level* were seen only with the stronger glow of before.
- **Left open.** The pale frame of a lit furnace glows with its fire in Pumice. Coal and ancient debris do not glow.

## 2027-01-02: Distant water colours the sunlight that falls through it
*Where: cloud session. Commits: 148d33f and the one that makes it 0.1.38, on `fix/far-water-tints-sunlight` (on `fix/pumice-light-reflections-off-by-default` c9a5357, 0.1.37).*

- **What and why.** Scoria's new picture check showed it: under Complementary shallow distant water has no blue, the bare sand shows through it, where the game's own
  water over the same sand is light blue. The owner said yes to a fix, and then to a build. Version 0.1.38, with Scoria 0.1.41.
  - Cause: Complementary gets most of that blue from the shadow map. Water in it colours the sunlight on what lies below. Of distant terrain only what is
    solid went in.
  - Scoria's branch of the same name adds `DistantTerrain.drawShadowsOfFluids`; `WorldPipeline.renderShadows` calls it in the translucent part, after the
    copy for `shadowtex1`. `ProgramMapping` gives it the pack's `shadow_water`; before, it gave it none. `ScoriaAdapter` leaves all sides of water in: the rule that keeps the ground from shading itself would drop its surface.
  - `ShaderTranslatorTest.distantWaterIsWholeInTheShadowMap` fails without the last; the limits of Scoria's picture check fail without the whole.
- **Checked.** Lavapipe on Vulkan, Scoria's `tools/lookcheck.sh`, 854 by 480, noon, distant terrain against the game's own chunks over the same land. Complementary
  Reimagined r5.10.1, worst of 64 tiles: `lake-west` +23 to +10 %, `down-steep` +25 to +12 %, `forest-above` +23 to +4 %; pixels more than 24 levels off there from 12 to 16
  down to 3 to 8 %. BSL 10.1.10: as before, PASS. `tools/check.sh`: PASS unit tests, PASS look of pumice (28 shots), NOT RUN look of other packs.
- **Not checked.** A graphics card, speed, OpenGL, Sodium, motion, dusk and night. Iris draws distant shadows by another way and is not changed: the fault should be there too.

## 2027-01-01: Light Reflections are off by default in Pumice
*Where: cloud session. Commit: this one, on `fix/pumice-light-reflections-off-by-default` (on `fix/striped-far-cliffs-in-low-sun` c0282f8, 0.1.36).*

- **What and why.** The owner, with a picture of a corridor with lanterns (Pumice 0.1.34): "lighting bouncing off blocks viewed at an angle: does not make sense
  for where the light sources are". A gold sheen lay over the whole width of a black carpet. Given the choice of a mended version or none, the owner chose
  *Light Reflections* off by default. Version 0.1.37.
  - Cause: `lightSheen` follows the mirrored ray through the grid of coloured light and takes the glow spread in it for the lamps. So the sheen lies
    wherever glow is, and shows through walls: rock is not asked about. `if (sheen > 0.05)` also cuts it off along a hard edge.
  - `LIGHT_SHEEN` is off in `lib/settings.glsl` and in every profile. How it works when switched on is unchanged, faults and all; the README and the
    option's text say so.
  - `PumiceDefaultsTest` fails when it is on by default or a profile switches it on. `tools/looks/pumice.json`: cave_08, cave_10 and cave_12 are recorded
    anew, because the look check told of them (a little darker without the sheen: soul lights, redstone, copper). The other numbers are as they were.
- **Checked.** Lavapipe on Vulkan: the corridor rebuilt, with the option on (the sheen) and off (gone).
  `tools/check.sh`: PASS unit tests, PASS look of pumice (28 shots), NOT RUN look of other packs.
- **Not checked.** A graphics card, OpenGL, Sodium, speed (it should only gain). A player who had chosen the option by hand keeps it on.
- **Left open.** A trial that looks for the light blocks themselves and stops at rock put the reflections below their lamps in the same scenes. It is not in
  the repository; the owner did not choose it.

## 2027-01-01: No dark bands on distant cliffs under packs with coarse shadow maps
*Where: cloud session. Commit: this one, on `fix/striped-far-cliffs-in-low-sun` (on `feat/pumice-more-haze` b558ce7, 0.1.35).*

- **What and why.** A friend of the owner saw "weird striping on distant terrain" with Super Duper Vanilla on Vulkan; in the recording dark wavy bands lie on a far cliff in low
  sun and change as the player moves. The owner said yes to a fix. Version 0.1.36.
  - Cause, most likely: distant terrain is in the pack's shadow map since 0.1.19. That pack's map is 1024 over 128 blocks (Medium) and bent, so far out a texel is wider
    than a block, and the steps of a cliff the sun grazes shade each other in blotches. The game's own chunks get them too at that distance.
  - Under a map that coarse (`ShadowSettings.coarse`, 0.7 blocks a texel at 100 blocks) only the leaves of distant terrain go into it. The ground gets Scoria's
    baked shade from the render distance on. Leaves stay in, or far woods would be too bright again (0.1.34).
  - Tried and dropped: smaller merged faces and the depth of 0.1.34 (no difference), casters moved away from the light (worse).
- **Checked.** Lavapipe on Vulkan, 1280 by 720, Scoria 0.1.38, the scene "Distant cliffs in low sun" in VISUAL-TESTS: bands on Super Duper Vanilla Medium, High (2048)
  and Low (512) before, none after. BSL with the change and with it switched off: 0.2 to 0.4 of 255 apart.
  Scoria's near-against-far check: BSL passes its limits (e5b6416). Super Duper Vanilla Medium has no limits of its own and passes the default ones neither
  with 0.1.35 nor with this; far against near is at most 0.5 % apart between the two in every view.
  `tools/check.sh`: PASS unit tests, PASS look of pumice (28 shots), NOT RUN look of other packs. `./gradlew build`: 89 tests, 1 skipped, 0 failed.
- **Not checked.** A graphics card, OpenGL, Sodium, speed (paused by the owner). The friend's version of the pack, profile and card are not known; that the bands are
  the same was judged by eye. Complementary at 1024 and MakeUp, which the rule can also meet.
- **Left open.** Under such packs far hills cast no shadows, and a far cliff in low sun is brighter than before. Near chunks can still show the bands. How a pack bends its map is not
  read, only assumed.

## 2027-01-01: More haze in Pumice, golden at dusk
*Where: cloud session. Commit: this one, on `feat/pumice-more-haze` (on `test/regression-checks` 914c9cd, with `fix/far-land-gets-no-shadow-with-some-packs` 9475e9f, 0.1.34, merged in).*

- **What and why.** The owner: "I want pumice to have a little more fog and haze, like complimentary and BSL". He saw pictures of a trial beside both packs
  and said yes to a build. Version 0.1.35.
  - `lib/fog.glsl`: haze for every block of the way (`hazeThickness`), thinner with height, half of a place at most (`HAZE_MOST`); none in rain, the
    Nether and the End. Slider *Haze Level* (`HAZE_LEVEL`, 100).
  - Three first trials with more of the same fog only looked greyer. Pumice's haze was not much thinner than theirs but darker and without colour, so it
    now has the sun's light in it, and the horizon under a low sun (`pumiceBand`, `pumiceAway`) is warmer. That changes the sky low down as well.
  - `tools/looks/pumice.json`: the daylight, sky and lake numbers are recorded anew. The cave numbers are left as they were.
- **Checked.** Lavapipe on Vulkan, 1280 by 720, Scoria 0.1.34, land made about 700 blocks out, beside Complementary Reimagined r5.10.1 and BSL 10.1.10: morning,
  noon, dusk and after sunset from above and on the ground. The Nether, the End and underground look as before (on the trial before the last, which differs
  in colours only). Rain by day measured the same as unchanged Pumice given the same way (mean 134 of 255 both). `tools/lookcheck.sh pumice` against the
  numbers of 0.1.33: 6 of 28 shots moved, all of daylight, sky and lake, none of the 11 cave shots.
  On this commit, with the new numbers: 28 of 28 pass. `./gradlew build`: 88 tests, 1 skipped, 0 failed.
- **Not checked.** Speed: the owner has paused speed tests, and fog is one of Pumice's dearer steps. A graphics card, OpenGL, Sodium, land beyond about
  700 blocks.
- **Left open.** The morning is still greyer than in both packs. In day rain a pack given with `-PreshaderDev` fogged white in the cloud where the bundled one
  did not, with unchanged Pumice too; why was not looked into.

## 2027-01-01: Checks that fail when a fix undoes what was reached elsewhere
*Where: cloud session. Commit: this one, on `test/regression-checks` (on `fix/mod-outlines-follow-held-item` e3107f9, 0.1.33). No change to the mod or to Pumice, no new version.*

- **What and why.** The owner: "for each feature, there needs to be regression checks to ensure that one fix does not undo the progress already
  made elsewhere." The scenes of VISUAL-TESTS were judged by eye and had no numbers to be held against.
  - `tools/lookcheck.sh` takes the daylight, cave, sky and lake scenes by itself and holds 28 shots against `tools/looks/pumice.json`: brightness
    at the 5th, 50th and 95th percentile and mean red, green and blue, off when more than 8 % and more than 2 levels away.
  - The scenes stand in a flat world, built once from the server's console. In a hilly new world the building commands came before the chunks and
    the first try shot the sea floor. The player is a spectator: no arm, no falling.
  - `tools/check.sh` runs the unit tests and that, and is now in `CLAUDE.md` and `RELEASING.md` as a step before every build.
  - Scoria has the counterpart (its own branch `test/regression-checks`): distant terrain held against the game's own chunks, without a pack and
    under Pumice, Complementary and BSL, and for the owner's PC the count of holes and a speed budget.
- **Checked.** Lavapipe, 854 x 480, Pumice 0.1.33: recorded once, run again, all 28 shots pass, none more than 1 level away.
  The caves of Pumice 0.1.13, from before they were made darker, against the same numbers: all 11 shots fail, the middle brightness about twice what
  is written down. The 87 unit tests passed on this base before the change; no Java was changed since.
- **Not checked.** On a graphics card (its numbers go into a file of their own, `pumice-card.json`, not recorded yet). Rain, the Nether and the End are
  not among the shots. Other packs have no stored numbers. Speckle, seams and misplaced shadows are not seen by these numbers.
- **Left open.** A change that is meant to alter the look, such as more haze in Pumice, has to record the numbers anew.

## 2027-01-01: Distant terrain has shadows on it under BSL
*Where: cloud session. Commit: this one, on `fix/far-land-gets-no-shadow-with-some-packs` (on `fix/mod-outlines-follow-held-item` e3107f9, 0.1.33).*

- **What and why.** The owner, with screenshots under four packs: "tree leaf colours don't match those within player's render distance". He saw the cause and a
  trial and said yes to a build. Version 0.1.34.
  - Cause. Scoria draws what is solid into a depth of its own, with a near plane of 1 block. Since 0.1.25 the corners get the game's depth when a pack computes
    with `gbufferProjection`, but `gl_FragCoord.z` still told Scoria's. BSL works out the place of a pixel from that and `gbufferProjectionInverse`, came out some
    20 times too far off, outside its shadow map, and took everything as lit: written out as a picture, the shadow on far leaves was 1.0 everywhere, on
    the game's own about 0.55.
  - `ScoriaAdapter.fragmentInit` now sets what the pack reads as `gl_FragCoord.z` from `gl_FragCoord.w` and `gbufferProjection` (`GAME_DEPTH`), only in programs that
    read it and not in the shadow map. All solid distant terrain gains by it, not only leaves.
- **Checked.** lavapipe on Vulkan, 1280 by 720, Scoria 0.1.38, Better Leaves 9.6, a dark forest; the same land drawn by the game (render distance 14) and by Scoria from
  64 blocks on. How much brighter the far wood is than the game's own, against the same for the near wood, before and after: BSL 10.1.10 at noon 19 to 20 and
  4 to 7 %, in the morning 23 to 24 and 3 to 5 %. Complementary Reimagined r5.10.1 1 to 2 % at noon and within 2 % in the morning, before and after. Pumice 7 to 8 and 5 % at noon, though
  none of its programs reads that depth, so this is how far its runs differ. Super Duper Vanilla 1.3.9 4 to 9 and 5 to 12 %: no gain, and it reads that depth nowhere on terrain.
  `./gradlew build`: 88 tests, 1 skipped, 0 failed; one new, for the depth told.
- **Not checked.** A graphics card, speed, OpenGL, Sodium, other packs, rain, night, a view that sways while walking.
- **Left open.** The small rest in Pumice and Super Duper Vanilla. BSL's farthest hilltops, drawn at coarser levels, are still a little bright. In the owner's Complementary screenshot
  the far wood was much brighter than the near one; that was not reproduced.

## 2026-12-31: Another mod's outline stays on the held item under packs that move the hand
*Where: cloud session. Commit: this one, on `fix/mod-outlines-follow-held-item` (on `fix/glint-flicker-under-packs` 39d081b, 0.1.32).*

- **What and why.** The owner, with screenshots from his game (Super Duper Vanilla, Jacaranda 1.1.0, Punchy 3.2c): "outline of enchanted item (from
  jacaranda mod) doesn't correctly bob with enchanted items with some shaderpacks". He saw the cause and a trial and said yes to a build. Version 0.1.33.
  - Cause. Jacaranda draws the outline with pipelines of its own shaders (`pipeline/jacaranda_outline_depth`, `_emissive`, `_edge_emissive`, as
    `rs.debug.pipelines` names them). Only the game's shaders were mapped to pack programs; a mod's own were left to draw as they are. Super Duper
    Vanilla's `gbuffers_hand` moves what is in the hand in its vertex stage, by the walking sway in `gbufferModelViewInverse[3]` and by its
    anti-aliasing shift, so the item went where the pack put it and the outline where the game did. Pumice moves nothing and showed no fault.
  - `ProgramMapping.classify`: in the two hand phases a pipeline with shaders of its own is taken as the game's `core/item`, and so goes to the
    pack's hand program, when it draws textured, coloured corners with a depth test from one stream and takes no push constants
    (`drawsLikeAHeldThing`). `-Dreshader.modHand.own=true` is the old way.
  - Jacaranda is all rights reserved, and its licence forbids reading or analysing its code and shaders. It was only run, from Modrinth, in a
    scratch directory; nothing of it is in the repository, and what is said of it here is what ReShader's own log says.
  - HANDOVER: the glint fix of 0.1.32 is now noted as seen steady by the owner on his card.
- **Checked.** Software drivers (lavapipe), a new world of the harness, the scene now in `VISUAL-TESTS.md` under "Effects of other mods on a held
  thing", eight frames walking, Jacaranda 1.2.0 (1.1.0 is no longer offered for 26.3). Super Duper Vanilla 1.3.9, before (and now with
  `rs.modHand.own`): the outline lies well beside the sword in most frames. After: round the sword in eight of eight; it is brighter, with the pack's
  glow. With Punchy 3.2c as well: the same, before and after, in Punchy's pose. OpenGL: round the sword, eight of eight. Pumice: on the sword before
  and after; after, it is lit like a thing, pale on the sunny side and not an even grey. `./gradlew build`: 87 tests, 1 skipped, 0 failed.
- **Not checked.** A graphics card. Sodium. Jacaranda's other effects (auras, glyphs, particles; its pipelines outside the hand phases keep their own
  shaders) and its outlines on armour and on things other players hold, which could part in the same way under a pack that moves entities. Other
  mods that draw in the hand with their own shaders: one that draws something a hand program lights badly (a glow meant to be added, say) now looks
  different, and the switch above is the only way back. Whether Iris shows Jacaranda's outline the same was not run.

## 2026-12-31: The enchantment glint no longer comes and goes on held things under Super Duper Vanilla
*Where: cloud session. Commit: this one, on `fix/glint-flicker-under-packs` (on `feat/pumice-reflections-stay-on-zoom` 3e8e713, 0.1.31).*

- **What and why.** The owner: "ReShader + SuperDuperVanilla shaderpack - enchanted weapons: enchanted glint effect flickers. Find cause. Can it be
  fixed through reshader without modifying the shaderpack?" He saw the cause and a trial and said yes to a build. Version 0.1.32.
  - Cause. The glint is a second draw of the same thing with the pack's `gbuffers_armor_glint`, and it was let through only where its depth was
    exactly the depth already there. Super Duper Vanilla 1.3.9 (its version for 26.3) puts a thing in the hand somewhere else than its glint: its
    `gbuffers_hand` adds the frame's sub-pixel shift of its anti-aliasing (`ANTI_ALIASING 2`, the default) and goes by way of the player's
    position, its `gbuffers_armor_glint` does neither. (Its 1.3.8 shifted both.) Armour on an entity is placed by the same sums in both and was right.
  - `WorldPipeline.glintDepth`: the glint goes wherever it is no farther away than what is there, drawn two steps of the depth's slope nearer
    (`GLINT_SLOPE_BIAS`). The shift is under half a pixel, so that covers it.
  - That alone let the glint lie on what the thing's texture cuts away, beside the sword, since nothing nearer is drawn there. So the glint draw
    reads the thing's own texture too and leaves those places out: `HostAdapter.Config.glintCutout`, with the alpha the first draw cuts at.
  - `-Dreshader.glint.exact=true` is the old test. The pack is not touched and is not in the repository.
- **Checked.** Software drivers (lavapipe), a new world of the harness, the scene now in `VISUAL-TESTS.md` under "Enchantment glint", six frames each.
  Super Duper Vanilla 1.3.9 from Modrinth, settings as they come. Before (and now with `rs.glint.exact`): no glint on the sword in any frame; with
  the pack's anti-aliasing set to 1 in a copy, glint in thin stripes. After: a violet sheen over the whole sword that moves from frame to frame,
  nothing beside it; the armour on the stand as before. With a flat glint texture in a trial the sheen covered the sword evenly in six of six
  frames. OpenGL: the same, four frames. Pumice, old test against new: no difference seen. `./gradlew build`: 85 tests, 1 skipped, 0 failed.
- **Not checked.** A graphics card, where the owner saw flicker and the cloud saw none at all; that it is the same fault is concluded, not seen.
  Sodium. Other packs than these two. A thing held by another player or seen from behind (F5), tridents, elytra, shields, items on the ground
  and in frames. Up to half a pixel of glint may lie beside a thing's outline where it is not cut out but ends; not looked for. A steep face
  could need more than two steps.

## 2026-12-31: Pumice's sea mirrors land that is not on screen, so reflections stay when zoomed in on
*Where: cloud session. Commit: this one, on `feat/pumice-reflections-stay-on-zoom` (on `feat/pumice-fewer-puddles-smooth-reflections` 8a52e41, 0.1.30).*

- **What and why.** The owner: "reflections are sharp when not zoomed in, but when zooming in on reflections in distant terrain/water, the reflections
  disappear when zoomed in on them. Something to do with screen space reflections?" It is: `traceReflection` gives up where the mirrored ray leaves the
  screen, and zoomed in on the water the land it mirrors is above the screen's top. His zoom mod (CinematicZoom) changes the field of view properly and
  `gbufferProjection` follows it. He saw a trial in pictures and said yes to a build. Version 0.1.31; needs Scoria 0.1.33 for the new part.
  - Scoria draws what is solid of its distant terrain upside down about sea level into a picture half the size of the screen (its `DistantTerrain.mirrorAt`
    and `mirror`). `ScoriaCompat` asks for it in the frames after a program has read the sampler `reshaderMirror`, which `WorldPipeline.bindSampler` hands
    out (black without Scoria, an older Scoria, or no picture this frame). `reshaderMirrorLevel` is how far the sea's surface lies above the camera.
  - Pumice, `program/composite.glsl`, the `WATER_SSR` block: where the screen trace finds nothing (or fades out at the screen's edge) and the water lies on
    that level, the picture is read where the camera's mirror image sees along the mirrored ray, four texels mixed by hand with the empty ones left out,
    fogged by the length of the light's way. New option `WATER_MIRROR`, *Off-Screen Reflection*, off in Low. `lib/trace.glsl` and the puddles are untouched.
  - Harness view `fov:<degrees>`.
- **Checked.** Software drivers, a new world of the harness, the sea at `900 70 900` after a tour that made the land, Scoria 0.1.33, the scene now in
  `VISUAL-TESTS.md` under "Reflections while zoomed in". Before (0.1.29 and the same code with `-Dreshader.mirror.off=true`): at a field of view of 23, 10
  and 7 degrees the houses, hills and far trees behind the shore are missing from the water, which mirrors sky there. After: they are in the water at all
  three, upright below what they mirror; unzoomed the picture is as before. The mirror image alone against the screen trace alone, same view: same place
  and size, a little bluer and blockier. Vulkan and OpenGL alike. Without Scoria in the mods folder: no error, reflections as before.
  `./gradlew build`: 82 tests, 1 skipped, 0 failed.
- **Not checked.** What it costs on a graphics card: lavapipe drew 1.2 to 1.4 frames a second with and without. Scoria draws its land a second time, and
  much of that cost is per corner, so half the size will not halve it. The other scenes of `VISUAL-TESTS.md` were not run again: the change acts only on
  water at sea level with Scoria present, and their water lies at height 119 (not looked at all the same). Sodium, the Nether and End, rain, night, the
  zoom mod itself, movement.
- **Left open.** Only the sea's level: a lake higher or lower keeps the reflection from the screen. The mirror image is lit as the game lights, without
  the pack's shadows, and holds no creatures or clouds. It is drawn in every frame above sea level while the option is on, water in view or not.

## 2026-12-31: Pumice: far fewer puddles with a blurred mirror image, light reflections without steps
*Where: cloud session. Commit: this one, on `feat/pumice-fewer-puddles-smooth-reflections` (on `perf/pumice-faster-land-shading` 87199b6, 0.1.29).*

- **What and why.** The owner, playing 0.1.29: in rain "it looks like the floor is flooded", puddles should be "far fewer and more spread out", their
  reflections "lower resolution and smudgy"; and, on a night picture, light reflected by blocks seen at a sharp angle "show with a stair-stepped
  appearance", to be smooth and feathered. He saw both trials in pictures and said yes to one build. Version 0.1.30.
  - `lib/puddles.glsl`: a second, slow noise says where water gathers at all, in stretches some tens of blocks apart; between them the ground is only wet.
    A puddle has a crisp edge, lies in a narrow damp spot, and drops make rings on it near the camera (this part was tried by another session on 0.1.27 and
    never built). At full wetness about half of level ground was under water before.
  - `program/composite.glsl`, the puddle block only: the mirrored ray takes 14 steps that grow by 1.4 instead of 32 that grow by 1.13, and the picture is
    read nine times round the hit, wider the further the hit lies from the puddle on screen. Wet ground 0.80, damp 0.56, under water 0.42 of its colour.
    Water's own reflections (`WATER_SSR`) and `lib/trace.glsl` are untouched.
  - `lightSheen` in `program/gbuffers.glsl`: the grid of coloured light is read at four spots 0.62 blocks round the ray, at two heights, and the power
    that narrows the streak is 6 instead of 11. Light in the grid falls off block by block; one read, sharpened by that power, drew the streak's edge in
    steps a block long.
- **Checked.** Software drivers, the scene of "Lava, light on blocks, and puddles" with a campfire, glowstone and a sea lantern added, before and after
  from the same views. Rain by day and at midnight with `pumiceWet` following `rainStrength` in a copy of each pack: before, the grass and the stone were
  mostly under water; after, about eight puddles in view, the lamps mirrored in them as a soft glow. Midnight, clear, three views close to the lamps: the
  stepped edges are gone, the streaks are a little wider and fainter than before. Vulkan, OpenGL, and Vulkan with Sodium 0.9.4: the same, no shader errors
  in the logs. `./gradlew build`: 82 tests, 1 skipped, 0 failed.
- **Not checked.** Speed on a real card: the software driver drew 1 to 2 frames in each measured second with either pack, which says nothing. The streak
  reads the grid four times as often as before, where it shows at all. Scoria present, the Nether scene, noon (the streak is not drawn in daylight and
  puddles need rain, so nothing there should differ; not looked at). Puddles in motion, and the drop rings on a real card.
- **Left open.** The mist look (`reshader/soft-ground-mist/` in the project's files) and three picture fixes of another session (clouds over far
  mountains, the shadow's straight edge, the reach of light reflections) still wait for the owner's yes and are not in this version.

## 2026-12-30: Pumice shades land faster: fog on solid blocks once for every pixel
*Where: cloud session, measured on the owner's computer. Commit: this one, on `perf/pumice-faster-land-shading` (on `fix/general-heading-with-reeses-options` b36c3cb, 0.1.28).*

- **What and why.** The owner's play instance ran at about 6.4 ms a frame at 4K with Pumice, and with plain land shading 1.8 ms less. He asked for a
  trial with the same look and more speed, saw the numbers and said yes. Version 0.1.29.
  - The fog of solid blocks moved from `program/gbuffers.glsl` to `program/deferred.glsl` (`FOG_LATER`). There it is worked out once for each pixel
    that is seen; before, also for all land drawn and then hidden behind nearer land, which from high up is most of it. Not in the Nether, where
    glowing blocks shine through the fog, and not for creatures, block entities, water, clouds and the hand, which are as before.
  - Plants have a material of their own, `MAT_PLANT`, so that the deferred program can tell solid blocks (fog still to come) from `MAT_DRY` things
    (fog already on). Ambient occlusion counts plants in as before.
  - Block light returns at once where the level is nought, and the shadow lookup where the spot lies outside the shadow map sideways, before
    the work for the texel offset. The direction of the light is no longer normalised for every pixel (`shadowLightPosition` has length 100).
- **Checked.** The owner's computer, RTX 5090, 4K, hidden, his modpack copy with Scoria 0.1.22, ReShader 0.1.27 and Sodium 0.9.3, 60 s a run, the two packs
  in turns. These runs had the mist and picture trials of two other threads under both packs, which are not in this commit. High view at noon:
  7.06, 6.97, 7.01 ms before and 5.72, 5.64, 5.64 ms after (142 and 176 frames a second). In a forest on the ground: 2.99 and 2.83 ms before, 2.85 and 2.64 after,
  which is within what two runs of one pack differ by. Pictures there: no difference seen in land, plants, shadows and water. Software driver, this commit
  against 0.1.28, the same view pixel by pixel: noon from high up and on the ground, dusk, midnight, rain, under water, the Darkness effect, the Nether,
  the End: differences only where clouds, leaves, rain or creatures had moved, as much as between two runs of one pack. No shader errors.
  `./gradlew build`: 82 tests, 1 skipped, 0 failed.
- **Not checked.** This commit by itself on a real card (the measured packs had the other trials in them). The scenes of `VISUAL-TESTS.md` as written there; the views above
  stand in for them. Ambient occlusion on (it is off by default), other options off their defaults, blindness, lava and powder snow from inside, a cave,
  chunks fading in, Sodium absent on a real card, Scoria 0.1.28.

## 2026-12-30: "General" shows in Reese's Sodium Options too
*Where: cloud session. Commit: this one, on `fix/general-heading-with-reeses-options` (on `feat/sodium-settings-one-group` c93531b, 0.1.27).*

- **What and why.** The owner, in his modpack: the "General" of 0.1.27 was not there. Reese's Sodium Options 2.2.6 draws Sodium's screen there, and it lists
  no pages for a mod that has only one (its own entry has none either), so the page's name was seen nowhere. The page's one option group now carries the
  name where that mod is loaded, and Reese's shows it as a heading that folds. In Sodium's own screen the group stays unnamed, or "General" would stand
  there twice. Only Sodium's public options API is used; nothing of Reese's was read but its `fabric.mod.json`. Version 0.1.28.
- **Checked.** Software drivers, with Scoria 0.1.25 and this fix in it: Sodium 0.9.3 with Reese's Sodium Options 2.2.6 and Sodium Extra 0.9.6 on OpenGL, as
  in the owner's instance: the heading is there, and "Shader Packs..." under it opens the pack screen and comes back. Sodium 0.9.4 alone on Vulkan: as before.
  `./gradlew build`: 82 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, the owner's whole modpack, other versions of Reese's Sodium Options. The scenes of `VISUAL-TESTS.md`: nothing that draws the world changed.

## 2026-12-29: ReShader has a "General" page in Sodium's video settings
*Where: cloud session. Commit: this one, on `feat/sodium-settings-one-group` (on `feat/pumice-lava-glow-and-puddles` e2b8887, 0.1.26).*

- **What and why.** The owner wants each of our mods to have one named sub-section there, as Sodium's own General and Quality. ReShader had only a link,
  "Shader Packs...", straight to its screen. It is now a page "General" with that as its one line, so there is one more click to the pack screen.
  A switch for shaders was tried on the page and left out: switched off in the pack screen, Sodium went on showing it on. Version 0.1.27.
- **Checked.** Software drivers, with Scoria 0.1.22: the page shows and opens the pack screen, and its Done leads back, on Vulkan with Sodium 0.9.4
  and on OpenGL with 0.9.2. `./gradlew build`: 82 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, Sodium 0.9.3, other languages (there is only English). The scenes of `VISUAL-TESTS.md`: nothing that draws the world changed.

## 2026-12-29: Pumice's lava glows, blocks throw back light, and rain leaves puddles
*Where: cloud session. Commit: this one, on `feat/pumice-lava-glow-and-puddles` (on `fix/far-land-missing-with-some-packs` e487381, 0.1.25).*

- **What and why.** The owner played 0.1.24: lava does not seem to glow and should do so more than fire; bloom a fifth weaker by default; light should
  reflect off blocks seen from a sharp angle; rain should leave patchy puddles with clear reflections. He saw pictures of a trial and said yes.
  - Lava: the glow took what is brighter than a limit by luma, and orange has little of that. Lava now counts by its red, shines more through
    the Nether's fog, and is not bleached by its own glow. Fire burns less brightly and stays orange.
  - *Bloom Strength* is 80 % by default instead of 100 %. What a player has saved stays.
  - *Light Reflections* (`LIGHT_SHEEN`): the mirrored ray is followed through the grid of coloured light. Following it over the screen was tried first and
    dropped: hard edges, and streaks all over distant blocks in fog.
  - *Puddles* (`RAIN_PUDDLES`): wet, darker ground and puddles in the composite program, with the reflections water has.
- **Checked.** Software drivers, 1280 by 720, before and after: the scenes "Lava, light on blocks, and puddles" and the lava views of "The Nether and the End" on Vulkan; the finished pack
  on Vulkan with Sodium 0.9.4 and on OpenGL (rain, leaves in it, fire and lava), and with both new options, coloured light and *World Reflection* off. That was on top of 0.1.24;
  0.1.25 changes only how Scoria's terrain is drawn. No puddles in a dry biome or on leaves. With Scoria 0.1.20 on 0.1.25: rain, a clear day from above and a lava lake.
  Speed on lavapipe, frames a second before and after: beside lava 6.2 and 5.1, lamps at night 3.1 and 3.2, rain 3.2 and 2.8, noon 3.5 and 3.3 (the last two before
  the sheen was made cheaper). `./gradlew build`: 82 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, puddles on distant terrain, movement, a natural landscape in rain, a walk from a dry biome into a wet one.
- **Left open.** Puddles go by the biome the camera is in: from a desert none are seen in the wet land next to it. The game's rain splashes are still blue.
## 2026-12-29: Distant terrain is there in packs that use the game's own projection
*Where: cloud session. Commit: this one, on `fix/far-land-missing-with-some-packs` (on `feat/pumice-sunset-end-nether` 40afd19, 0.1.24).*

- **What and why.** With I Like Vanilla, Scoria's distant land was missing or black; seen in test pictures, and the owner asked for the fix. Scoria draws what is
  solid into a depth of its own, with a near plane of 1 block, and turns it into the game's afterwards. The projection it hands over says so, but this pack
  multiplies by `gbufferProjection`, which is the game's with a near plane of 0.05. Its land was then read as some 16 to 20 times too far off, and the pack's fog
  painted sky over it. `ScoriaAdapter.vertexPost` now works out the depth of every corner anew, from its `w` and the projection handed over, whichever
  the pack used. The projection also holds the swaying of the view, so the slope is taken from whole rows of it. Not in the shadow map, which has no perspective.
- **Checked.** Software drivers, 960 by 540, Scoria 0.1.20, render distance 6, a flat sea with islands, from 104 and 72 blocks up, before and after, on Vulkan: with I Like
  Vanilla 1.5.0b the islands and the sea bed are there where they were missing or black; Complementary Reimagined r5.10.1, MakeUp UltraFast 9.6b, BSL 10.1.10 and Pumice
  look the same, but for what Scoria had read by then. I Like Vanilla also on OpenGL, and on Vulkan walking with view bobbing on.
  `./gradlew build`: 82 tests, 1 skipped, 0 failed; one new, for the depth while the view sways.
- **Not checked.** A real card, Sodium, OpenGL without clip control, the Nether and the End, other packs that use `gbufferProjection`, speed. The scenes of
  `VISUAL-TESTS.md` without distant terrain were not run: only the shader code for Scoria's terrain changed.

## 2026-12-29: Pumice's sunset, the sky of the End and the air of the Nether
*Where: cloud session. Commit: this one, on `feat/pumice-sunset-end-nether` (on `feat/pumice-clouds-and-rain-sky` e70e8d0, 0.1.23).*

- **What and why.** Left open by the entry below; the owner saw pictures of a trial next to Complementary (compared by picture only) and asked for all three.
  - A low sun: the horizon goes from pale over gold and orange to rose by the height of the sun, stronger towards it than opposite. Once it has set, only a
    band above the land glows, where before everything stood in orange fog. The light on the ground turns warm earlier in the afternoon.
  - The End: a violet glow over the horizon with faint rays, and stars. Its light is a little weaker and more violet.
  - The Nether: the air glows in the colour of the biome's fog, more low down than overhead, and far lava and fire shine through it.
- **Checked.** Software drivers, 1280 by 720: the scenes "Sky, clouds and weather" and "The Nether and the End" on Vulkan, the first on OpenGL as well, the
  second with Sodium 0.9.4. The second ran on OpenGL as a trial with the same colours. Land at noon, 5th / 50th / 95th percentile: 160 / 172 / 183 before
  and after. Speed on lavapipe over ten views at sunset, in the Nether and the End, two runs each: 4.3 and 5.3 frames a second before, 5.0 and 5.1 after, less than
  runs differ by. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, a sunset in rain, Scoria's distant terrain with these colours, the flash in the End, dimensions of other mods.
- **Left open.** Late afternoon is still less warm on the ground than in Complementary.

## 2026-12-28: Pumice draws its own clouds, and rain, night and caves have the right colour
*Where: cloud session. Commit: this one, on `feat/pumice-clouds-and-rain-sky` (on `feat/pumice-soft-light-and-glow` f3e973c, 0.1.22).*

- **What and why.** The owner asked for every aspect of Pumice to be held against Complementary, and chose from the trial the parts that worked. Compared
  by picture only.
  - Clouds: the game's own were flat grey at every hour, as they are drawn with the game's shader. Pumice hides them and draws them in its deferred
    program after the same pattern, with rounded edges, lit by the sun, the sky or the moon. The last composite program lays them once more over water and
    glass seen from above, which are drawn after them.
  - `cloudTime` was always zero; it is now the drift of the game's clouds in blocks. New for packs: `reshaderClouds`, 1 while the game draws clouds.
    It is watched, not worked out (`GameClouds`), so it is right with *Clouds* off, in dimensions without clouds and with a mod that replaces them.
  - Rain by day had a night-blue sky; it is grey, darker in a thunderstorm. The clear night sky is dark blue rather than black.
  - In dark caves a blue haze with a hard edge lay over what was some way off: the fog had the colour of the sky where no sky is, and began with a step.
  - Short plants are darker towards the ground.
- **Checked.** Software drivers, 1280 by 720. On 0.1.18 with these changes, Vulkan: sky at eight times of day, rain and thunder, a cave with and without light,
  meadow and forest, Sodium 0.9.4, Better Clouds 1.15.2 (only that mod's clouds are seen). On top of 0.1.22: Vulkan and OpenGL, day from three heights and rain; *Clouds* off. Noon, on 0.1.18,
  5th / 50th / 95th percentile: land from above 160 / 172 / 183 before and after, forest floor 12 / 40 / 97 and 13 / 40 / 97, meadow with much grass
  107 / 126 / 147 and 87 / 124 / 147. The trial of the same clouds ran about 4 % slower than 0.1.18 on the ground and 18 % looking at the sky, on lavapipe.
  `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, clouds in motion, Scoria's distant terrain with these clouds, speed since the clouds are laid over water, packs that read `cloudTime`
  now that it is set.
- **Left open.** Sunset and the hour after it, the End and the Nether next to Complementary: the owner wants them worked on, as a trial first.

## 2026-12-28: The softer light and the shadows of distant terrain, together
*Where: cloud session. Commit: this one, the merge of `feat/shadows-of-distant-terrain` (b24f7bf) into `feat/pumice-soft-light-and-glow`.*

- **What and why.** 0.1.19 and 0.1.20 were made side by side; the owner's game needs both. Version `0.1.22` (0.1.21 is a number another branch took).
- **Checked.** Vulkan on software drivers: small room, hall, midnight and noon give the numbers of 0.1.20. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** The scene of the distant shadows with this merge, a real card, and all that the two entries below leave open.

## 2026-12-28: Pumice's lights are softer and warmer, with a glow
*Where: cloud session. Commit: this one, on `feat/pumice-soft-light-and-glow` (on `fix/pumice-steady-shadows` 3dbfa4a).*

- **What and why.** The owner found Pumice's light "hard/harsh compared to complementary", without the glow "that's also cast on the surrounding blocks", and
  light sources too bright and not warm. In his screenshots Complementary's block light is redder, and ceilings get far less of it than floors. Now block light
  is warmer, about a sixth weaker at its peak and levels off beside a light (`blockLightColor`); it fills floors more than ceilings (`blockShade`);
  coloured light fades out softly instead of ending at an edge on the walls. Light blocks have a glow of three sizes added together (`lib/glow.glsl`, idea
  of several blur levels from the MIT "shader-dev" guide the owner named, none of its code), partly haze, partly light on what is there. The owner found a first, weaker
  one too weak and picked this one from pictures. It fades by day in the open, since noon is to stay. Lava's bright veins shine more than its crust; it was one flat orange.
  He also asked for a bloom slider: *Bloom Strength*, off to 400 %, on the first page of the options and under *Image*, takes the place of *Bloom Level* 1 to 5
  (a saved *Bloom Level* is dropped).
  Version `0.1.20`; 0.1.19 is another branch and not in here.
- **Checked.** Software drivers, 1280 by 720, Complementary Reimagined r5.10.1 in ReShader for reference. Vulkan, 5th / 50th / 95th percentile of 255:

  | | 0.1.18 | 0.1.20 | Complementary |
  |---|---|---|---|
  | Small room, one torch | 15 / 39 / 80 | 12 / 33 / 69 | 22 / 47 / 79 |
  | The same, away from it | 2 / 28 / 90 | 2 / 24 / 71 | 6 / 36 / 104 |
  | Hall with one light of each kind | 8 / 31 / 86 | 10 / 31 / 116 | 16 / 36 / 94 |
  | Midnight, torch and lantern on grass | 11 / 40 / 65 | 11 / 40 / 64 | 12 / 36 / 66 |
  | Noon, the same place | 57 / 145 / 186 | 56 / 144 / 186 | 50 / 162 / 210 |

  Nether with lava, glowstone and a soul torch looked at. OpenGL: small room and hall, the same numbers as on Vulkan. *Bloom Strength* at 0, 100 and
  300 % in the hall, set in the pack's saved settings, and both option pages looked at. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, the speed, a moving camera, Sodium, the End, under water, profiles other than the default, a wide lava sea.

## 2026-12-28: Distant terrain casts shadows, and Pumice's reach farther
*Where: cloud session; speed on the owner's computer. Commit: this one, on `feat/shadows-of-distant-terrain` (on `fix/pumice-steady-shadows` 3dbfa4a).*

- **What and why.** The owner: shadows "pop in and it looks terrible", with Pumice and Complementary, at render distance 10 on a server. Land past the render
  distance cast nothing, and Pumice's shadow map ended at 128 blocks, within the game's own chunks. Scoria's distant terrain is now drawn into the shadow map
  (needs Scoria 0.1.18), its leaves and plants carry the pack's ids, and past the map it is dimmed by the shade Scoria worked out (`rs_distantShade`).
  Pumice: 192 blocks at 2048 by default and in Medium, 256 at 3072 in High; the map fades out from 45 % of the way instead of 86 %; past it the sides of leaves
  turned away from the sun are dark (`beyond` in `shadowLight`), or woods there were flat and bright. Version `0.1.19`.
- **Checked.** Software drivers, Pumice, the new scene of `VISUAL-TESTS.md`, render distance 6. Mean brightness of a wood 130 to 180 blocks away, of 255, against
  the game's own chunks there (render distance 11): 3000 88 before, 89 now, 87 the game's; 11000 65, 65, 65; 18000 19, 18, 18. Before the change to
  leaves it was 93, 87 and 22. No shadow appears at once in steps of 4 blocks forward. OpenGL gives the same picture. Complementary Reimagined r5.10.1 on
  Vulkan looks right. By an earlier trial: BSL, Pumice with Sodium 0.9.4 at render distance 10, and Pumice with Sodium on a dedicated server.
  On an RTX 5090 at 3840 by 2160, by that trial with Pumice's map still at 128 blocks: 502 and 518 frames a second in two places, 499 and 521
  without any of it; few runs, as other work was on the card. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** What the larger map costs on a real card. Motion on a real card. Rain (on software drivers the game's fog covers everything). MakeUp. The Low
  and High profiles. An older Scoria with this version: the calls are looked for and left out if missing, but that was not run.

## 2026-12-28: Pumice's shadows hold still and fall straight down at noon
*Where: cloud session. Commit: this one, on `fix/pumice-steady-shadows` (on `fix/glowing-wall-blocks` 7e74246).*

- **What and why.** The owner asked for shadows that are "static like complimentary", and chose from pictures: like Complementary, not a direction that never
  changes. Complementary's shadows do turn with the sun; they are straight down at noon, their edges do not shimmer and the shadows of leaves do not sway.
  Pumice turned the taps of its shadow lookup differently for every pixel of the screen, moved the casters with the wind, and tilted the sun by 30 degrees.
  Now `shadowLight` reads an even square of texels, whose answer depends on the place in the world alone; the shadow map has plants and leaves at
  rest; `sunPathRotation` is 0 by default. A sun overhead would light the ground 15 % more, so sun and moon are that much weaker (`pumiceLight`) and
  the shares that do not go by the angle that much larger: noon was to stay as it is. Version `0.1.18` (0.1.16 was never built).
- **Checked.** Before 7e74246 was merged in, software drivers, 1280 by 720, the new scene of `VISUAL-TESTS.md`, Complementary Reimagined r5.10.1 in ReShader for
  reference. Share of a piece of ground, seen again from place to place, whose brightness jumps by more than 15 % from one picture to the next:

  | | 0.1.14 | now | Complementary |
  |---|---|---|---|
  | Camera moves | 0.36 % | 0.04 % | 0.02 % |
  | Camera turns | 0.26 % | 0.03 % | 0.00 % |
  | Nothing moves (wind only) | 0.28 % | 0.00 % | 0.00 % |
  | 20 ticks pass | 0.60 % | 0.00 % | 0.00 % |

  Brightness, 5th / 50th / 95th percentile: noon by the river 30 / 129 / 185 before, 36 / 131 / 185 after, towards the birch 55 / 141 / 182 and
  53 / 141 / 182; the scene at midnight 22 / 95 / 107 and 22 / 97 / 108. OpenGL gives the numbers of Vulkan. *Shadow Softness* 2 with *Light
  Shafts* on looks right. Speed on lavapipe, two runs each: 3.4 frames a second before, 3.3 after, less than runs differ by.
  With 7e74246: a short run on Vulkan, and `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, Sodium, *Shadow Softness* 0, the End, a sun angle other than 0 with the weaker sun (the ground is then darker than
  before, by an eighth at 30 degrees), other loaders (`textureGather` is asked for as an extension there), indoors next to Complementary.

## 2026-12-28: Single block faces no longer glow like a lamp
*Where: cloud session. Commit: this one, on `fix/glowing-wall-blocks` (on `fix/pumice-darker-indoors` 8221452).*

- **What and why.** Left open by the entry below, and the owner asked for the fix. Without Sodium, `BufferBuilderMixin` fills in what packs want to know
  of a quad once its fourth vertex is done, which the game's mesh builder only says when the next vertex begins. By then the mesher has gone on, so
  the last face of every block carried the id, the light and the centre of the block meshed after it: the last wall block before a torch in the same row
  glowed like the torch. The builder now notes the block when a quad begins. Version `0.1.17` (0.1.16 is another branch).
- **Checked.** Software drivers. The cobblestone in the room with one torch and the faces in the wide room glow before, and none does after: Pumice on Vulkan and
  OpenGL, Complementary Reimagined r5.10.1 on Vulkan, Pumice with Sodium 0.9.3. Noon by the river, after only: grass, leaves and water look right.
  `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card. Whether Sodium was ever affected: it hands over whole quads, so it should not have been, but it was not run before the change.
  Other blocks whose last face was wrong, such as one next to leaves or grass that swayed with them.

## 2026-12-28: Pumice's indoor shadows are darker and torch light is shorter
*Where: cloud session. Commit: this one, on `fix/pumice-darker-indoors` (on `main` c662705).*

- **What and why.** The owner, with 0.1.14: "the shadows indoors and in caves are not dark enough and light is cast too far", and he asked for a comparison
  with Complementary in a small room with many kinds of blocks, stairs and one torch. Two things were too bright there: everything within some six blocks of the
  torch, and daylight that comes in through a doorway. Block light falls off with the sixth power of its level now, with a lower peak (`blockLightColor`), and
  sky light below a level of about 13 falls off faster than the square (`skyAccess`). Version `0.1.15`.
- **Checked.** Software drivers, Vulkan, 1280 by 720, the new room of `VISUAL-TESTS.md`, Complementary Reimagined r5.10.1 in ReShader for reference.
  Brightness, 5th / 50th / 95th percentile of 255:

  | | 0.1.14 | 0.1.15 | Complementary |
  |---|---|---|---|
  | Night, one torch, whole room | 10 / 45 / 96 | 6 / 34 / 79 | 13 / 41 / 80 |
  | Night, one torch, away from it | 1 / 18 / 90 | 1 / 12 / 75 | 4 / 23 / 79 |
  | Day, doorway and torch, whole room | 17 / 52 / 96 | 11 / 38 / 80 | 14 / 41 / 81 |
  | Day, doorway only, towards the wall | 3 / 16 / 46 | 2 / 9 / 35 | 4 / 11 / 34 |

  Wide room with five torches: middle 23 to 16. Noon outside from two places, one looking at a tree and its shade: the same numbers before and after.
  Unlit stone the same; rainy night by a torch, 95th percentile 48 to 44. OpenGL: two views of the room, the same numbers as on Vulkan.
  With `SSAO` on the numbers hardly change, so it stays off. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card, Sodium, the Nether and the End with this change, a natural cave.
- **Left open.** In both packs single wall faces glow as if they were a lamp, in the same places at every start: one in this room, some in the wide one. Not
  from this change; it was there with 0.1.5 too. Cause not known.

## 2026-12-28: 0.1.14 is on `main`
*Where: cloud session. Commit: this one, the merge of `fix/pumice-darker-caves`.*

- **What and why.** The owner asked for the merge. It brings versions 0.1.10 to 0.1.14, eight branches, each on top of the one before. Only
  this file and `HANDOVER.md` were in conflict. No release was made; the last one is 0.1.5.
- **Checked.** Apart from these two documents, the merge is the same as `f6ec661`, on which `./gradlew build` had passed (81 tests, 1 skipped,
  0 failed), so it was not run again.
- **Not checked.** 0.1.14 on a real card.

## 2026-12-28: Pumice's caves, dark spots, nights and lit hands are darker
*Where: cloud session. Commit: this one, on `fix/pumice-darker-caves` (on `fix/pumice-steady-reflections` fccb9b3).*

- **What and why.** The owner and a friend found Pumice too bright next to Complementary: "daytime brightness is fine as is - it's just dark spots and
  torch-lit caves aren't dark enough". Block light carried too far, so its curve falls off faster (`blockLightColor`); the light left where none reaches
  is half of what it was (`minimumLight`); the night sky gives three quarters of its light (`shaders.properties`); hands take 0.4 of
  the light of blocks and of the night sky (`HAND_LIGHT`), but all of it by day under the open sky. Version `0.1.14`.
- **Checked.** Software drivers, 1280 by 720, with the Punchy mod's arms, Complementary Reimagined r5.10.1 for reference, all in ReShader. Vulkan, brightness of
  the picture left of the hand, 5th / 50th / 95th percentile of 255, and the red of the arm:

  | | 0.1.13 | 0.1.14 | Complementary |
  |---|---|---|---|
  | Noon | 40 / 128 / 189, arm 139 | 39 / 128 / 189, arm 140 | 38 / 141 / 209, arm 115 |
  | Stone room, no light | 4 / 8 / 13, arm 11 | 2 / 5 / 7, arm 7 | 4 / 8 / 12, arm 8 |
  | Stone room, five torches | 15 / 46 / 102, arm 24 | 9 / 31 / 90, arm 10 | 8 / 32 / 90, arm 11 |
  | Rainy night, by a torch | 28 / 38 / 61, arm 119 | 26 / 36 / 51, arm 74 | 16 / 35 / 48, arm 67 |

  OpenGL, before and after: torch room middle 61 to 45, arm by a torch 122 to 74; clear night middle 36 to 32; Nether middle 13 to 12.
  `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card; Sodium; Scoria's distant terrain at night; the End; dusk and dawn; the scenes 1 and 2 of `VISUAL-TESTS.md` (the new scene there was
  used instead). `MIN_LIGHT` and `EXPOSURE` other than the default.
- **Left open.** Unlit stone is now a little darker than in Complementary; Cave Brightness 2.0 gives the old level.

## 2026-12-28: Pumice's water reflections hold still while the camera turns
*Where: cloud session. Commit: this one, on `fix/pumice-steady-reflections` (on `fix/pumice-missing-light-blocks` 2198c06).*

- **What and why.** The owner, with 0.1.11: reflections "wobble" or "wig out" a little depending on where the camera points. His screenshots show
  ringed blobs and patches cut off along straight lines in the mirror image. Two causes, both in the water of 0.1.11:
  - The water's normal was stored in view space in two 8-bit values. Their rounding was of the size of the ripples and changed with every
    turn of the camera. Water now stores it in world space, with the finest steps around straight up (`encodeWaterNormal` in `lib/common.glsl`).
  - The search for what is mirrored took long, randomly shifted steps and accepted things the ray had only passed behind. Now: 32 shorter steps, no
    random shift, and a hit counts only if the ray ends close to the surface found; otherwise it goes on.
  Version `0.1.13` (0.1.12 is the branch below).
- **Checked.** The storage, calculated with ripples of the usual size, camera turned by 40 degrees in half degrees: the old way was off by 0.25 degrees on
  average, 0.66 at most, and a normal jumped by up to 1.3 degrees from one half degree to the next; the new one is off by 0.04 on average, 0.14 at most,
  and does not depend on the camera. Software drivers, 1280 by 720, lake and swamp from low over the water at three directions each, before and after on
  Vulkan: speckle, torn-off patches and the doubled edge above mirrored leaves are gone, edges are smooth. Lake on OpenGL, lake at night and
  a sea with Scoria 0.1.10. Speed at the lake, one run each: 2.0 to 2.4 frames a second before, 2.4 to 3.5 after; too noisy to say more than
  that it is not clearly slower. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** A real card; a camera in motion (all were stills at different directions); Sodium; rain and under water with this change.
- **Left open.** What is off screen still cannot be mirrored: mirror images fade out towards the screen's edges as the camera turns.

## 2026-12-28: Pumice knows more blocks as lights
*Where: cloud session. Commit: this one, on `fix/pumice-missing-light-blocks` (on `fix/dull-copper-bulbs-and-jigsaws`).*

- **What and why.** Found by reading `block.properties`: only the plain copper lantern was in it, and candles, candle cakes, the Nether portal and the lava
  cauldron were missing. They were dull, and with a coloured light near by the room around them took its colour. Candles have an id of their own (10018):
  only the flame glows. Version `0.1.12`, with the three fixes below.
- **Checked.** Vulkan, software drivers, the new scene of `VISUAL-TESTS.md`, before and after. `./gradlew build`: 81 tests, 1 skipped, 0 failed.
- **Not checked.** OpenGL, a real card, `EMISSIVE_STRENGTH` other than the default. Of the wax colours only white, yellow and red were looked at.
- **Left open.** The wax of a yellow candle glows with its flame, being yellow too. The green light of copper lanterns lies in patches with an edge, as it did before: the grid takes the colour from what is seen of the lantern, and
  its frame is orange.

## 2026-12-28: Lit copper bulbs and jigsaws glow in Complementary
*Where: cloud session. Commit: this one, on `fix/dull-copper-bulbs-and-jigsaws` (on `fix/depth-of-field-blurs-everything`).*

- **What and why.** Found by reading the code: `atlasSize` was never filled, and packs that find a texel's place in its block by it got nothing. It is the
  size of the atlas of blocks now, for every program.
- **Checked.** Vulkan, software drivers, Complementary Reimagined r5.10.1 at noon: jigsaws and copper bulbs, dull before, glow.
- **Not checked.** Entities, whose textures are of another size, for which the pack format gives that size; OpenGL; a real card; other packs.

## 2026-12-28: Depth of field focuses on what is looked at
*Where: cloud session. Commit: this one, on `fix/depth-of-field-blurs-everything` (on `fix/end-flash-darkens-bsl`).*

- **What and why.** Found by reading the code: `centerDepthSmooth` was never filled, so packs focused on the camera itself and blurred all. One pixel
  of depthtex1 is now read back without waiting (`CenterDepth`), a frame or a few late, and smoothed by the pack's `centerDepthHalflife` (1 tick where it has
  none). Only for packs that use it.
- **Checked.** Software drivers: BSL on Vulkan and OpenGL, MakeUp on Vulkan, the new scene of `VISUAL-TESTS.md`. Before, all was blurred; now what is in
  the middle is sharp and the rest is not.
- **Not checked.** A real card, frame rate, water or glass in the middle (what is behind it is focused on).

## 2026-12-28: BSL no longer goes dark during a flash in the End
*Where: cloud session. Commit: this one, on `fix/end-flash-darkens-bsl` (on `feat/pumice-clear-water` c6ed479).*

- **What and why.** Found by reading the code: `endFlashPosition` was offered to packs and never filled. BSL normalizes it, and a direction of no
  length made its light shafts not a number. It is now where the game draws the flash, in view space like the sun (`FrameUniforms.endFlashPosition`).
- **Checked.** Vulkan, software drivers, BSL, the End, 14 shots over one flash. Mean brightness of 255: from 37 down to 19 during the flash before, 35.6 to 36.9 now.
  Two new unit tests for the direction.
- **Not checked.** Whether light of a pack's own falls from the right side during a flash; other packs in the End; OpenGL; a real card.

## 2026-12-28: Pumice's water looks much more like Complementary's
*Where: cloud session. Commit: this one, on `feat/pumice-clear-water` (on `feat/pumice-fog-at-the-edge` 5dca1f9).*

- **What and why.** The owner: "the water in pumice is awful", make it much closer to Complementary's. Side by side, Pumice's was a flat strong blue with
  big swells, mirrored only the sky, and was solid blue from inside. Complementary was only looked at, as a picture; none of its code was read.
  - The world is mirrored by default (`WATER_SSR`, also in the Medium profile), with the hit narrowed down, and more strongly at middling angles.
  - Ripples are nearly flat and made of noise. The light streaks of the water texture show on the surface and catch the sun.
  - What lies below loses its red first, by the depth and the biome's water colour. Blending cannot do that by itself, so the deferred
    program leaves a copy of the solid scene in `colortex6`. (`colortex2` was tried first: geometry programs cannot read 0 to 3, and got the block atlas.)
  - A thin pale line where something stands in the water: new option `WATER_FOAM`.
  - Under water the fog is thinner, grey-blue, darker towards the bottom, and the shore is seen through the surface.
- **Checked.** Software drivers, 1280 by 720, the new lake scene of `VISUAL-TESTS.md`, before, after and Complementary r5.10.1: noon, from above, low sun,
  night, rain, under water. The same lake on OpenGL. A sea with Scoria 0.1.9 (no line between near and distant water) and a swamp, without Sodium and with
  0.9.4. Water in the End, the Nether opens. Without `WATER_SSR`, `BLOOM` and `COLORED_LIGHT`. `./gradlew build`: 79 tests, 1 skipped, 0 failed. The built version ran once with
  Scoria 0.1.10. Speed on Vulkan, one run each: 4.9 and 4.6 frames a second before and after at the lake, 4.1 and 3.9 looking away from it; within the noise.
- **Not checked.** A real card, look and speed; the water of Streams Reflowing with this Pumice; brightness percentiles; other loaders.
- **Left open.** Complementary's orange light at a low sun, its rain sky and its shafts of light under water: those are Pumice's sky and light, not its water.
  Mirror images have slightly ragged edges, and what is off screen is not mirrored. Shallow water at night is brighter than Complementary's, as is the land.

## 2026-12-28: The fog and the water of today in one build
*Where: cloud session. Commit: this one, on `feat/pumice-fog-at-the-edge`: merge of `fix/modded-water-under-packs`.*

- **What and why.** 0.1.7 (fog) and 0.1.8 (water) were made side by side from `main`; the owner's test instances take one jar, which must not lose
  either. Only documents and the version number were in conflict. Version `0.1.10`.
- **Checked.** `./gradlew build`, and one run on software drivers, Vulkan, with Scoria 0.1.10: noon and night rain look as with 0.1.7.
- **Not checked.** Streams Reflowing and the change of packs were not run again with the two together. A real card.

## 2026-12-28: Pumice's fog hides where the terrain ends, and is thick in rain
*Where: cloud session. Commit: this one, on `feat/pumice-fog-at-the-edge` (from `main`).*

- **What and why.** The owner asked for fog at the end of the render distance, the end set by Scoria or, without it, by the game, looking as
  it does with Complementary; and, on seeing a first try, for thicker fog on rainy nights. Before, only the last fifth of the way faded, in a colour paler
  than the sky behind it, so a rim was seen; at night fog was black. With Scoria, Pumice knew only how far terrain goes in the farthest
  direction, and the nearer sides ended in a hard edge. Now haze gathers with the third power of the way, is full at the end, and
  takes the colour of the sky right behind. `ScoriaCompat.reachAround` asks Scoria for the end in 64 directions and hands them to packs as
  `reshaderTerrainEnd0..3`. In rain there is fog for every block of the way (0.06 at night, 0.008 by day), the sky is veiled, and a faint glow is
  left at the horizon at night. Complementary was only looked at, as a picture; none of its code was read.
- **Found on the way.** The game's clouds never go through `gbuffers_clouds`. They are put into the fog of rain in `tonemap.glsl`.
- **Checked.** Software drivers, Complementary Reimagined r5.10.1 beside it. Vulkan: noon, night and rain without Scoria; noon, night and rain with
  Scoria 0.1.9; the End and the Nether draw. OpenGL with Scoria: the same looks as on Vulkan. Scoria 0.1.7: runs, the hard edge stays. Rainy night, sky at the horizon
  (red, green, blue of 255): 1 1 4 before, 28 34 45 now, 33 40 51 in Complementary. Noon near the player: the same to within 1.
  `./gradlew build`: 78 tests, 1 skipped, 0 failed. Version `0.1.7`, for test builds.
- **Not checked.** A real card, frame rate, Sodium, Scoria switched off in its settings, snow, thunder.
- **Left open.** By day in rain Complementary's fog is thicker; the owner chose to leave it.

## 2026-12-28: 0.1.8 is on `main`
*Where: cloud session. Commit: this one, the merge of `fix/modded-water-under-packs`.*

- **What and why.** The owner asked for the merge. No release was made; the last one is 0.1.5.
- **Checked.** `./gradlew build` on the merge passes, and the jar is the same as the test build 0.1.8.
- **Not checked.** 0.1.8 on a real card.

## 2026-12-28: Release 0.1.5
*Where: cloud session, published from the owner's computer. Commit: this one, on `main`.*

- **What and why.** The owner asked for a pre-release of the newest build. It is the test build 0.1.5 as it was handed out, under the
  same number; only documents changed since. Notes: `docs/releases/v0.1.5.md`. `README.md` and `docs/INSTALL.md` say beta in place of alpha.
- **Checked.** `./gradlew build` on this commit: 78 tests, 1 skipped, 0 failed; the jar is the same, byte for byte, as the test build
  (sha256 `425d073f…`). In each instance pack only the ReShader jar and the version strings differ from alpha.7's.
- **Not checked.** The two instance packs were made from those of alpha.7 and not imported into a launcher. The Visually Cinematic one has
  not been started with this version.
- **Left open.** Steps 6 and 7 of `RELEASING.md` were skipped: the branch only carries files to whoever publishes, and they went to
  the owner's computer directly.

## 2026-12-28: Water in the distance and of other mods looks like the pack's water
*Where: cloud session. Commit: this one, on `fix/modded-water-under-packs` (on `main` 96e1175).*

- **What and why.** The owner's screenshots (Complementary, Scoria 0.1.7, render distance 10) showed flat blue patches in the water near the
  player, and a hard line in the sea at the render distance. Three causes:
  - Streams Reflowing has a water block of its own, which no pack lists. Water and lava a pack does not name now get the id of the game's
    (`BlockIds.fluid`).
  - `ScoriaAdapter` told packs less about distant water than chunk meshes tell them about near water: the tangent's handedness was the other
    way round, which turned the waves, and the place in the atlas, the kind of block and the offset to its middle were made up. They now match.
  - Block ids are part of the chunk meshes, and switching from one pack straight to another kept the meshes. Water near the player then kept
    the last pack's id until its chunk was built again. `setPack` now has the meshes built again when ids or `oldLighting` differ
    (`TerrainFormat.requestRebuild`); loading the same pack again does not.
- **Checked.** Software drivers, Scoria 0.1.8, a flat sea with an island above it (now in `VISUAL-TESTS.md`), render distance 4. Streams' water
  with Complementary, Vulkan with Sodium and OpenGL without: like the game's water. The line with Complementary: gone on both. Complementary
  to BSL in one run, Vulkan with Sodium and OpenGL without: BSL's water near the player was flat bright blue before, and now looks as it does when the
  game starts with BSL. BSL and Pumice at render distances 4 and 10, Vulkan without Sodium: no line in the surface. `./gradlew build` passes.
  Version `0.1.8`; 0.1.6 and 0.1.7 are set aside for other work.
- **Not checked.** A real card; MakeUp's water; the time a pack switch takes with a large render distance.
- **Left open.** Distant terrain casts no shadows, so with shadows on the sea bed is brighter beyond the render distance; with Pumice at render distance 4
  it shows as a paler area up to the end of the shadow map. The darkness under an island has a soft edge near the player and a hard one in the distance.

## 2026-12-28: The fixes of today are on `main`
*Where: cloud session. Commit: this one, on `main`. Documents only.*

- **What and why.** The owner asked for the merge and for a pre-release. `main` went forward from `12bdb7d` to `20bc53f`, without a merge
  commit: versions 0.1.1 to 0.1.5, seven branches, the last of them `fix/makeup-fog-on-distant-terrain`. The pre-release is made separately.
- **Checked.** That `main` had nothing the branch lacked. `./gradlew build` had passed on `20bc53f`; only documents changed since, so it
  was not run again.
- **Not checked.** 0.1.5 on a real card.

## 2026-12-28: MakeUp's fog no longer hides Scoria's distant terrain on some starts
*Where: cloud session. Commit: this one, on `fix/makeup-fog-on-distant-terrain` (on top of `fix/moving-blocks-too-bright`).*

- **What and why.** The fault left open under "Packs other than Pumice light Scoria's distant terrain". ReShader draws the shadow map and
  runs the pack's `prepare` programs at the return of `prepareTranslucents`, and Scoria draws distant terrain from the same place. Two
  injectors with the same order may stand either way round, and that differs from one start of the game to the next. On a bad start
  distant terrain was drawn first, so with last frame's shadow map, and what `prepare` did came on top of it. ReShader's injector now has the
  order 500 and is always first (`LevelRendererMixin`).
- **Checked.** MakeUp UltraFast 9.6b, Scoria `0.1.0-beta.2`, render distance 4, software drivers. Before: terrain in the fog on 10 of 22
  starts on Vulkan. The shaders and uniforms were the same in good and bad starts; in the one bad start whose passes were logged,
  distant terrain came before the shadow map, in the three good ones after it. After: 4 starts, all good, shadow map first in each: 3 on
  Vulkan, one of them with Scoria 0.1.6, and 1 on OpenGL. `./gradlew build` passes. Version `0.1.5`, for test builds.
- **Not checked.** A real card; other packs before and after, whose distant terrain had the last frame's shadows on such starts.

## 2026-12-28: Swinging doors and other moving blocks are no longer too bright
*Where: cloud session. Commit: this one, on `fix/moving-blocks-too-bright` (on top of `fix/crash-after-panorama-capture`).*

- **What and why.** In the owner's screenshots a dark oak door turned bright orange while it swung (mod Fancy World Animations,
  Complementary) and was dark again once it stood still. Blocks drawn outside chunk meshes come in the game's block format, which has no
  normal, so ReShader told the pack that every face looks straight up, and a wall was lit like a floor. Such meshes now carry their normals
  in the lowest bits of the vertex positions (`HiddenNormals`, written in `BufferBuilderMixin` when a mesh is complete, read in
  `HostAdapter`). The format is not extended, because other mods build and draw these meshes with their own code. Without a pack
  nothing is written.
- **Checked.** Software drivers, Complementary, Fancy World Animations 1.3.12 with its doors slowed down, Sodium 0.9.3, Scoria 0.1.3,
  LambDynamicLights 4.13.1. Vulkan, a double door with a lantern behind it at night: before, the swinging leaf is bright orange
  beside the dark one; after, both look alike through the whole swing, at night and by day. OpenGL after the change: the same. A block of
  falling sand (OpenGL) has a lit top and darker sides. Two new tests; `./gradlew build` passes. Version `0.1.4`, for test builds.
- **Not checked.** A real card, blocks pushed by pistons, packs other than Complementary, speed. The falling sand was not looked at before
  the change.
- **Left open.** Moving blocks still have no block id, tangent or sprite centre, so a pack's glow, waving or bump maps do not follow them.

## 2026-12-28: No crash on leaving a world with Immersive Panoramas
*Where: cloud session. Commit: this one, on `fix/crash-after-panorama-capture` (on top of `fix/pumice-light-colour-flicker`).*

- **What and why.** The owner's modpack crashed three times in a day, each time on leaving a world: "RenderPass render area ... is out of
  bounds for texture of 1536x1536", from the title screen's panorama. The mod Immersive Panoramas draws the world six more times then, at
  another size and without the hands. ReShader ended its frame only at the hands, so the title screen was still drawn into the pack's
  buffers. The frame now also ends when `renderLevel` does (`GameRendererMixin`). The mod's picture has the pack's last passes in it too.
- **Checked.** Immersive Panoramas 1.2, Complementary, Scoria 0.1.3, Vulkan, software driver: the same crash without the change, none
  with it, and the title screen shows the shaded world. `./gradlew build` passes. New harness switch `-Prs.dev.leave=true` leaves the world
  after the last view and takes a picture of the title screen. Version `0.1.3`, for test builds.
- **Not checked.** A real card, OpenGL, leaving a server. The mod's code was not read; that it skips the hands follows from the crash and
  from the change curing it.

## 2026-12-28: Torch and lantern light in Pumice keeps its colour while the player moves
*Where: cloud session. Commit: this one, on `fix/pumice-light-colour-flicker` (on top of `fix/better-clouds-under-packs`).*

- **What and why.** The owner reported light changing colour "like a disco" while moving. In screenshots of the same wall, taken seconds
  apart, red over blue went from 1.00 to 1.24. The cause is Pumice's coloured light (`program/light.glsl`, since 2026-12-16): it took the
  colour of a light from whichever of its texels were seen that frame. The hottest texels of a torch are white, white counted as "not a
  warm light", and a mix of white and orange, squared, came out red. Each step showed other texels, and the new colour then spread.
  - Lights that are warm by their kind (torch, lantern, glowstone, fire, lava, furnace, campfire and so on) have a block id of
    their own (10019; fire is now 10012) and the material `MAT_WARM`. They put one fixed warm colour into the grid.
  - All other lights are still measured. A coloured texel counts for more than a pale one, and a known light comes to a new
    colour bit by bit.
- **Checked.** The mod without Scoria or other mods, software driver, Vulkan, 960 by 540: a stone room with torches and lanterns, 26 camera
  positions one after another. Before: red, blue and green patches on up to 48 % of the lit picture. After: none on two paths, and none
  on one path with Sodium 0.9.4. The Pumice of `5f80f23` does it too, so the speed pass is not the cause. Scene 2 of `VISUAL-TESTS.md`: soul,
  redstone, copper and sea lantern light colour their rooms as before. `./gradlew build`: 76 tests, 1 skipped, 0 failed. Version `0.1.2`.
- **Not checked.** A real card, OpenGL, the owner's modpack, the Nether, speed. Brightness percentiles were not taken.
- **Left open.** A soul torch far away can still turn pale or warm for a moment, before and after this change. A resource pack that gives
  common torches another colour gets warm light from them all the same.

## 2026-12-28: Better Clouds' clouds are drawn after the pack's light
*Where: cloud session. Commit: this one, on `fix/better-clouds-under-packs` (on top of `fix/sky-below-the-horizon`).*

- **What and why.** With the mod Better Clouds the owner saw blocks of dark grey behind the clouds with Pumice, and every block of a cloud
  outlined with Complementary. That mod lays its finished clouds over the picture at the end of the solid geometry, depth included. The
  pack's deferred programs ran after that and took them for solid ground. ReShader now splits the main pass at that same place, ahead of
  what other mods add there (`LevelRendererSplitMixin`, priority 500), so whatever they add counts as see-through.
- **Checked.** What the mod does was watched from ReShader's side, through the passes and pipelines it asks for; its code was not read.
  Better Clouds 1.15.2, software drivers, Vulkan and OpenGL: clouds blend softly with Pumice, Complementary and BSL, by day and at
  sunset, with Sodium 0.9.3 as well; with shaders off they look as ever. `./gradlew build` passes. Version is now `0.1.1`, for test builds.
- **Not checked.** A real card; water in front of clouds; other mods that draw at the end of the solid geometry.
- **Left open.** A pack that says `clouds=off` (Complementary with its own cloud styles) hides the game's clouds but not those of Better
  Clouds, so both are seen.

## 2026-12-28: No strip of the wrong colour at the horizon
*Where: cloud session. Commit: this one, on `fix/sky-below-the-horizon` (on top of `fix/distant-terrain-in-other-packs`).*

- **What and why.** In the owner's screenshots a pale strip lay between Complementary's sky and the sea, worst at sunset. The game draws
  its sky as a disc that ends a little above the horizon; below it shows the colour the picture was cleared to. The pack's sky program never
  ran there. While a pack is on, `SkyRendererMixin` now closes the sky from the rim of that disc downwards with a cone in the colour of
  the fog, through the same pipeline and so the same program. Without a pack nothing changes.
- **Checked.** The strip was there without Scoria as well. Before and after at sunset (`time set 12500`) and by day, Vulkan and OpenGL,
  software drivers: gone with Complementary; BSL, MakeUp and Pumice show no edge in the sky.
- **Not checked.** A real card, view from below the horizon height (the game's dark disc), rain, blindness.

## 2026-12-28: Packs other than Pumice light Scoria's distant terrain
*Where: cloud session. Commit: this one, on `fix/distant-terrain-in-other-packs`.*

- **What and why.** The owner saw a clear circle around the player inside which Complementary lit the world, and none of its light
  beyond. The log of his game said why: `'Sampler0' : redefinition`, and distant terrain fell back to its own shaders. `ScoriaAdapter`
  declared the block texture in the vertex stage, and so did the translator wherever the pack's vertex program reads that texture
  itself. Now only the translator declares it, asked by the adapter (`VertexAdapter.readsAlbedo`).
- **Checked.** Reproduced first, on Vulkan and OpenGL, with Complementary Reimagined r5.10.1. After the change, software drivers, Scoria
  `827b706`, render distance 4: Complementary and BSL 10.1.10 light distant land and water like the near ones, by day and at sunset, with
  and without Sodium 0.9.3; Pumice looks as before. No compile error in any run.
- **Not checked.** A real card, the Nether and the End, a server.
- **Left open.** MakeUp UltraFast 9.6b: on some starts of the game its fog covers distant terrain fully from the render distance on, on
  others it does not, same world and place, both backends. Its colour buffers hold the right terrain colour in a good run; no bad run
  was caught in that view. Not the value of `mc_chunkFade`: with 1 in place of -1 it still happened.

## 2026-12-28: The branches of 23 December are on `main`
*Where: cloud session. Commit: this one, on `main`. Documents only.*

- **What and why.** The owner asked for the merge. `main` went forward from `7675adc` to `1ef9a86`, the tip of
  `perf/shadow-map`, without a merge commit: OpenGL support, Scoria's distant terrain lit by packs, the passes on Pumice and on the
  shadow map. `HANDOVER.md` no longer calls them branches. No release was made.
- **Checked.** That `main` had nothing the branch lacked. `./gradlew build` had passed on `e7c6cbd` (76 tests, 1 skipped, 0 failed); only
  documents changed since, so it was not run again.
- **Not checked.** The owner has not yet said how it looks in play. What else is untested is in `HANDOVER.md`.

## 2026-12-23: Speed on a real graphics card, on Vulkan and OpenGL
*Where: owner's computer (hidden runs) and cloud session. Commit: this one, on `perf/shadow-map`. Documents only.*

- **What and why.** The passes on Pumice and the shadow map had only been timed on software drivers.
- **Checked.** RTX 5090, 3840 by 2160, render distance 8, no Sodium, headless gamescope, nothing else on the card. `5f80f23`
  (before the passes) against `e7c6cbd`, two runs a side, 16 runs, no error or warning of ReShader or Scoria. Mean frames a second:

  | | View | Vulkan | OpenGL |
  |---|---|---|---|
  | ReShader alone | ground | 1482 to 1623 (+10 %) | 1344 to 1374 (+2 %) |
  | | high up | 2193 to 2245 (+2 %) | 1579 to 1572 (0 %) |
  | | valley | 1056 to 1165 (+10 %) | 966 to 1056 (+9 %) |
  | | valley, shaders off | 3284 to 3286 | 2553 to 2616 |
  | With Scoria | ground | 849 to 917 (+8 %) | 596 to 640 (+7 %) |
  | | high up | 577 to 617 (+7 %) | 458 to 485 (+6 %) |
  | | valley | 499 to 547 (+10 %) | 417 to 448 (+7 %) |
  | | valley, shaders off | 1156 to 1156 | 784 to 789 |

  With shaders off nothing had changed, and it moved by up to 2.5 %: less than about 3 % is noise. Old and new
  pictures look the same at normal size; one shadow edge on Vulkan lies a pixel or two elsewhere.
- **Found.** After shaders were switched off in a world, the nearest of Scoria's distant terrain stayed too bright on its sides. It takes
  the shade of a side from `ClientLevel.cardinalLighting`, which `ClientLevelMixin` answers without shade while a pack is on,
  and it is not built again on a switch. Put right in Scoria (`0a6341c` on its `feat/shader-pack-hook`); nothing changed here. In the
  cloud, on both backends, distant terrain after a switch now looks as it does when no pack was ever on.
- **Not checked.** Sodium, AMD or Intel, other sizes and render distances, a moving camera, other packs.

## 2026-12-23: Caves stay out of the shadow map
*Where: cloud session. Commit: this one, on `perf/shadow-map` (on top of `perf/pumice`).*

- **What and why.** More optimisation asked for by the owner. At a small window size, shadows were nearly half of a
  frame here, and much of what went into the shadow map was caves. The sun does not reach them, and Pumice gives no
  sunlight to a place without sky light anyway. While a section is meshed, `TerrainContext.seesSky` notes whether any corner
  of its quads has sky light, or water touches it (the bed of deep water is dark, and yet it is what keeps the sun
  from caves below). Sections without either are left out of the shadow map, for the game's own terrain and for Sodium's.
  They stay in the list of sections to keep up to date, so one that is dug open is drawn again. Only a pack that
  says `reshader.shadowSunlessTerrain=false` gets this, only in a dimension with sky light, and not a pack that records the
  blocks around the player. Pumice's `shadow.glsl` no longer reads the texture for solid blocks.
- **Checked.** `./gradlew build`: 76 tests, 1 skipped, 0 failed; two are new (what counts as sky light). In the game, software drivers, render distance 4.
  - With against without the caves (`-Prs.shadow.sunless=true`), OpenGL without Sodium and Vulkan with Sodium 0.9.2: a hill, a cave, a shaft
    dug from it to the sky, a room under 20 blocks of water. Sections in the shadow map there: 69 to 54, 104 to 58, 19 to 15, 59 to
    38 without Sodium; 48 to 48, 54 to 17, 89 to 45, 154 to 72 with it. No difference by eye; in the shaft 0.00 % of pixels differ by more than 16 of 255.
  - This and `perf/pumice` together against the pack and mod of `5f80f23`, shaders on. Vulkan: scene 1 of `VISUAL-TESTS.md`, also at
    dusk and in rain, light through stained glass, Nether, End. OpenGL 4.5: the torch room and the room of mixed lights of scene 2, dusk over water,
    under water. No difference by eye once the coloured light had settled; clouds, waves, particles and where grass had turned to
    dirt differ from run to run. Brightness percentiles were not taken.
  - Speed, 1280 by 720, two runs a side, against `perf/pumice`, mean frames a second in three views (hill, river, cave): Vulkan 7.6 to 8.5, 9.3
    to 10.0, 5.9 to 7.0; OpenGL 8.4 to 9.1, 9.8 to 10.2, 6.0 to 7.4. The game got faster from run to run, by up to a sixth.
  - ReShader's own work on the render thread was recorded (Java Flight Recorder, OpenGL): spread over many small steps, none worth a change.
- **Not checked.** A real graphics card. Vulkan without Sodium in the shaft and under water. Shafts of light (`VOLUMETRIC_LIGHT`, off by default) in a
  cave more than 15 blocks under an overhang, where the sun could now come in from a side it should not.
  In the Vulkan run with Sodium the software driver stood still once for 23 seconds, with two games running at once; not seen again, not looked into.

## 2026-12-23: Pumice does less work for the same picture
*Where: cloud session. Commit: this one, on `perf/pumice` (on top of `feat/scoria-terrain`).*

- **What and why.** The owner asked for passes of optimisation on Pumice, on Vulkan and OpenGL.
  - The colours of sun, moon, sky, fog and dusk are the same for a whole frame. They are now worked out once, as
    custom uniforms in `shaders.properties` (`pumice*`), and no longer for every pixel in `lib/sky.glsl`.
  - `program/gbuffers.glsl` looks up the shadow only where the sun or moon can shine: not on sides turned away, not
    without sky light, not while neither is up. Fog colour is worked out only where there is fog.
  - Solid blocks no longer have a `discard` in their program, so a graphics card may drop hidden pixels unshaded.
  - The shadow's taps are turned by a constant matrix, no sine and cosine for each; the second pair of matrix
    products for the shadow position is one of 3 by 3.
  - The last composite program writes the finished image to `colortex3` (`RGB10_A2`, half the size of `colortex0`),
    and `final` reads it there.
- **Checked.** `./gradlew build`: 74 tests, 1 skipped, 0 failed. In the game, old pack against new, software
  drivers, 1280 by 720, render distance 4, Vulkan: far terrain at noon, dusk and night and in rain, no difference by eye.
  (Corrected the same day: this entry first listed the scenes of `VISUAL-TESTS.md`, water, Nether and End as well.
  Those pictures were taken with shaders off, since the view `off` lasts until `on`. They were taken again with
  shaders on for the entry on the shadow map, on the branch `perf/shadow-map`, which holds this change too.)
  With Scoria, four views by day and dusk on Vulkan and OpenGL: land and water lit as before, no program failed.
  Speed, 1920 by 1080, no Scoria, two runs a side, mean frames a second of two settled shots in each of two views, old to new: Vulkan
  4.8 to 5.2 and 5.4 to 5.7, OpenGL 4.7 to 5.0 and 5.4 to 6.3. Single runs differ by up to a sixth.
- **Not checked.** A real graphics card, where the shares will be others. The new pack with Sodium.

## 2026-12-23: Packs light the distant terrain of Scoria
*Where: cloud session. Commit: this one, on `feat/scoria-terrain` (on top of `feat/opengl-support`).*

- **What and why.** The owner asked for Scoria and ReShader to work together. Before, Scoria's distant terrain was
  drawn with its own shaders into the pack's first target: pale and without the pack's light, and lost in
  fog. Now `ScoriaCompat` finds Scoria's interface (`dev.scoria.api.DistantTerrain`, by name) and
  `ScoriaAdapter` builds the pack's `gbuffers_terrain` and `gbuffers_water` for Scoria's vertices. The code that
  unpacks them comes from Scoria at run time. One side of distant terrain can cover many blocks, so every read of
  the block texture in the pack's fragment stage is replaced by a call that repeats the texture
  (`VertexAdapter.albedoRead`). Distant water is drawn after the deferred programs, ahead of the game's own.
  `far` is where distant terrain ends, when that is farther than the render distance.
- **Checked.** 74 tests, 1 skipped, 0 failed; one is new. In the game, Pumice at its defaults, software drivers,
  960 by 540, render distance 4, badlands with rivers, Vulkan and OpenGL 4.5: land and water lit, by day and
  dusk, no program failed. One view against the same place without Scoria at render distance 16: the same colours,
  shade and water by eye. OpenGL without clip control, and Vulkan with Sodium 0.9.2: the same; shaders off
  and on in the world there: terrain stays and is lit again. The scenes of `VISUAL-TESTS.md` were not run: without Scoria
  nothing of the picture changes.
- **Not checked.** A real graphics card, speed, packs other than Pumice, a server, the Nether and the End, an older
  Scoria without the interface. Pictures differ between runs while distant terrain is still loading, so no
  numbers between the backends.
- **Left open.** Shadows cast by distant terrain (Pumice's shadows end at 128 blocks), the `dh_*` programs, ice
  and glass, which are drawn as water.

## 2026-12-23: Shader packs run on OpenGL
*Where: cloud session. Commit: this one, on `feat/opengl-support`.*

- **What and why.** The owner asked for ReShader on OpenGL. Every pack program failed to link there
  ("definitions of uniform block do not match"): the block of per-frame uniforms gave its members their
  real names in the stage that declared them and private names in the other. Vulkan goes by the layout,
  OpenGL compares the names too. Now the members always have their private names and a stage's own names
  are defined to stand for them. The guard of 2026-12-16 that kept shaders off, and its messages, are gone.
  OpenGL without `GL_ARB_clip_control` projects depth from 1 to -1 rather than 1 to 0; the steps to and
  from the packs' convention, and the squeezing of the hand's depth, now go by which it is (`ClipSpace`).
- **Checked.** 73 tests, 1 skipped, 0 failed; two are new (the block is the same in both stages; the
  clip space with and without clip control). In the game, Pumice at its defaults, software drivers (Mesa
  25.2.8), 960 by 540, render distance 4. OpenGL 4.5 against Vulkan in five views by day, dusk and night:
  0.2 to 0.6 % of pixels differ by more than 16 of 255; in the first, by day, 3.3 %, not looked into, nothing
  seen by eye. OpenGL with clip control hidden: 2.7 % in that same view. OpenGL with Sodium 0.9.2: 3.4 % in
  it. Shaders off and on in a world: terrain stays without clip control and with Sodium; on OpenGL 4.5 this
  was tried with an earlier build of the same change only.
- **Not checked.** A real graphics card, a real old driver, speed. Packs other than Pumice. The Nether and
  the End, hands and entities by eye on OpenGL beyond the arm in one view, water close up.
- **Left open.** Whether `main` gets this now or with the work on Scoria's distant terrain.

## 2026-12-16: Terrain kept when shaders are switched in a world; sharp close-up textures; one pack button
*Where: cloud session (game run on lavapipe, offline, from the owner's Gradle home). Commit: this one.*

- **What and why.** The owner, now on Vulkan (RTX 5090, no Sodium), found the terrain still vanished
  after `K` off, and stayed gone after `K` on. Reproduced in the cloud with the harness's `off`/`on`
  views on a copy of the owner's world. Cause: the vertex format switch called
  `LevelRenderer.resetLevelRenderData()`, which also empties the occlusion graph's set of loaded
  chunks; that set only refills as chunks load, so within a world no section was ever visible again,
  and none was rebuilt (dispatcher stats: 0 pending, 0 visible). Now only the view area and the section
  dispatcher (which owns the per-format buffers) are dropped, through a new `LevelRendererAccessor`,
  and `allChanged()` rebuilds them. It only ever worked when the switch fell on a world load.
  Two more from the owner: close-up leaves were smooth blobs. The game's Vulkan renderer binds block
  and entity textures with a linear sampler and picks the nearest texel in its own shader
  (`sampleNearest`, the Texture Filtering option); pack programs use plain `texture()`. In a pack's
  pass `Sampler0` now gets a nearest sampler with the same address modes and mipmaps
  (`FrontendRenderPassMixin`). And Video Settings showed a second "Shader Packs..." button after the
  GUI scale changed: the old one stayed in place; the button is now removed before it is added and
  follows the screen's width. The harness gained `gui:scale:<n>`.
- **Checked.** Lavapipe, no Sodium, Pumice, the owner's world: `final;off;final;final;on;final;final;final`
  before the fix: no terrain after `off`, fog only after `on`; after: terrain plain after `off`,
  with Pumice after `on`. Close-up leaves before/after the sampler change: blobs before, square
  texels after; the far view looks the same. Video Settings at GUI scales 2, 4, 3 in turn: one
  button, top right, each time (before: a second one left from the earlier scale). Build: 71 tests,
  1 skipped, 0 failed.
- **Not checked.** On the RTX. With Sodium (its toggle path does not go through this code, and its
  sampler is its own; not touched). Several toggles in a row. Entities and the hand with the nearest
  sampler beyond this one view. Anisotropic or RGSS filtering options with a pack: packs now get plain
  nearest whatever that option says.

## 2026-12-16: Shaders stay off when the game is not on Vulkan
*Where: cloud session. Commit: this one.*

- **What and why.** The owner reported that after `K` (off, then on) the world lost its terrain,
  with shaders off as well, in the archlachie "ReShader play test" instance (RTX 5090, no Sodium).
  Its `latest.log` showed the game was on **OpenGL** (`preferredGraphicsBackend:"default"` in
  `options.txt` picked OpenGL there): every Pumice program failed to link ("struct fields mismatch
  between shaders for uniform"), and the terrain went with them. ReShader only warned. Now
  `ReShader.onVulkan()` is checked when a pack is loaded: on any other backend no pack is loaded,
  `K` says "Shaders need Vulkan: Video Settings > Graphics API", and the pack screen says the same.
  The instance itself was set to Vulkan outside the repository.
- **Checked.** Built on the owner's computer (archlachie, offline, JDK 25): 71 tests, 1 skipped,
  0 failed. Game not started.
- **Not checked.** The guard on OpenGL in a game. Why terrain stayed gone on OpenGL after shaders
  were turned off (the chunk format switch back on that backend); the guard keeps the format from
  switching there at all. `K` off and on under Vulkan without Sodium.

## 2026-12-16: Owner keeps coloured light on by default
*Where: cloud session. Commit: this one. No code changed.*

- **What and why.** Asked whether Pumice's Coloured Light should stay on by default at the measured
  cost (10 to 14% on lavapipe, entry below), the owner said yes. It stays on in the Medium and High
  profiles and off in Low, as committed in `6f3aa0c`. The owner also repeated that all changes go to
  `main` on the remote, which is already a house rule in `HANDOVER.md`.
- **Not checked.** The cost on a real graphics card is still unmeasured; if it turns out high there,
  this decision may be worth asking again.

## 2026-12-16: Pumice's coloured light remembers lights that are out of view
*Where: cloud session. Commit: this one.*

- **What and why.** The first version took colours from the lights on the screen, so a light out of
  view lit warm; the owner asked for a way round that, and for its cost against no coloured light at
  all. The screen-wide spread is replaced by a grid of one cell a block, 64 by 32 by 64 around the
  player, kept from frame to frame in a buffer of its own (colortex5, 512 by 256). Two small programs
  do the work (`shaders/program/light.glsl`): `deferred1` notes where light blocks are on the screen,
  how far away, and what colour their glowing texels have; `deferred2` goes through the grid and, for
  each cell whose block is in view, asks whether a light is seen in it. A cell with a light keeps it
  while out of sight and loses it when the block is seen without one. A cell seen through is air, a
  cell with a visible face is rock, and colour spreads from the lights through air only, a block a
  frame. The lighting reads the colour for its spot from the grid (`blockLightColor` in
  `gbuffers.glsl`).
- **Checked.** Lavapipe, Sodium 0.9.2, validation on, no messages from Pumice. Cave scene, now with
  three views of a wall with the room's lights behind the camera: the soul room's wall is blue-green,
  the redstone room's red (mean colour of the picture 8/26/27 and 27/12/12 of 255); the copper room's
  wall is warm, its lantern's orange body being the nearer light. Torch, lantern and glowstone rooms
  are warm, with nothing coming through the walls from the coloured rooms next to them, and as bright
  as before (middle 63, 66, 63). Daylight scene as before. `./gradlew build`: 71 tests, 0 failed.
- **Cost.** Frames a second on lavapipe at 1280 by 720, coloured light off against on, same views,
  two runs of each, first view left out:

  | | Off | On | |
  |---|---|---|---|
  | Cave room, four views a run | 4.1 | 3.5 | 14% fewer |
  | Daylight scene, two views a run | 4.05 | 3.6 | 10% fewer |

  Single views differ by about a tenth between runs, so these are good to a few points. Lavapipe
  draws on the processor, where every extra program costs in proportion to its pixels; a graphics
  card is expected to mind the two small programs much less, and that has not been measured.
  Three things were tried to bring it down and are in: cells out of view are skipped, cells hidden
  well behind what is seen are skipped, and a quarter of the cells is looked at per frame. Together
  they moved the figure from about 15% to about 12%, within the spread of the measurement.
- **Found on the way.** A light was missed from some angles, because one glowing texel had to lie
  under a sample point: now any part of a light block says where a light is, and the glow is looked
  for close by. Bright texels of redstone are pale pink: colours other than warm are squared when
  read. Without knowing rock from air, colour crossed walls: hence the air and rock marks. Marking
  rock by "something is seen just before the middle of the block" failed at flat angles along a wall,
  and marking it by a visible face does not.
- **Known limits.** A light never yet seen lights warm; so does anything further than 32 blocks
  away, or 16 up or down. Colour needs about a frame a block to arrive, and to leave after a light is
  broken. Slabs, stairs and other part blocks are not recognised as rock. While chunks load, what is
  seen through the gaps counts as seen. Held lights, glowing mobs and other mods' light blocks have
  no colour.
- **Not checked.** A real card, and the cost on one; walking and turning; placing and breaking
  lights; crossing a chunk border or changing dimension; the option off in the game; the Low
  profile; the Nether and the End with it on; a loader other than ReShader (the pack uses
  `size.buffer`, `scale` and reading a buffer of the previous frame, all of which Iris has).

## 2026-12-15: Pumice: coloured block light
*Where: cloud session. Commit: this one.*

- **What and why.** The owner asked for coloured block light in Pumice. The game gives a pack only
  how much block light reaches a spot, not from what; a pack that wants the colour has to find the
  lights itself. Pumice does it on the screen, which costs little: glowing texels of light blocks are
  marked while the world is drawn (`MAT_LIGHT` in colortex1), four small programs (`deferred1` to
  `deferred4`, source `shaders/program/light.glsl`) reduce them to a picture a 256th of the screen's
  size and spread every light over all of it, and the geometry programs of the next frame read the
  colour for their spot from it (`blockLightColor` in `gbuffers.glsl`). A warm light leaves the usual
  warm colour alone; another colour replaces it at about the same brightness. New options under
  *Lighting*: Coloured Light (on in Medium and High, off in Low) and Coloured Light Strength. One new
  buffer, colortex4.
- **Checked.** Lavapipe, Sodium 0.9.2, validation on, no messages from Pumice. The cave scene, which
  now has four more rooms of one colour each: soul fire lights its room blue-green, redstone red,
  copper green, sea lanterns pale blue; torches, lanterns and glowstone look as before (middle
  brightness 62, 66, 62 against 64, 67, 64). The daylight scene looks as before. `./gradlew build`:
  71 tests, 0 failed.
- **Found on the way.** The first version spread a light 24 texels and left a visible edge there; it
  now spreads over the whole small picture. Red and blue flames were not picked up because they are
  bright in one channel only; they are now.
- **Known limits.** A coloured light out of view lights warm until it is in view. Lights of
  different colours close together on the screen share their colours: in the copper room the orange
  body of the lantern counts as a light too and keeps the left half warm. Held lights and glowing
  entities have no colour. The colour is a frame late.
- **Not checked.** A real card; the cost in frame time; turning the camera, or a light entering and
  leaving the view; the option switched off in the game (its programs and lookup are compiled out);
  the Low profile; the Nether and the End with it on; with other mods' light blocks, which are not
  in `block.properties` and so have no colour.

## 2026-12-15: Pumice's block light eased to a torch-room middle of 64
*Where: cloud session. Commit: this one.*

- **What and why.** The owner chose a middle brightness of 64 for the torch room of the cave scene
  (it was 71 before the falloff change, 52 after it, and BSL has 44). `blockLightColor` now falls
  off between the two: at a light it is about a sixth brighter than the original, at light level 9
  about three quarters of it, at level 6 about half.
- **Checked.** Lavapipe, Sodium 0.9.2. Cave scene, 5th / 50th / 95th percentile of 255: torches
  23 / 64 / 115, lanterns 32 / 67 / 109, glowstone 30 / 64 / 110, coloured 26 / 71 / 121. Daylight
  scene: under the roof the middle is 71 (76 originally), midnight 9 / 28 / 81. Validation on in the
  daylight run, no messages from Pumice. `./gradlew build`: 71 tests, 0 failed.
- **Not checked.** As in the entry below.

## 2026-12-15: Cave lighting added to the visual tests; Pumice's block light falls off faster
*Where: cloud session. Commit: this one.*

- **What and why.** The owner asked for dark stone caves lit by torches, lanterns, glowstone and
  coloured lights to be part of visual testing. `docs/VISUAL-TESTS.md` is new and holds that scene
  and the daylight scene of the entry below, as commands anyone can run. The first run of the cave
  scene showed Pumice lighting a room evenly from wall to wall where BSL makes a pool of light around
  each source, so Pumice's block light (`blockLightColor` in `shaders/program/gbuffers.glsl`) now
  falls away faster: a little under half as bright again right at a light, less than half as bright at light
  level 9, a quarter at level 6. This was not asked for in so many words; it follows from the
  owner's wish for BSL's look. It is one function, and easy to put back.
- **Checked.** Lavapipe, Sodium 0.9.2, validation on, no messages from Pumice. Brightness of the
  whole picture, 5th / 50th / 95th percentile of 255:

  | Room | Pumice before | Pumice now | BSL |
  |---|---|---|---|
  | Torches | 32 / 71 / 117 | 16 / 52 / 110 | 21 / 44 / 110 |
  | Lanterns | 39 / 74 / 114 | 22 / 54 / 101 | 25 / 43 / 99 |
  | Glowstone | 38 / 72 / 114 | 21 / 51 / 103 | 24 / 41 / 105 |
  | Coloured | 36 / 77 / 122 | 18 / 59 / 118 | 23 / 47 / 125 |

  The daylight scene again: noon and late afternoon as before within a few steps; under the roof the
  middle went from 76 to 65; at midnight the torch's reach is shorter (95th percentile 87 to 52).
  `./gradlew build`: 71 tests, 0 failed, 1 skipped.
- **Seen and left.** In both packs a coloured light does not colour the stone around it: soul,
  redstone and copper light arrive as the same warm light. Pumice has no coloured block light. In
  Pumice the flame of a torch and the face of glowstone look less lit than in BSL.
- **Not checked.** A real card; a natural cave; long tunnels where light level drops below 6; lava;
  held lights; the Nether, whose light this function also shapes, after this change.

## 2026-12-15: Pumice softer and a little lighter; documentation procedure
*Where: cloud session. Commit: this one.*

- **What and why.** The owner found Pumice's textures harsh, contrasty and dark, and asked for the
  softer, slightly lighter look of BSL. Pumice's tone curve (`shaders/program/tonemap.glsl`) was a
  filmic one, which steepens mid tones and pushes shadows down; it is replaced by a gentler curve
  that lifts dark tones and keeps neighbouring texels closer together, with the very darkest tones
  held down so night stays dark. Lighting, colours and options are unchanged; `CONTRAST` and
  `EXPOSURE` still work on top and can bring the old punch back.
- **Checked.** Lavapipe, with Sodium 0.9.2, in a scene built for it (grass, planks, bricks,
  cobblestone, logs, leaves, sand, a roof with a torch) at noon, late afternoon and midnight, next to
  BSL in the same scene. Brightness of the whole picture, 5th / 50th / 95th percentile of 255:

  | | Pumice before | Pumice now | BSL |
  |---|---|---|---|
  | Noon | 20 / 89 / 193 | 34 / 103 / 181 | 47 / 108 / 194 |
  | Under the roof | 13 / 58 / 180 | 23 / 76 / 170 | 27 / 57 / 173 |
  | Late afternoon | 18 / 55 / 186 | 32 / 74 / 177 | 39 / 65 / 155 |
  | Midnight | 6 / 16 / 72 | 9 / 28 / 87 | 16 / 26 / 41 |

  Rain, the Nether and the End were looked at once each, with Vulkan validation on: no messages from
  Pumice. `./gradlew build`: 71 tests, 0 failed, 1 skipped.
- **Not checked.** A real display or graphics card; caves; under water; the look inside the Visually
  Cinematic pack. BSL's softness in the distance also comes from its temporal anti-aliasing, which
  Pumice does not have and this does not imitate.
- **Also in this commit.** `CLAUDE.md`, this log, and `docs/HANDOVER.md` rewritten from a dated
  letter into a standing page, so that the documents hand work over without a separate step.
- **Left open.** Nothing released: `main` is ahead of alpha.7 (see HANDOVER, "State").

## 2026-12-15: Handover committed
*Where: another Claude Code session. Commit: `af533cf`.*

- **What and why.** The cloud session's handover of 2026-12-10 was added as `docs/HANDOVER.md`, with
  a note of what had changed since: the old release-files branches deleted, issue 1 closed with one
  comment, alpha.6 left unreleased for good.

## 2026-12-11: Pumice carries the mod's version
*Where: owner's computer. Commits: `e388fac`, `d95c5ae`.*

- **What and why.** The build writes the version into the pack's first lines and names it
  `Pumice-<version>.zip`, in the jar and in the shaderpacks folder. The mod removes the copy an
  earlier version installed (`Pumice.zip` up to alpha.7, afterwards the name recorded as
  `bundledPack` in `reshader.properties`) and hands its settings file and selection on. Nothing of
  another name is removed. `BundledPack` and `BundledPackTest` are new.
- **Checked.** RTX 5090, driver 620.85.02, to the title screen: a folder as alpha.7 leaves it, the
  same folder again, and an empty one.
- **Not checked.** No world was entered.

## 2026-12-11: Issue 1 write-up closed off
*Where: owner's computer. Commit: `6fc8ce4`.*

- **What and why.** `docs/issues/0001-startup-freeze-amd-vulkan.md` now records that the problem came
  with the game's Vulkan backend, with or without ReShader.

## 2026-12-10: 0.1.0-alpha.7
*Where: cloud session. Commit: `34d71de`. Notes: `docs/releases/v0.1.0-alpha.7.md`.*

- **What and why.** Reflections, shadows and sunlight swayed while walking, because the game folds
  view bobbing into the projection matrix and packs expect a plain one. The bob now goes into the
  model view matrix, in the uniforms and in the geometry programs; hands are left out.
- **Checked.** Lavapipe; Complementary Reimagined, BSL and Pumice while walking, with and without
  Sodium.
- **Not checked.** Real hardware; the Visually Cinematic pack; hurt tilt and nausea.
