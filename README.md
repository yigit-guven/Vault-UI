<div align="center">
  <img src="https://raw.githubusercontent.com/yigit-guven/Vault-UI/363106241f88599aadba3ed16e624a2dd54202da/src/main/resources/logo.png" width="128">
  <h1>Create: Vault UI</h1>
  <p>Right-click a Create Item Vault to open its inventory.</p>
</div>

## What it does

- Uses Create's own Stock Keeper, player inventory, and count font textures.
- Shows real, scrollable slots based on the vault's size (mouse wheel or scrollbar).
- **Left-click** takes 1 item. **Right-click** takes half a stack. **Middle-click** grabs a stack. **Shift+click** moves a stack to inventory. **Shift+double-click** takes/deposits all. **Shift+drag** moves across slots.
- Client config in the Mods menu: sort order (`Number` or `Alphabetic`), `groupSameItems` (combines identical items into single `> 64` slots by default), and **UI Style** submenu (`Default` Create-styled UI or `Legacy` UI with `Light` / `Dark` theme).
- Server config options: `preventItemRetrieval`, `preventItemInsertion`, and optional Vault Locking (`enableVaultLocking`, off by default — adds Create's lock button to prevent other players from opening locked vaults).
- Search bar with Recipe Viewer sync button (mode is saved per player).
- Sorts by item count when opened and keeps slots in place while open (search still updates live).
- Supports **Create: Vibrant Vaults**: uses each vault's block name and colors the frame trim and ribbon.
- Skips opening the UI when holding funnels, chutes, packagers, wrenches, pipes, hoppers, or another vault.

## Requires

- [Create](https://modrinth.com/mod/create)
- [Create: Shared](https://modrinth.com/mod/create-shared)
- [Revel Lib](https://github.com/reveltechnologies/Revel-Lib)
- *Optional:* [Create: Vibrant Vaults](https://modrinth.com/mod/create-vibrant-vaults)

## Links

- [Modrinth](https://modrinth.com/mod/vault-ui)
- [CurseForge](https://www.curseforge.com/minecraft/mc-mods/vault-ui)
- [Issues](https://github.com/yigit-guven/Vault-UI/issues)

Author: `Yigit_Guven` | License: `LGPL-3.0-only`
