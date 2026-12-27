<div align="center">
  <a href="https://github.com/yigit-guven/Vault-UI">
    <img src="https://raw.githubusercontent.com/yigit-guven/Vault-UI/363106241f88599aadba3ed16e624a2dd54202da/src/main/resources/logo.png" width="128">
  </a>
  <h1>Create: Vault UI</h1>
  <p><strong>A universal multi-version, cross-loader interface for Create's Item Vaults — powered by <a href="https://github.com/reveltechnologies/Create-Shared">Create: Shared</a> and <a href="https://github.com/reveltechnologies/Revel-Lib">Revel Lib</a>.</strong></p>
</div>

---

## Features

- **Authentic Create Style**: Built using Create's own Stock Keeper, Player Inventory, and pixel count font textures — zero duplicated Create assets.
- **Scrollable Interactive Slots**: Real interactive vault slots scaled to the actual vault size with mouse-wheel and draggable scrollbar scrolling.
- **QoL Item Transfers**: Left-click takes **1** item, Shift+click moves a full stack, and **Shift+hold/drag** rapidly multi-transfers items.
- **Stable Sorting & Live Search**: Sorts by item count descending on open, keeps slot positions stable while open, and supports live search with a persistent **Recipe Viewer Sync** button (Create's localized tooltips included).
- **Optional Create: Vibrant Vaults Integration**: Displays each vault's localized display name and selectively tints the ribbon, casing rails, bottom rim, title, and scrollbar to match the vault's dye color.
- **Smart Interaction Bypass**: Right-clicking a vault with funnels, chutes, packagers, stock links, wrenches, hoppers, pipes, or other vault blocks interacts normally instead of opening the UI.
- **Server Transfer Controls**: Configurable flags to prevent direct vault withdrawals or deposits.
- **Multi-Version & Cross-Loader**: Single universal Java 17 JAR targeting **Forge**, **NeoForge**, and **Fabric** via Create: Shared and Revel Lib.

---

## Requirements

- **Create**
- **[Create: Shared](https://github.com/reveltechnologies/Create-Shared)** (`1.0.0.2+`)
- **[Revel Lib](https://github.com/reveltechnologies/Revel-Lib)** (`1.0.1.1+`)
- *Optional:* **[Create: Vibrant Vaults](https://github.com/ZLT9/create-vibrant-vaults)**

## Usage

1. **Open UI**: Right-click any block of a Create Item Vault (or compatible Vibrant Vault).
2. **Attach / Expand**: Hold a vault block, funnel, chute, packager, wrench, or other logistics item while right-clicking (or sneak-click) to interact normally.
3. **Transfer Items**: Left-click to take **1** item, Shift+click to move a full stack, or hold **Shift + Left Mouse** and drag across slots to multi-transfer.
4. **Scroll & Search**: Scroll with the mouse wheel or drag the scrollbar when a vault exceeds 54 slots. Click the sync icon beside the search bar to cycle Recipe Viewer Sync modes (saved across vaults and restarts).

---

## Development

```bash
# Build universal common JAR
./gradlew buildCommon

# Launch a dev client with Create, Create Shared, Revel Lib, and Vault UI
./gradlew runclient neoforge 1.21.1
./gradlew runclient forge 1.20.1
./gradlew runclient fabric 1.21.1
```

---

## Links

- **Modrinth:** [vault-ui](https://modrinth.com/mod/vault-ui)
- **CurseForge:** [vault-ui](https://www.curseforge.com/minecraft/mc-mods/vault-ui)
- **Create: Shared:** [reveltechnologies/Create-Shared](https://github.com/reveltechnologies/Create-Shared)
- **Revel Lib:** [reveltechnologies/Revel-Lib](https://github.com/reveltechnologies/Revel-Lib)

Licensed under **LGPL-3.0-only**.
