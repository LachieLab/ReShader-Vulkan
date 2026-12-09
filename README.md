# ReShader

A shader pack loader for Minecraft Java 26.3+ that runs on the game's Vulkan backend.

ReShader loads Iris/OptiFine-format shader packs and drives them through Mojang's
RenderPearl rendering API, so it works on the Vulkan backend (where Iris cannot run)
and alongside Sodium.

Status: early development.

This project is not affiliated with Iris, Sodium, OptiFine or Complementary.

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

Sodium is supported (terrain is drawn by Sodium, shaded by the pack).

## Development

`-Dreshader.debug.pipelines=true` logs which pack program every pipeline is routed to, which is
the first thing to look at when another mod's geometry is not shaded as expected.

## Building

Requires JDK 25.

```
./gradlew build
```

## License

LGPL-3.0-only. See `LICENSE`.
