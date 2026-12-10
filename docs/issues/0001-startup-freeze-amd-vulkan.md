# Issue 1: hard freeze on a red or black screen at startup (AMD, Vulkan)

Report: <https://github.com/LachieLab/ReShader-Vulkan/issues/1>, against 0.1.0-alpha.1.

**State: the freeze is located, not yet confirmed fixed.** A freeze report from the reporter's
machine (0.1.0-alpha.3) shows the game stuck in its own code, in a wait on the graphics driver
that has no time limit, while it rebuilds the window's swapchain. ReShader is not in that call
and sends nothing to the graphics card with shaders off. 0.1.0-alpha.5 gives that wait a time
limit and records what the surface was doing; whether that ends the freeze on the reporter's
card can only be seen there. What to send is at the [end](#what-is-still-needed).

- [First round](#findings): from the text of the report alone. 0.1.0-alpha.2 (in the repository
  only; never published as a release).
- [Second round](#second-round-with-the-reporters-files): with the reporter's log and profile.
  0.1.0-alpha.3.
- [Third round](#third-round-with-the-freeze-report): with the freeze report alpha.3 wrote on the
  reporter's machine. 0.1.0-alpha.5.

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

## Third round, with the freeze report

The reporter ran 0.1.0-alpha.3, got the same freeze, and sent the report its watchdog wrote
(`reshader-stall-2026-12-10_08.48.59.txt`), with the note that a new instance holding only
Fabric API, Sodium and ReShader freezes the same way. The current Visually Cinematic release
candidate came with it.

### Findings

12. **Where it is stuck.** The render thread is inside the graphics driver and never comes back:

    ```
    org.lwjgl.vulkan.VK10.vkQueueWaitIdle
    com.mojang.renderpearl.backend.vulkan.VulkanQueue.waitIdle
    com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface.destroySwapchain
    com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface.configure
    com.mojang.renderpearl.frontend.FrontendGpuSurface.configure
    net.minecraft.client.Minecraft.renderFrame
    ```

    Every frame down to `renderFrame` is the game's own. There is no ReShader frame on the stack,
    the report says `shaders off`, no other thread is in graphics code, and there is no deadlock
    between Java locks. Report header: Windows 11, Java 25.0.3, Sodium 0.9.4, 347 mods (nested
    ones counted).

13. **What the game does there.** `renderFrame` rebuilds the swapchain when the window's size in
    pixels changes, when the window is minimised or restored, when vsync is switched, or when the
    driver reported the old swapchain as out of date or no longer fitting. Before it destroys the
    old swapchain it calls `vkQueueWaitIdle`, and that call has no time limit. Everywhere else
    the game waits for the graphics card for five seconds at most and then stops with a message;
    here a driver that does not return leaves a frozen window and nothing else, which is what was
    reported. The first swapchain is made without that wait, so this was a *re*build: at least
    one frame had been shown, which fits the solid red or black window (the loading screen's
    background) the report describes.

14. **ReShader sends nothing to the graphics card with shaders off, and never touches the
    surface.** Its code was searched for any use of the queue, of submitting, of fences and of
    the window surface: before this round there was none. With no pack active its hooks are the
    checks listed in finding 3. Since alpha.3 it also asks for one device feature (independent
    blending) when the device is made; alpha.1 froze without that.

15. **"It works with Iris" does not show that the plain game works on that machine.** Going by
    the names of what it hooks, Iris 1.12.3 changes how the Vulkan device is created and steps
    into the very path in question (the command encoder's `submit`, `waitSemaphore`,
    `signalSemaphore` and `execute`, through which the frame's copy to the window goes). A
    session with Iris is not the unchanged game there. Whether the same instance freezes with
    *neither* Iris nor ReShader has still not been reported, and it is the one test that says
    whether ReShader has any part in this.

16. **Not reproduced here, again.** On the software driver, under the validation layers, the
    swapchain was rebuilt over and over by resizing, hiding and showing the window: with ReShader
    and no Sodium, with Sodium 0.9.2, and with the reporter's full profile; with shaders off and
    with a pack. No validation message about the surface, the swapchain or a semaphore, and no
    hang.

17. **The release candidate that was sent** is the developer profile of the second round plus
    four mods (Voxy's server side, Vanilla Timber, Veinminer, Traveler's Lantern), with Iris
    1.12.3 enabled and without ReShader. It ships no `options.txt`, so fullscreen, vsync and the
    frame limit are the game's defaults unless the player changed them. With ReShader from source
    in Iris's place it starts, draws a world with shaders off and with Pumice, and survives the
    rebuilds of finding 16.

18. **The earlier log shows a stale Vulkan layer on that system.** The Vulkan loader complains
    that the Medal recorder's layer file is missing (`medal-vulkan64.json`). The loader skips it,
    so by itself this is harmless, but it says that capture software has hooked Vulkan on that
    machine, and overlays and recorders sit in exactly the presenting path.

19. **In the full profile, the rebuild that freezes is a switch to fullscreen right after
    loading.** Running the profile here with the new surface log shows the chain:

    ```
    (rrls) Overlay is removed!
    Window surface: a rebuild was asked for by Minecraft.invalidateSurfaceConfiguration
        < Minecraft.framebufferSizeChanged < Window.updateFullscreenIfChanged < Minecraft.renderFrame
    Window surface: rebuilding the swapchain: 1280x720 to 1280x720, FIFO, after 44 frames shown
    ```

    `Overlay is removed!` is written by Remove Reloading Screen when loading ends. The profile's
    Cubes Without Borders is set to borderless fullscreen with `useDelayedFullscreen`, and the
    game changes the window's mode a moment later, which makes it rebuild the swapchain: about
    forty frames in, with the loading screen the last thing shown. That is the reported moment
    ("right after `Overlay is removed!`") and the reported picture. A small instance with only
    Sodium does not rebuild at startup here; what makes it rebuild on the reporter's machine is
    not known, and alpha.5 writes it to the log.

20. **In the full profile the window belongs to another thread than the one that is stuck.**
    Ixeris moves the window and its events to the main thread and lets the game render on a
    second one. In the freeze report the main thread sits in Ixeris's wait for work
    (`MainThreadDispatcher.await`) while the render thread is in the driver. That thread hands
    window events on when the render thread asks for it, and the render thread is not asking. A
    Windows driver that needs the window's thread to answer during a mode switch would wait for
    good in that arrangement. This is a possibility, not a finding: it does not explain a freeze
    in an instance without Ixeris, which the reporter also describes.

21. **The freeze report could not say what the driver was waiting for.** It named the call but
    not whether the graphics card had finished the frames it was given, nor what had happened to
    the surface before (the size it had, the size it was going to, what the last acquire and
    present returned).

### Causes

- **Direct cause:** the AMD driver (26.11.2 in the earlier log) does not return from
  `vkQueueWaitIdle` when the game rebuilds its swapchain, and the game waits there without a
  time limit.
- **Why the driver does not return: not known.** Either a frame that was sent never finishes
  (for example because it waits for a window image that never becomes available), or everything
  is finished and the driver waits for presenting to the window to drain. The two need different
  answers, and the old freeze report could not tell them apart (finding 21).
- **What sets it off in the full profile:** the change to borderless fullscreen that the profile
  makes as soon as loading ends (finding 19), possibly made worse by the window living on
  another thread (finding 20).
- **Why with ReShader and not with Iris: not known.** ReShader is not in the call and adds
  nothing to the queue (findings 12 and 14); Iris changes the path (finding 15). It may be that
  the plain game freezes there too.

### Fix (0.1.0-alpha.5)

- **The wait gets a time limit.** Before the swapchain is replaced, ReShader waits for the last
  frame the game sent, the same way the game itself waits once per frame, for four seconds at
  most. When the frames are finished, which is all the game needs to know, the unlimited
  `vkQueueWaitIdle` is skipped. If the driver was stuck only in that call, the freeze is gone.
- The semaphores of the old swapchain are no longer destroyed on the spot when the unlimited
  wait was skipped: the last image shown may still be waiting for one. They go to the game's own
  queue of things to destroy after later frames. (The validation layers pointed this out.)
- The time limit applies when a swapchain is replaced, not when the game closes.
- **If the frames do not finish in time**, the log says so, with the history of the surface, and
  the game then waits its own way. The freeze is then the same as before, but it is on record
  that the graphics card never finished a frame.
- `boundedSurfaceWait=false` in `config/reshader.properties` hands the wait back to the game
  unchanged, for comparison.

This changes what the game does on every Vulkan system, so it was run under the validation
layers through the rebuilds of finding 16: no message, no hang. It has not been run on an AMD
card.

### Added to make the next report answerable

- The freeze report has a **Window surface** section: the window's size and state, vsync and
  frame limit, how many frames were shown, and the last things that happened to the surface
  (each rebuild with old and new size, every acquire or present that did not simply succeed,
  and how long the wait before a rebuild took).
- It ends with **Graphics card progress**: how many of the batches the game sent are finished.
  That one line separates the two possible causes above.
- The first few swapchain rebuilds of a session are written to `latest.log` as they start, with
  what asked for them (a resize, a mode switch, vsync, and through which code), so a freeze in
  one leaves a line saying which and why.

## What is still needed

From the reporter, with 0.1.0-alpha.5:

1. Start the game. Does it still freeze?
2. If it does, leave it frozen for half a minute and send `logs/latest.log` **of that frozen
   session** together with the `logs/reshader-stall-….txt` it names. Both are needed: the log has
   the lines about the surface, the report has the graphics card's progress.
3. The same new instance with **only Fabric API and Sodium** (no ReShader, no Iris), on Vulkan:
   does it start? This is the test that says whether ReShader is involved.
4. If alpha.5 starts: set `boundedSurfaceWait=false` and start again. If it freezes again, the
   time limit is what fixed it.
5. Things worth trying on that machine, none of them tested there: in the full profile, set
   `useDelayedFullscreen` to `false` in `config/cwb.json`, or start windowed; take Ixeris out;
   close recording and overlay software (Medal, the Radeon overlay); switch vsync; try another
   AMD driver version.
6. Once it reaches the title screen: does entering a world work with shaders on?
