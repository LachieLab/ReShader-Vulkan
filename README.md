# ReShader

A shader pack loader for Minecraft Java 26.3+ that runs on the game's Vulkan backend.

ReShader loads Iris/OptiFine-format shader packs and drives them through Mojang's
RenderPearl rendering API, so it works on the Vulkan backend (where Iris cannot run)
and alongside Sodium.

Status: early development.

This project is not affiliated with Iris, Sodium, OptiFine or Complementary.

## Building

Requires JDK 25.

```
./gradlew build
```

## License

LGPL-3.0-only. See `LICENSE`.
