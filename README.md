# Lumina Client v2.2.0 (Minecraft 26.4.1 Fabric)

A powerful, customizable **Minecraft 26.4.1** Fabric client featuring a modern ClickGUI, **Freecam**, long-range **StorageFinder** & **Stash Locator**, long-range **SpawnerFinder**, **SoundFinder** (acoustic player & base radar), persistent discovery memory, and a live directional radar HUD.

## What's New in v2.2.0 — Freecam Module

- **Smooth Noclip Camera (`Freecam` under `Visuals`)**:
  - Detach your camera and fly freely through walls and underground caves while your real player stays safely parked in place.
  - **2 Flight Modes:** `Creative` (flat WASD + Space/Shift vertical) and `Spectator` (WASD flies straight toward your crosshair pitch).
  - **Speed & Feel:** Customizable Horizontal Speed, Vertical Speed, Sprint Boost (up to 5x), and Glide Smoothness (0–90%).
  - **Cave Culling Bypass:** Automatically disables cave culling while flying through solid blocks so underground caves, dungeons, bases, and spawners render clearly.
  - **Safety & Awareness:** Blocks accidental attacks/interactions while scouting, auto-disables if you take damage, renders a customizable **Body Return Marker** (`BODY • 42m`), and shows live Freecam XYZ coordinates on the HUD.
  - Bind any key in the ClickGUI or toggle via `/lumina toggle freecam`.

## Core Modules

- **StorageFinder:** Long-range (up to 2048m with persistent unloaded-chunk memory) highlighter for Chests (double-chest merge), Shulker Boxes (optional dye color), Droppers, plus optional Dispensers, Hoppers, Ender Chests, Barrels, Furnaces, and Crafters — with automatic Stash beacons, 3D labels, and chat alerts.
- **SpawnerFinder:** Long-range Mob Spawner & Trial Spawner locator with sky beams, 3D mob labels, mob-type auto-coloring, 16-block activation ring, and discovery chat alerts.
- **SoundFinder:** Acoustic player & base radar with 3D sonar rings, base sound hotspots, loud global event alerts, and self-sound filtering.
- **HUD Overlay:** Minimal watermark + live Freecam coordinates + directional Nearest Locator compass (`↑ ↗ → ↘ ↓ ↙ ← ↖`).
- **ClickGUI (`Right Shift` or `/lumina`):** Modern 3-column interface with search, themes, HSV color pickers, sliders, keybinds, and auto-saved config.

## Installation

1. Install **Fabric Loader `0.20.1+`** and **Fabric API (`0.170.1+26.4.1`)** for **Minecraft `26.4.1`**.
2. Download `lumina-client-2.2.0.jar` from **Releases** and drop it into your `mods/` folder.
3. Press **Right Shift** (or type `/lumina` in chat) to open the ClickGUI.
