# Vlown (Fabric 26.4)

Toon water with three-band animated shore foam that reacts to waves (wakes and splashes push, fuse and shift it), procedural swim waves from players, mobs and boats that blend into the water with animated foam lines on the edges of the V, spray particles when something moves fast, foam collar and wake, shaded with a screen-space Bayer dither, swaying leaves, plants, vines, hanging lanterns, signs and bells that bend downwind, breeze lines, and Ghibli clouds (large cumulus clouds ray-marched from a smooth noise field (merged domes, billow noise, frayed edges), pixelated by the Pixel grid setting with smooth-banded shading that follows the sun or moon; amount, size, ray step, pixel grid, band count and smoothness are adjustable under Clouds).

- Press **O** to open settings. Water and leaf changes apply when the screen closes.
- Ghibli clouds replace vanilla clouds (set clouds to Fancy or Fast in video settings); they assume the vanilla 256x256 clouds.png.
- Requires Fabric API. Works with or without Sodium 0.9.4.
- Iris shader packs replace the terrain shaders, so water and leaf effects do not show while one is active.
- `assets/vlown/shaders/blocks/sodium_terrain.*` are modified from Sodium's `block_layer_opaque` shaders (Polyform Shield 1.0.0).
- UI sprites come from an OreUI recreation resource pack; check its license before redistributing.

Build: `./gradlew build` (Java 25).
