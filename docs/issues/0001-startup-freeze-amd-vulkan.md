# Issue 1: hard freeze on a red or black screen at startup (AMD, Vulkan)

Report: <https://github.com/LachieLab/ReShader-Vulkan/issues/1>, against 0.1.0-alpha.1.

**State: the reporter's game starts; what was wrong is known only by what cured it.** After the
[fourth round](#fourth-round-a-flashing-screen-instead-of-a-freeze) the reporter got the game to
launch by **resetting the shader cache in AMD's Adrenalin software**. Nothing in ReShader was
changed for that, so the flashing screen came from the driver's stored shaders, not from what
the game or ReShader sent that day. Whether the earlier freeze had the same cause is not known.
See [the outcome](#outcome-the-drivers-shader-cache).

**The problem came with the switch to Vulkan, not with ReShader.** It was made clear after the
issue was closed that the problem was met once the game's rendering API was changed to Vulkan,
whether or not the mod was installed. See
[with or without ReShader](#with-or-without-reshader). The issue is closed.

- [First round](#findings): from the text of the report alone. 0.1.0-alpha.2 (in the repository
  only; never published as a release).
- [Second round](#second-round-with-the-reporters-files): with the reporter's log and profile.
  0.1.0-alpha.3.
- [Third round](#third-round-with-the-freeze-report): with the freeze report alpha.3 wrote on the
  reporter's machine. 0.1.0-alpha.5.
- [Fourth round](#fourth-round-a-flashing-screen-instead-of-a-freeze): with the log of a session on
  alpha.5 that flashes black and red. 0.1.0-alpha.6.
- [Outcome](#outcome-the-drivers-shader-cache): the reporter's own cure.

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
    whether ReShader has any part in this. (Answered after the issue was closed: see
    [with or without ReShader](#with-or-without-reshader).)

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

## Fourth round: a flashing screen instead of a freeze

The reporter ran 0.1.0-alpha.5 and sent `latest.log`: "the game flashes black and red and never
renders the main menu. The game doesn't crash, it just keeps flashing."

### Findings

22. **A small instance, not the full profile.** 52 mods, which is Fabric API 0.169.0, Sodium
    0.9.4 and ReShader 0.1.0-alpha.5 with what they bring along. Same card and driver as before
    (RX 6700 XT, "1.4.315 AMD proprietary driver 26.11.2"), Windows, SDL video driver `windows`.
    The registration of the Medal recorder's Vulkan layer is still stale (its file is missing);
    the loader skips it.
23. **Shaders were on with Pumice, without anyone choosing that.** A new instance has no ReShader
    settings, and ReShader then selects the only installed pack, which is the bundled one. At the
    title screen this makes no difference to what is drawn: no pack program is compiled and no
    buffer is made before a world is entered, and every hook that changes a pass or a pipeline
    returns what it was given while no world is drawn (read again for this round:
    `redirectPass`, `swapUnmanaged`, the terrain format, the descriptor hook).
24. **The game started in exclusive fullscreen.** `Exclusive target 1920x1080@240 (24bit) on
    monitor 25G3ZM` is logged by the window's constructor only when fullscreen is on at start, and
    exclusive fullscreen is the game's default kind. The full profile never ran this way: there
    Cubes Without Borders makes the window borderless. The working Iris log of the second round
    has no such line.
25. **The log is complete and normal.** It has the two rebuild requests every start has (the
    first resize event and the one in `Minecraft.<init>`), then the graphics line, the pack, the
    sound engine and the twelve texture atlases, and ends there. A start that reaches the title
    screen here ends on the same line: the game logs nothing more until something is done in the
    menu. In particular there is **no swapchain rebuild** (alpha.5 logs the first four), no
    `Couldn't configure surface` or `Couldn't acquire next surface texture` from the game, no
    line from the time limit of round three, no freeze report, and no crash.
26. **So the time limit of alpha.5 never ran.** It only acts when a swapchain is replaced, and
    none was. The freeze of round three needs a rebuild too, so this session did not get to the
    place where alpha.3 froze. What turned a freeze into a flicker between the two versions is
    therefore not the time limit itself, and is not known; the two sessions may simply have
    started differently (windowed or borderless then, exclusive fullscreen now).
27. **Where red and black come from.** While resources load, the loading screen sets the colour
    the game clears the frame to (`GuiRenderState.clearColorOverride`, the red of the Mojang
    screen); every frame without it is cleared to black before the menu is drawn over it. Red is
    a frame from the loading screen, black is a frame with nothing drawn on it, or an image of the
    swapchain that was never drawn to.
28. **The same set-up reaches the title screen here.** Fabric API, Sodium 0.9.4, ReShader
    alpha.5, no settings (so Pumice is selected the same way), `--fullscreen`, under the
    validation layers on the software driver with a window manager: the log is line for line the
    reporter's, the screen goes from red to the title screen in about two seconds, sixteen
    captures over ten seconds show no alternation, and there is no validation message. (Without a
    window manager fullscreen never takes hold and the game asks for it again every frame, which
    rebuilds the swapchain each time; that is an artefact of the bare test display, and the
    reporter's log does not show it.)
29. **Nothing of ReShader's runs between the game and the screen.** On the way from the finished
    frame to the display (acquire, blit, submit, present) alpha.5 adds two things that only read
    a result code and pass it on unchanged. The rest of what it does on every frame at the title
    screen was read again and changes nothing there (finding 23); the one device feature it asks
    for, independent blending, is a core Vulkan 1.0 feature.
30. **The game's Vulkan renderer has open reports about fullscreen on AMD cards.** A search of
    Mojang's tracker turns up, among others, MC-307726 ("Minecraft freezes in full screen window
    with Vulkan API", an RX 9060 XT, unconfirmed), MC-307383 (exclusive fullscreen with Vulkan)
    and MC-307384 (tearing in fullscreen with Vulkan). The pages themselves could not be opened
    from the build machine, so only their titles and summaries are known. They are for 26.2
    snapshots, not 26.3.
31. **Still never reported from that machine:** the same instance without ReShader, with
    `safeMode=true`, with shaders off, or windowed. (The first of these was answered after the
    issue was closed: see [with or without ReShader](#with-or-without-reshader).)

### Causes

Not established. What the log allows:

- **The game runs and the screen does not show it** (most likely). Nothing in the log is wrong,
  the game does not crash, and it would crash within five seconds if the graphics card stopped
  finishing frames (the game's own limit on a frame, and on acquiring an image). A screen that
  alternates between a frame from the loading screen and black while the game goes on fits a
  driver that keeps flipping between images of the swapchain without taking new ones, or one
  that goes in and out of its own fullscreen mode. On Windows a driver takes a window that
  covers the whole screen over for itself ("exclusive fullscreen") without being asked, and the
  switch into and out of that mode is a known place for freezes and flicker. That would also fit
  round three, where the freeze came exactly when the window was made to cover the screen.
  It does not explain why Iris worked in the full profile.
- **The loading never finishes**, and the game keeps drawing the loading screen. Possible, since
  the log looks the same either way, but it does not explain the black.
- **Something of ReShader's**, in a way that only shows on this card. Nothing was found
  (findings 23 and 29), but the instance has not been run without it.

### Changed (0.1.0-alpha.6)

Nothing in this version is known to stop the flashing. It does two things:

- **It writes down what the game believes it is showing.** See below.
- **`driverExclusiveFullscreen=false`** in `config/reshader.properties` (off unless set) makes
  the game's swapchain with `VK_EXT_full_screen_exclusive` set to "disallowed": the driver is
  told to leave the screen to the desktop even when the window covers it. The Vulkan instance is
  then made with `VK_KHR_get_surface_capabilities2`, which that extension builds on. Only
  Windows drivers have the extension; elsewhere the game logs that it is not supported and
  nothing changes. **This part has not run anywhere**: the software driver does not have the
  extension, so what was tested here is that the game starts and plays with the setting on
  (under validation, no message) and that nothing changes with it off.

### Added to make the next report answerable

- `latest.log` now has a line for the first swapchain (size, present mode, number of images,
  and the window's state), not only for the rebuilds.
- Ten and forty seconds after the first frame a **Display check** line says: frames started and
  shown, frames a second, how often each image of the swapchain was used, the number of
  rebuilds, every answer to an acquire or a present that was not plain success with its count,
  the window's size, mode and focus, vsync and the frame limit, and what the game is drawing
  (the loading screen, with whether loading has finished, or the name of the menu). On a screen
  that flashes, this line says whether the game is past the loading screen and sending frames.
- The freeze report carries the same counters.

## Outcome: the driver's shader cache

After round four the reporter wrote that the game launches **after the shader cache was reset
through AMD's Adrenalin software** (in its graphics settings, "Reset Shader Cache"). How far
the game was played after that, and with which pack, was not said.

- The driver keeps compiled shaders on disk between runs, per program. A reset throws them
  away and they are built again at the next start. That this alone ended the flashing means the
  stored shaders for the game were stale or damaged: the same game, mods and settings flashed
  before and start now.
- It fits what the log of round four showed: a game that runs normally by every record, and a
  screen that shows something else.
- It was not asked which ReShader version was installed at the time, and nothing is known
  about what damaged the cache. The versions tried on that machine before (alpha.1 to alpha.5,
  and Iris on the same game) all left shaders in the same cache.
- Whether the freeze of rounds one to three had the same cause is open. The time limit of
  alpha.5 and the records added since stay in.

For anyone who meets the same thing on an AMD card (a screen that flashes, stays on the red
loading screen, or freezes at startup, with nothing in the log): reset the driver's shader cache
first.

### With or without ReShader

Made clear after the issue was closed: **the problem was met after the game's rendering API was
changed to Vulkan, whether or not the mod was installed.**

- This is the test that had been open since round one (the cause listed third there, and
  findings 15 and 31). On that machine the problem does not depend on ReShader.
- It agrees with what the rounds found: no ReShader frame in the stuck call and shaders off
  (findings 12 and 14), nothing of ReShader's between the game and the screen (finding 29), and
  a cure that changed nothing in ReShader.
- It was not said which of the two pictures this was about (the freeze of rounds one to three or
  the flashing of round four), nor with which other mods. The profile started on Vulkan with
  Iris 1.12.3 in the first report; finding 15 gives a reason why a session with Iris is not the
  unchanged game there.
- What ReShader got out of the report stays in: the freeze report, safe mode and the startup
  lines, the invalid calls of finding 10 put right, the time limit of alpha.5 and the display
  check of alpha.6.

## What is still needed

Nothing is needed any more to get the game started on the reporter's machine. The list below is
what was asked for before the shader cache turned out to be the cure; it is kept for the next
machine that shows the same and is **not** cured by a reset.

With 0.1.0-alpha.6 or later, on a small instance (Fabric API, Sodium, ReShader). Each
step is one start of the game; leave it running for a minute, then close it and keep
`logs/latest.log` of that start.

1. **As it is** (fullscreen). Does it still flash? Send the log either way: the two
   `Display check` lines are what this round could not see.
2. **Without ReShader** (take the jar out, nothing else changed). Does the plain game with
   Fabric API and Sodium flash too? This is the test that says whether ReShader is involved. On
   the reporter's machine the answer was yes: the problem showed without the mod as well.
3. **Windowed.** With ReShader back in, turn fullscreen off (in the launcher's settings for the
   instance if it forces fullscreen, otherwise `fullscreen:false` in `options.txt`). Does the
   title screen show? Then press F11.
4. **Borderless.** `fullscreen:true` and `exclusiveFullscreen:false` in `options.txt`.
5. **`driverExclusiveFullscreen=false`** in `config/reshader.properties`, fullscreen as in
   step 1. The log should then say `Enabling optional FeatureSet [ReShader no driver
   fullscreen]`.
6. If the plain game is fine and ReShader is not: `safeMode=true`, and separately
   `enabled=false`.
7. Other things worth one try on that machine, none tested there: vsync the other way round;
   Medal and the Radeon overlay closed (Medal's Vulkan layer is registered but its file is
   missing: reinstalling or removing Medal clears that); another AMD driver version.
8. If a start freezes instead: leave it for half a minute and send `latest.log` together with
   the `logs/reshader-stall-….txt` it names.
9. Once it reaches the title screen: does entering a world work with shaders on?
