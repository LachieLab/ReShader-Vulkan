# Development log

Newest first. One entry per change or piece of work, written in the same commit; the form and the
rule are in [`CLAUDE.md`](../CLAUDE.md). Releases have their own notes in `docs/releases/`, and the
state of things now is in [`HANDOVER.md`](HANDOVER.md). Entries before 2026-12-10 were not kept; for
those, read `git log` and the release notes.

## 2026-12-15: Pumice's block light eased to a torch-room middle of 64
*Where: cloud session. Commit: this one.*

- **What and why.** The owner chose a middle brightness of 64 for the torch room of the cave scene
  (it was 71 before the falloff change, 52 after it, and BSL has 44). `blockLightColor` now falls
  off between the two: at a light it is about a sixth brighter than the original, at light level 9
  about three quarters of it, at level 6 a little under half.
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
