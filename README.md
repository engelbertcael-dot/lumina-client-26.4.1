# Lumina Client v2.0.0 (Minecraft 26.4.1 Fabric)

A powerful, customizable **Minecraft 26.4.1** Fabric client featuring a modern ClickGUI, long-range **StorageFinder** & **Stash Locator**, long-range **SpawnerFinder**, persistent discovery memory, and a live directional radar HUD.

## What's New in v2.0.0

- **Much Longer Range (Up to 2048 Blocks + Full View-Distance Chunk Scanning):**
  - Hooks directly into chunk load events across your entire render distance (up to 48 chunks / 768m live).
  - **Persistent Discovery Memory (`Remember Unloaded`):** Automatically remembers discovered chests, shulkers, droppers, stashes, and spawners even after chunks unload behind you, letting you track them from up to **2048 blocks away**.
  - **Distance Boost (`Distance Scaling`):** Automatically scales distant outlines and strokes so small 1x1 targets remain easy to see hundreds of blocks away.
- **Long-Range Visual Locators:**
  - **Sky Beams:** Tall vertical beacons (up to 192m high) above spawners, stashes, and storage blocks.
  - **3D Distance & Mob Labels:** Floating tags in-world showing block/mob type and distance (e.g. `Skeleton Spawner 240m`, `STASH (14) • 310m`).
  - **Automatic Stash Detection & Chat Alerts:** Groups clusters of storage blocks into labeled Stashes and prints coordinates in chat when new spawners or stashes are found.
  - **Nearest-Target Directional Radar HUD:** Live compass arrows (`↑ ↗ → ↘ ↓ ↙ ← ↖`), distance, elevation (`▲/▼`), and XYZ coordinates for the closest Storage, Stash, and Spawner.
- **More Storage Types:** Chests (with double-chest merge), Shulker Boxes (with optional dye-color matching), Droppers, plus optional Dispensers, Hoppers, Ender Chests, Barrels, Furnaces, and Crafters.
- **Bulletproof ClickGUI Opening:** Fixed Right Shift detection with a direct keyboard fallback plus `/lumina` client commands (`/lumina`, `/lumina nearest`, `/lumina clear`, `/lumina toggle storagefinder|spawnerfinder|hud`).

## Installation

1. Install **Fabric Loader `0.20.1+`** for **Minecraft `26.4.1`**.
2. Install **Fabric API** for `26.4.1` (`0.170.1+26.4.1`).
3. Download `lumina-client-2.0.0.jar` from the **Releases** tab and place it in your `mods/` folder.
4. Launch Minecraft and press **Right Shift** (or type `/lumina` in chat) to open the ClickGUI.

## Building from Source

Requires **JDK 25+**:

```powershell
.\gradlew.bat build
```

The built JAR is written to `build/libs/lumina-client-2.0.0.jar`.
