# Lumina Client v2.5.0 (Minecraft 26.4.1 Fabric)

A powerful, customizable **Minecraft 26.4.1** Fabric client featuring a modern ClickGUI, **BaseFinder** (underground base detector from above ground), **StorageFinder** with Above-Ground Surface Locator, **SpawnerFinder**, **SoundFinder**, **Freecam** with Underground Vision, persistent discovery memory, and a live directional radar HUD.

## What's New in v2.5.0 — BaseFinder Module

- **Underground Base Detection From Above Ground (`BaseFinder`):**
  - Analyzes underground chunks for player-made base clues across both **Block Entities** (Beacons, Shulkers, Enchanting Tables, Ender Chests, Conduits, Crafters, Jukeboxes, Chiseled Bookshelves, Brewing Stands, Comparators, Hoppers, Furnaces, Signs, Campfires, Chests, Barrels, Droppers, Dispensers) AND fast palette-filtered **Signature Blocks** (Beds, Crafting Tables, Anvils, Nether Portals, Grindstones, Smithing Tables, Looms, Stonecutters, Pistons, Observers, Redstone Lamps, Respawn Anchors, Lodestones, Farmland, Nether Wart).
  - **Natural Structure Filtering:** Automatically discounts vanilla dungeon & trial-chamber chests unless player-exclusive blocks are present.
  - **Confidence Tiers (`Possible` / `Likely` / `Confirmed`):** Clusters underground clues within 24 blocks, scores each candidate, and summarizes the exact evidence found (e.g., `Shulker x3, Furnace x2, Portal`).
  - **Above-Ground Visual Markers:** Draws concentric **Surface Bullseye Rings** right on the terrain above the suspected base, **Sky-Piercing Beams** rising straight from underground through the surface, an optional **Underground Footprint Box**, and 2-line floating **Surface Evidence Tags** (`▼ CONFIRMED BASE [64m deep] • 145m` + clue summary).
  - Integrated into the top-left **Nearest Locator** HUD radar, chat discovery alerts, persistent unloaded-chunk memory (up to 2048m), and `/lumina toggle basefinder` / `/lumina nearest` / `/lumina clear`.

## Installation

1. Install **Fabric Loader `0.20.1+`** and **Fabric API (`0.170.1+26.4.1`)** for **Minecraft `26.4.1`**.
2. Download `lumina-client-2.5.0.jar` from **Releases** and drop it into your `mods/` folder.
3. Press **Right Shift** (or type `/lumina` in chat) to open the ClickGUI.
