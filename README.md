# Vlown (Fabric 26.4)

Toon water with three-band shore foam (wide, half, hairline), light bands, swim waves/foam/wake, shaded with a screen-space Bayer dither, swaying leaves, breeze lines.

- Press **O** to open settings. Water and leaf changes apply when the screen closes.
- Requires Fabric API. Works with or without Sodium 0.9.4.
- Iris shader packs replace the terrain shaders, so water and leaf effects do not show while one is active.
- `assets/vlown/shaders/blocks/sodium_terrain.*` are modified from Sodium's `block_layer_opaque` shaders (Polyform Shield 1.0.0).
- UI sprites come from an OreUI recreation resource pack; check its license before redistributing.

Build: `./gradlew build` (Java 25).
