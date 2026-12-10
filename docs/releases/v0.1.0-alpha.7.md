Seventh alpha. It fixes reflections and sunlight that swayed and jumped while walking. Everything from [0.1.0-alpha.6](https://github.com/LachieLab/ReShader-Vulkan/blob/main/docs/releases/v0.1.0-alpha.6.md) is included.

**This is an alpha.** It has been run on a software Vulkan driver and on one NVIDIA card, and has been started on one AMD card. Please [report problems](https://github.com/LachieLab/ReShader-Vulkan/issues) with your `logs/latest.log`.

## Fixed

- **Reflections, shadows and sunlight no longer bounce while the player walks**, with every pack. The game puts the sway of walking (and the tilt of being hurt, and the warp of nausea) into its projection matrix. ReShader handed that matrix to packs as `gbufferProjection`, and packs take it for a plain perspective projection: most read single numbers out of it to work out where a pixel is in the world. With the sway in it those positions were off by a different amount every frame, which showed wherever a pack looks something up by position: water reflections, shadows, light shafts. The sway is now part of `gbufferModelView`, where the pack format has it, and the projection is plain. What is drawn where on the screen is unchanged.

## The startup problem on AMD cards ([issue 1](https://github.com/LachieLab/ReShader-Vulkan/issues/1))

The reporter got the game to start by **resetting the shader cache in AMD's Adrenalin software** (graphics settings, "Reset Shader Cache"). If the screen flashes, stays on the red loading screen or freezes at startup on an AMD card and the log shows nothing wrong, try that first. The write-up is in [docs/issues](https://github.com/LachieLab/ReShader-Vulkan/blob/main/docs/issues/0001-startup-freeze-amd-vulkan.md).

## Install

Replace the old ReShader jar in `mods` with `reshader-0.1.0-alpha.7+mc26.3.jar`. Full instructions: [docs/INSTALL.md](https://github.com/LachieLab/ReShader-Vulkan/blob/main/docs/INSTALL.md)
