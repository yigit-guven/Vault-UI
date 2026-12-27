<div align="center">
  <a href="https://github.com/yigit-guven/Vault-UI">
    <img src="https://raw.githubusercontent.com/yigit-guven/Vault-UI/363106241f88599aadba3ed16e624a2dd54202da/src/main/resources/logo.png" width="128">
  </a>
  <h1>Create: Vault UI</h1>
  <p><strong>A Create-styled interactive UI for Create's Item Vaults.</strong></p>
</div>

---

## Features

- **Create-Styled Interface**: Designed with Create's own Stock Keeper, Player Inventory, and pixel count font textures so it feels right at home next to Create's other GUIs.
- **Scrollable Vault Inventory**: Opens a clean, interactive inventory sized to your vault with mouse-wheel and draggable scrollbar scrolling when a vault holds more than 54 slots.
- **Smooth Item Transfers**: Left-click to take **1** item, **Shift+click** to move a full stack, or hold **Shift + Left Mouse** and drag across slots to rapidly move multiple stacks.
- **Live Search & Recipe Viewer Sync**: Filter items instantly as you type, and cycle the sync button beside the search bar to link with JEI/EMI — your choice is saved across vaults and restarts.
- **Stable Sorting**: Automatically sorts by item count when you open a vault and keeps slot positions steady while you're using it (searches always update live).
- **Vibrant Vaults Support**: Automatically displays each vault's localized name and tints the ribbon, casing rails, bottom rim, title, and scrollbar to match **Create: Vibrant Vaults** dye colors while keeping the oak interior and player inventory natural.
- **Smart Right-Click Bypass**: Right-clicking a vault while holding funnels, chutes, packagers, stock links, wrenches, hoppers, pipes, or another vault interacts normally instead of opening the UI.
- **Server Config**: Optional server-side settings (`preventItemRetrieval`, `preventItemInsertion`) to restrict direct item transfers.

---

## Requirements

- **Create**
- **[Create: Shared](https://github.com/reveltechnologies/Create-Shared)** (`1.0.0.2+`)
- **[Revel Lib](https://github.com/reveltechnologies/Revel-Lib)** (`1.0.1.1+`)
- *Optional:* **[Create: Vibrant Vaults](https://github.com/ZLT9/create-vibrant-vaults)**

Supports **Forge**, **NeoForge**, and **Fabric**.

---

## Usage

1. **Open**: Right-click any block of a Create Item Vault (or compatible Vibrant Vault).
2. **Attach / Expand**: Hold a vault block, funnel, chute, packager, wrench, or logistics item while right-clicking (or sneak-click) to place or interact normally.
3. **Transfer**: Left-click to take **1**, **Shift+click** for a full stack, or **Shift+drag** to multi-transfer.
4. **Scroll & Search**: Use the mouse wheel or drag the scrollbar on large vaults. Click the sync icon beside the search bar to change Recipe Viewer Sync mode.

---

## Links

- **Modrinth:** [vault-ui](https://modrinth.com/mod/vault-ui)
- **CurseForge:** [vault-ui](https://www.curseforge.com/minecraft/mc-mods/vault-ui)
- **Issues:** [GitHub Issues](https://github.com/yigit-guven/Vault-UI/issues)
- **Author:** Yigit_Guven
- **License:** LGPL-3.0-only

<details>
<summary>Building from source</summary>

```bash
./gradlew build
./gradlew runclient neoforge 1.21.1
```

</details>
