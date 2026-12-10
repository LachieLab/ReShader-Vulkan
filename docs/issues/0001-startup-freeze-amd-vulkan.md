# Issue 1: hard freeze on a red or black screen at startup (AMD, Vulkan)

Report: <https://github.com/LachieLab/ReShader-Vulkan/issues/1>, against 0.1.0-alpha.1.

**State: not reproduced, cause not confirmed.** One real defect that fits the reporter's setup
was found and fixed, and 0.1.0-alpha.2 adds what is needed to pin a freeze like this down from a
single launch. What the reporter has to send for that is at the [end](#what-is-still-needed).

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

## What is still needed

From the reporter, with 0.1.0-alpha.2:

1. Start the game and let it freeze for half a minute. Attach `logs/latest.log` and the
   `logs/reshader-stall-….txt` it names. This shows the exact call the render thread is stuck in.
2. Set `safeMode=true` in `config/reshader.properties` and start again. Does it still freeze?
3. Take both ReShader and Iris out. Does the profile start on Vulkan?
4. Paste the log as text into the issue rather than attaching it.
