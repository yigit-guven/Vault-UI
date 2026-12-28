<div align="center">
  <img src="https://raw.githubusercontent.com/yigit-guven/Vault-UI/363106241f88599aadba3ed16e624a2dd54202da/src/main/resources/logo.png" width="128">
  <h1>Create: Vault UI</h1>
  <p>Right-click a Create Item Vault to open its inventory.</p>
</div>

## What it does

- Keeps Create's authentic Stock Keeper style (curled parchment ribbon, gray-iron frame, untouched player inventory, Lock button, scrollbar, and bitmap count font), re-themed to Create's Item Vault blue-slate palette.
- Shows real, scrollable slots based on the vault's size (mouse wheel or scrollbar).
- **Empty cursor:** **Left-click** takes `1` item, **Right-click** takes half a stack, **Middle-click** grabs a stack.
- **Holding an item:** **Left-click** any vault slot to deposit the whole stack, **Right-click** to deposit `1` (even when all visible slots are full).
- **Shift+click** moves a full stack to/from inventory, **Shift+double-click** takes/deposits all matching, and **Shift+drag** moves across slots.
- **Quick Stack** toolbar button deposits matching items from your main inventory (leaving your hotbar alone).
- Preserves full item data (enchantments, durability, custom names, potions, shulkers, and modded components).
- Search bar matches item names, mod IDs, and enchantments/components; **right-click** to clear. Syncs with JEI/EMI (mode saved per player).
- Client config in the Mods menu: sort order (`Number` or `Alphabetic`), `groupSameItems` (combines identical items into single `> 64` slots by default), and **UI Style** submenu (`Default` Create Item Vault UI or `Legacy` UI with `Light` / `Dark` theme).
- Server config options: `preventItemRetrieval`, `preventItemInsertion`, and optional Vault Locking (`enableVaultLocking`, off by default — adds Create's lock button to prevent other players from opening locked vaults).
- Sorts by item count when opened and keeps slots in place while open (search still updates live).
- Supports **Create: Vibrant Vaults**: uses each vault's block name and tints the vault interior plates, slots, and toolbar button bases while keeping the outer Create frame and player inventory natural.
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
