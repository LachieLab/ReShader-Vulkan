# Issue 1: hard freeze on a red or black screen at startup (AMD, Vulkan)

Report: <https://github.com/LachieLab/ReShader-Vulkan/issues/1>, against 0.1.0-alpha.1.

**State: the freeze as reported is not reproduced and its cause is not confirmed.** Two rounds of
investigation found and fixed real defects on the way: an Iris API method that was missing
(0.1.0-alpha.2), and five kinds of invalid Vulkan use while a shader pack draws a world
(0.1.0-alpha.3), any of which can hang a real graphics driver. Neither explains a freeze at the
title screen with shaders off. What the reporter has to send to settle it is at the
[end](#what-is-still-needed).

- [First round](#findings): from the text of the report alone. Released as 0.1.0-alpha.2 (in the
  repository only; it was never published as a release).
- [Second round](#second-round-with-the-reporters-files): with the reporter's log and profile.
  Released as 0.1.0-alpha.3.

## The report in short

- Minecraft 26.3 on Vulkan, Radeon RX 6700 XT (driver 26.11.2), Windows 11, about 190 mods,
  Sodium 0.9.3, Fabric API 0.168.0.
- The window freezes on a solid red or black frame right after `Overlay is removed!`. No input,
  no exception, no crash report; the log just ends.
- Still happens with `enabled=false` in `config/reshader.properties`.
- The same profile starts on Vulkan with Iris 1.12.3 in ReShader's place.

## Findings

1. **It does not happen here.** These all reach the title screen and draw a world, with shaders on
   and off, on Linux with a software Vulkan driver (no AMD hardware or Windows is at hand):
   - the public Visually Cinematic pack (156 mod files, Sodium 0.9.2) with Complementary
     Reimagined r5.10 and with r5.10.1, the version in the report, using the pack's settings file;
   - Sodium 0.9.3, the version in the report, with ReShader and Fabric API alone;
   - Sodium 0.9.2 and 0.9.4, and no Sodium.

   Sodium 0.9.3 could not be tried inside the public pack: three of its mods pin Sodium 0.9.2.
   The reporter's profile is a newer, larger development build that is not public.

2. **The two files attached to the issue could not be read** from where this was investigated
   (the log and the profile export are served from a host that was not reachable). Everything
   below rests on the text of the report.

3. **With shaders off, ReShader's part in a frame is a handful of checks.** Each of its hooks into
   the renderer was read for what it does when no pack is active:

   | Hook | With no pack active |
   | --- | --- |
   | render pass creation | one null check, the pass is created as asked |
   | binding a pipeline | one flag check, the pipeline is used as given |
   | indexed draws | one null check |
   | feature phases | one empty-set check |
   | pipeline compilation | the result is tagged with its description; nothing is waited for |
   | chunk meshing, Sodium hooks | the game's own vertex format; nothing is changed |

   There is no lock, wait, loop or Vulkan call of ReShader's own on that path. That makes a hang
   *inside* ReShader with `enabled=false` unlikely, but it is not proof: `enabled=false` still
   leaves every hook installed, and alpha.1 had no way to take them out.

4. **Iris has run on Vulkan since 1.12.3** (5 December 2026), which is the version the reporter
   compares against. So the profile is built around a Vulkan-capable Iris and Sodium 0.9.3, and
   its mods may expect the Iris of that version.

5. **ReShader's copy of the Iris API was one method behind.** ReShader ships Iris's public API
   (`net.irisshaders.iris.api.v0`) so that mods which cooperate with Iris cooperate with it too.
   Iris 1.12.3 added `IrisApi.supportsMultiBackend()`. A mod built against 1.12.3 that calls it
   got a `NoSuchMethodError` from ReShader alpha.1. Whether a mod in the reporter's profile does
   so, and whether that ends in this freeze rather than a crash, is not known.

6. **alpha.1 gave no way to see what was going on.** With shaders off it wrote nothing to the log,
   and a frozen render thread leaves no trace by itself. The reporter's remark on this is right.

## Causes

- **Of the freeze: unknown.** The candidates, in the order the evidence favours them:
  1. a mod in the profile that expects Iris 1.12.3 and meets ReShader's older API surface (finding 5);
  2. an interaction between one of ReShader's always-installed hooks and another mod or the AMD
     driver, which reading the code did not show (finding 3);
  3. something that has nothing to do with ReShader and shows once Iris is taken out. The report
     does not say whether the profile starts with *neither* Iris nor ReShader.
- **Of not being able to tell:** no startup line in the log, no record of where a stuck thread
  is, and no way to switch ReShader's hooks off without removing the jar.

## Fix (0.1.0-alpha.2)

- `IrisApi.supportsMultiBackend()` is there and answers `true`. The API surface now matches
  Iris 1.12.3 method for method.
- A shader pack that fails to open with a linkage error no longer takes the game down; shaders
  are switched off and the log says why.

## Added to make this kind of report answerable

- **Freeze report.** When the game's main thread has not moved for 20 seconds, ReShader writes
  where it is to `logs/latest.log` and every thread, with the locks each holds and waits for and
  any deadlock between them, to `logs/reshader-stall-<time>.txt`. It runs in a thread of its own,
  so it works while the window is frozen, with shaders off and in safe mode. `stallReportSeconds`
  in `config/reshader.properties` changes the time; `0` turns it off.
- **Safe mode.** `safeMode=true` in `config/reshader.properties` (or `-Dreshader.safeMode=true`)
  starts the game with none of ReShader's hooks installed and no pack loaded. If a problem is
  still there in safe mode, ReShader's rendering code is not part of it.
- **Startup lines.** The log now always has ReShader's version, whether shaders are on and which
  pack is chosen, the Sodium version and mod count, and the graphics backend, card and driver.
  It warns when the game is not running on Vulkan.

## Second round, with the reporter's files

The log and the profile export attached to the issue were handed over directly.

### Findings

7. **The attached log is not from a frozen session.** Its mod list has `iris 1.12.3+mc26.3` and no
   ReShader, Iris reports `Using shaderpack: ComplementaryReimagined_r5.10.1.zip`, and it ends
   45 seconds after `Overlay is removed!` with an ordinary `Stopping!`. It is the working Iris
   run. It gives the exact mod list (192 mods), card, driver and Vulkan extensions, but nothing
   about where ReShader's session stops.

8. **The reporter's exact profile starts here.** The export (208 mod and pack files, plus
   ReShader alpha.1, with Iris disabled and `enabled=false`) was rebuilt file for file, hashes
   checked. With ReShader built from source in alpha.1's place it reaches the title screen, idles
   there for two minutes, loads a world and draws it, with shaders off and with Complementary
   Reimagined r5.10.1 on, also with the reporter's JVM flags (`-XX:+UseZGC` and the rest). Same
   limits as before: Linux and a software Vulkan driver.

9. **With shaders off, Vulkan's validation layers have nothing to say.** The game was started with
   `--vulkanValidation`, which checks every Vulkan call against the specification. From start to
   exit, title screen and world, there is no message about anything ReShader does. That backs
   finding 3 with a measurement: the disabled path issues no invalid call.

10. **With a shader pack drawing a world, there were five kinds of invalid call.** The software
    driver tolerates all of them, which is why they went unseen. A real driver is free to do
    anything with them, including hanging or losing the device, and the game then waits for a
    frame that never finishes: a frozen window, no exception, no crash report.

    | Invalid call | Where it came from |
    | --- | --- |
    | attachments of one pipeline blended and masked differently without the `independentBlend` device feature | every pack program that writes several buffers; the game never asks for the feature |
    | blending into a buffer whose format the device cannot blend (signed formats on some) | Complementary's `RGBA8_SNORM` normals buffer |
    | a render pass zero pixels high, and draws inside it | the smallest mip levels of a buffer that is not square; the game sizes a level by shifting alone |
    | push constants sent to a pipeline that declares none | the do-nothing pipeline that stands in for one the pack has no program for, when Sodium or a mod draws with push constants |
    | a descriptor update with nothing in it | the same do-nothing pipeline, which has no uniforms |

    All of these need a pack to be active and a world to be on screen. The reported freeze is at
    the title screen and persists with `enabled=false`, so **they do not explain the report as it
    is written**. They would explain a freeze on entering a world.

11. **The freeze report raised a false alarm while the game closed.** Saving a large world took
    longer than 20 seconds, during which the game does not tick. Seen on the reporter's profile.

### Causes

- **Of the freeze: still unknown.** The second round removes candidate 1 of the first as the
  whole story (the API matches and the profile's mods run against it here) and narrows the rest:
  2. something between ReShader's hooks, another mod and the AMD driver on Windows that neither
     the code, the reporter's profile on another driver, nor the validation layers show;
  3. something that shows once Iris is taken out. Iris 1.12.3 changes how the Vulkan device is
     created and how Sodium is configured, and the profile was only seen working with it.
  The stall report of 0.1.0-alpha.2 and later names the call the render thread is stuck in, and
  safe mode separates 2 from 3 in one launch.
- **Of the invalid calls (finding 10):** ReShader was only ever run on a driver that tolerates
  them, and never under the validation layers.

### Fix (0.1.0-alpha.3)

- The Vulkan device is created with `independentBlend` (the log shows
  `Enabling optional FeatureSet [ReShader independent blending]`). ReShader warns at startup on a
  device without it.
- Blending is switched off for a buffer whose format the device says it cannot blend; the device
  is asked, per format.
- Mip chains stop at the last level that halves both sides, so no pass is zero pixels high.
- The do-nothing pipeline declares the push constants of the pipeline it stands in for, and no
  empty descriptor update is sent.
- The freeze report gives the game five minutes instead of 20 seconds once it has started to close.
- A pack's buffers and screen passes are released when the game stops.

Checked afterwards under the validation layers: the reporter's profile with Complementary
Reimagined r5.10.1 (title screen and world), and Pumice, BSL, BSL Classic, Sildur's, MakeUp,
Bliss, Photon, Complementary Reimagined and Unbound, Spooklementary, Mellow, Super Duper Vanilla,
Kappa and Solas on a small mod set. No message about ReShader's calls is left. At exit the
layers still list the last pack's pipelines for the game's own geometry: ReShader keeps one set of
those until another pack replaces them, and does not yet hand them back when the game closes.
That is untidy rather than invalid while the game runs.

## What is still needed

From the reporter, with 0.1.0-alpha.3:

1. Start the game and let it freeze for half a minute. Send `logs/latest.log` **of that frozen
   session** and the `logs/reshader-stall-….txt` it names. This shows the exact call the render
   thread is stuck in. (The log attached to the issue is from a session with Iris.)
2. Set `safeMode=true` in `config/reshader.properties` and start again. Does it still freeze?
3. Take both ReShader and Iris out. Does the profile start on Vulkan?
4. If it now reaches the title screen: does entering a world work with shaders on?
