# Installing ReShader

ReShader is an alpha. It has been tested on Minecraft Java 26.3 with the game's Vulkan
backend, with and without Sodium, and so far only on a software Vulkan driver: expect rough
edges on real hardware, and please report what you find.

## What you need

| | |
|---|---|
| Minecraft | Java Edition 26.3 or newer |
| Mod loader | [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 or newer |
| Required mod | [Fabric API](https://modrinth.com/mod/fabric-api) for your game version |
| Java | 25 (the official launcher brings its own) |
| Graphics | a GPU and driver that run the game's Vulkan backend |
| Optional | [Sodium](https://modrinth.com/mod/sodium) 0.9.2 or newer, [Mod Menu](https://modrinth.com/mod/modmenu) |

Iris must **not** be installed: ReShader takes its place and the game will refuse to start with
both.

## Step by step

1. **Install Fabric.** Run the Fabric installer, choose Minecraft 26.3 and install. Start the
   new Fabric profile once from the launcher and quit again, so the game creates its folders.

2. **Open the game folder.** In the launcher: *Installations* → the folder icon next to the
   Fabric profile. By default this is
   - Windows: `%APPDATA%\.minecraft`
   - macOS: `~/Library/Application Support/minecraft`
   - Linux: `~/.minecraft`

3. **Add the mods.** Download `reshader-<version>.jar` from the
   [releases page](https://github.com/LachieLab/ReShader-Vulkan/releases) and put it into the
   `mods` folder, together with Fabric API (and Sodium, if you want it). Remove Iris if it is
   there.

4. **Switch the game to Vulkan.** Start the game, open *Options → Video Settings* and set
   **Graphics API** to **Prefer Vulkan (Experimental)**, then restart the game.

   If you cannot find the setting (Sodium and other mods replace the video settings screen),
   add the game argument `--graphicsBackend vulkan` instead, in a launcher that lets you set
   game arguments (Prism Launcher, for one).

   To check that it worked, look for the line `Using graphics backend Vulkan` in
   `logs/latest.log`.

5. **Start a world.** ReShader installs its own shader pack, *Pumice*, into the `shaderpacks`
   folder on first start and selects it, so the world should be drawn with shaders right away.

6. **Add other shader packs** (optional). Put Iris/OptiFine-format packs as `.zip` files into
   the `shaderpacks` folder, or drop them onto the shader pack screen. Open that screen with
   `O`, pick a pack and press *Apply*. A pack's own settings are behind *Pack Settings...* on
   the same screen.

## Keys

| Key | Does |
|---|---|
| `O` | opens the shader pack screen |
| `K` | switches shaders on and off |
| `R` | reloads the current pack |

All three can be changed under *Options → Controls → Key Binds*. The shader pack screen is also
reached from Sodium's video settings and from Mod Menu.

## Coming from Iris

Remove Iris, add ReShader; nothing else has to move. Packs are read from the same
`shaderpacks` folder and their settings from the same `<pack>.txt` files, and on first start
ReShader takes over the pack that was selected in `config/iris.properties`.

## In a modpack

Replace the Iris jar in the pack's `mods` folder with ReShader's and make sure the game runs on
Vulkan (step 4). ReShader has been run with the
[Visually Cinematic](https://github.com/CaptinBanana/Visually-Cinematic) modpack this way.

## When something is wrong

- **The game does not start and names Iris:** remove Iris from `mods`.
- **The window freezes:** leave it frozen for half a minute before closing it. ReShader writes
  where the game is stuck to `logs/reshader-stall-<time>.txt`; attach that file and
  `logs/latest.log` to your report.
- **The window froze while changing size, going fullscreen or right at startup:** ReShader gives
  the game's wait for the graphics driver at that point a time limit. `boundedSurfaceWait=false`
  in `config/reshader.properties` switches that off, to compare.
- **AMD card, and the screen flashes, stays on the red loading screen or freezes at startup:**
  reset the driver's shader cache in AMD's Adrenalin software (graphics settings, "Reset Shader
  Cache") and start again. This is what cured it on the one machine that had it.
- **The screen flashes, stays black or keeps an old picture while the game seems to run:** let it
  run for a minute, close it and attach `logs/latest.log`; its `Display check` lines say what the
  game was showing. Starting windowed instead of fullscreen is worth a try, and so is
  `driverExclusiveFullscreen=false` in `config/reshader.properties` (Windows only, experimental),
  which asks the graphics driver not to take the screen over for itself in fullscreen.
- **To find out whether ReShader is involved at all:** set `safeMode=true` in
  `config/reshader.properties` and start the game. ReShader then changes nothing and loads no
  pack. Set it back to `false` afterwards.
- **No shaders, plain game:** press `K` (shaders may be off) and check with `O` that a pack is
  selected. If `K` says "Shaders need Vulkan", the game is running on OpenGL: do step 4 again.
  ReShader keeps shaders off on OpenGL, where packs cannot work and would leave the world empty. A pack shown as unavailable needs something the game's Vulkan renderer does not
  have (compute shaders, images, storage buffers); the screen says what.
- **Parts of the world look like the plain game:** a program of the pack did not compile and
  the game's own shader was used in its place. `logs/latest.log` has a line starting with
  `(ReShader)` for each, and the translated shaders are written to `logs/reshader`.
- **Another mod's things are not shaded as expected:** start the game with the JVM argument
  `-Dreshader.debug.pipelines=true` and look in the log for which pack program each of that
  mod's pipelines was given.

When you [open an issue](https://github.com/LachieLab/ReShader-Vulkan/issues), please attach
`logs/latest.log` (and any `logs/reshader-stall-….txt`), name the shader pack and its version, your GPU and driver, and the other
mods installed.

## Building it yourself

With JDK 25 installed:

```
git clone https://github.com/LachieLab/ReShader-Vulkan.git
cd ReShader-Vulkan
./gradlew build
```

The mod is written to `build/libs`, Pumice on its own to `build/shaderpacks/Pumice-<version>.zip`.
