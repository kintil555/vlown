# Vlown (Fabric 26.4)

Toon water with three-band animated shore foam that reacts to waves (wakes and splashes push, fuse and shift it), procedural swim waves from players, mobs and boats that blend into the water with animated foam lines on the edges of the V, spray particles when something moves fast, foam collar and wake, shaded with a screen-space Bayer dither, swaying leaves, plants, vines, hanging lanterns, signs and bells that bend downwind, breeze lines, biome-coloured foam, sky, fog and haze, drifting ground fog in deserts, swamps, mangrove swamps and pale gardens that parts around the player, and Ghibli clouds (large separate blocky cube-built clouds (several domes of different heights, lumpy edges) with smooth-banded shading that follows the sun or moon; amount, size, cube size, band count and smoothness are adjustable under Clouds).

- Foam takes the colour of the biome's water. The sky is pulled towards the biome colour (brighter than vanilla, still with white towards the horizon), and the fog and haze follow it. Settings: Biome color.
- Ground fog lies low over the ground in desert, swamp, mangrove swamp and pale garden. It is sparse, soft and volumetric with its transparency dithered by the screen-space Bayer pattern (Dither size), wanders in changing directions, and opens up around the player and closes again behind. Settings: Ground fog. It is drawn on terrain only, so entities inside it are not fogged.
- The simulated wave window is 14 blocks wide (was 15). With the fog and glow editor data the Globals uniform block is about 20 KB (desktop GPUs allow 64 KB).
- Smooth depth-aware bloom around bright blocks (light 10 and up: lanterns, lava, sea lanterns, froglights, glowstone, torches) and on the glowing details of magma, amethyst, sculk blocks, crying obsidian; icicles and ice crystals only shimmer faintly. Settings: Bloom.
- Press **O** to open settings. Water and leaf changes apply when the screen closes.
- Ghibli clouds replace vanilla clouds (set clouds to Fancy or Fast in video settings); they assume the vanilla 256x256 clouds.png.
- Requires Fabric API. Works with or without Sodium 0.9.4.
- Iris shader packs replace the terrain shaders, so water and leaf effects do not show while one is active.
- `assets/vlown/shaders/blocks/sodium_terrain.*` are modified from Sodium's `block_layer_opaque` shaders (Polyform Shield 1.0.0).
- UI sprites come from an OreUI recreation resource pack (MIT, tmc249); the pack has no font, so the standard Minecraft font is kept.
- **Experimental Ore UI engine**: install [MCEF Modern](https://modrinth.com/mod/mcef-modern) (Chromium), open **Experimental** in the settings and turn on *Ore UI engine*. Pressing **O** then opens the settings as a web page built with [react-facet](https://github.com/Mojang/ore-ui) (the Ore UI state and renderer packages), shown by Chromium inside the game. The page is served from a loopback-only HTTP server with a random per-session token. MCEF downloads its native Chromium bundle on first use. The glow editor is only in the standard screen. Without MCEF the standard screen opens. Rebuild the page with `cd oreui-web && npm install && npm run build` (output goes to `assets/vlown/oreui`).

Build: `./gradlew build` (Java 25).

## Glow editor

Press `O`, open **Bloom**, then **Open configuration**. Search a block, paint the glowing pixels of its textures (left click paints, right click erases, scroll changes the brush size) and set intensity, threshold, radius, depth (visible distance) and glow in the dark. Intensity goes in steps of 0.25. A bundled preset (ores, sculk, amethyst, lamps, fire openings and more) is added once on load. Masks are 16 x 16 per texture, up to 64 textures; a texture with nothing painted keeps the built-in glow. Blocks that share a texture share its glow.
