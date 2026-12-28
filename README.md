# Lumina Client v2.1.0 (Minecraft 26.4.1 Fabric)

A powerful, customizable **Minecraft 26.4.1** Fabric client featuring a modern ClickGUI, long-range **StorageFinder** & **Stash Locator**, long-range **SpawnerFinder**, **SoundFinder** (acoustic player & base radar), persistent discovery memory, and a live directional radar HUD.

## What's New in v2.1.0 — SoundFinder Module

- **Acoustic Player & Base Detection (`SoundFinder`)**:
  - Hooks directly into Minecraft 26.4.1's `SoundManager` (`SoundEventListener`) to capture 3D world coordinates of incoming sounds with smart self-sound filtering.
  - **Player Sounds:** Footsteps, mining/placing, combat, bows/crossbows, eating/drinking, swimming, Elytra, firework rockets, ender pearls, and more.
  - **Base & Redstone Sounds:** Chests, shulkers, doors/gates, pistons, droppers/dispensers, portals, beacons, furnaces, anvils, crafters, enchanting/brewing, minecarts, and sculk sensors.
  - **Loud & Global Events:** Explosions, TNT, lightning/thunder, Withers, Ender Dragons, raids, end portals, and trial vaults.
  - **Optional Mob & Villager Farm Detection:** Villager trading halls, iron golems, and farm animals.
- **Persistent Base Sound Hotspots:** Clusters repeated base sounds within 24 blocks into a persistent **Sound Base** marker with a sky beam, 3D label (`SOUND BASE (5x) • 140m`), HUD radar tracking, and chat alert.
- **5 Visual Render Modes:** `Sonar` (animated expanding 3D radar rings), `Both`, `Box`, `Beacon`, and `Pulse` — with full color, outline/fill opacity, line width, ping duration, tracers, and through-walls customization.

## Core Modules

- **StorageFinder:** Long-range (up to 2048m with persistent unloaded-chunk memory) highlighter for Chests (double-chest merge), Shulker Boxes (optional dye color), Droppers, plus optional Dispensers, Hoppers, Ender Chests, Barrels, Furnaces, and Crafters — with automatic Stash beacons, 3D labels, and chat alerts.
- **SpawnerFinder:** Long-range Mob Spawner & Trial Spawner locator with sky beams, 3D mob labels, mob-type auto-coloring, 16-block activation ring, and discovery chat alerts.
- **HUD Overlay:** Minimal watermark + live directional Nearest Locator compass (`↑ ↗ → ↘ ↓ ↙ ← ↖`) tracking the nearest Stash, Storage, Spawner, Sound Base, and Sound Ping.
- **ClickGUI (`Right Shift` or `/lumina`):** Modern 3-column interface with search, themes, HSV color pickers, sliders, keybinds, and auto-saved config.

## Installation

1. Install **Fabric Loader `0.20.1+`** and **Fabric API (`0.170.1+26.4.1`)** for **Minecraft `26.4.1`**.
2. Download `lumina-client-2.1.0.jar` from **Releases** and drop it into your `mods/` folder.
3. Press **Right Shift** (or type `/lumina` in chat) to open the ClickGUI.
