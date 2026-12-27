# Lumina Client (Minecraft 26.4.1 Fabric)

A clean, customizable **Minecraft 26.4.1** Fabric client featuring a modern ClickGUI, **StorageFinder**, **SpawnerFinder**, and a minimal HUD overlay.

## Features

- **Modern ClickGUI (`Right Shift`)**
  - 3-column desktop-style layout with live search, category navigation, module cards, keybind chips, and a grouped settings inspector.
  - Interactive HSV color pickers (2D saturation/brightness square, hue bar, hex preview, and quick-preset swatches), sliders, animated pill toggles, and mode selectors.
  - 5 theme presets (`Obsidian`, `Midnight`, `Nord`, `Rose Pine`, `Slate`), custom accent color, panel opacity, and automatic config persistence (`config/lumina-client.json`).
- **StorageFinder**
  - Highlights **Chests** (with double-chest merging), **Shulker Boxes** (with optional Minecraft dye-color matching), and **Droppers**, plus optional Ender Chests and Barrels.
  - Render modes: `Both`, `Outline`, `Fill`, `Corners`, `Pulse`, `Flat`.
  - Color modes: `Per Type`, `Unified`, `Distance`, `Rainbow`.
  - Full control over outline opacity, fill opacity, line width, box inset, through-walls rendering, max range, and tracers.
- **SpawnerFinder**
  - Highlights **Mob Spawners** and **Trial Spawners**.
  - Render modes: `Both`, `Outline`, `Fill`, `Corners`, `Pulse`, `Beacon`.
  - Color modes: `Custom`, `Mob Type`, `Distance`, `Rainbow`.
  - Full control over outline/fill opacity, line width, box inset, through-walls rendering, 16-block activation ring, max range, and tracers.

## Installation

1. Install **Fabric Loader `0.20.1+`** for **Minecraft `26.4.1`**.
2. Install **Fabric API** for `26.4.1` (`0.170.1+26.4.1`).
3. Download `lumina-client-1.0.0.jar` from the **Releases** tab and place it in your `mods/` folder.
4. Launch Minecraft and press **Right Shift** to open the ClickGUI (rebindable under **Options → Controls → Lumina Client**).

## Building from Source

Requires **JDK 25+**:

```powershell
.\gradlew.bat build
```

The built JAR is written to `build/libs/lumina-client-1.0.0.jar`.
