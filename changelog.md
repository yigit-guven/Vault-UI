## [2.0.2] - 2026-12-27

### Added
- **New Mods-Menu Config**: Replaced the old config with a clean config screen clickable from the Mods menu (via Revel Lib's `RevelConfigScreen`), featuring:
  - `itemOrder`: `NUMBER` (default, highest count first) or `ALPHABETIC` (A–Z).
  - `groupSameItems`: `true` by default — combines identical items into a single slot with counts above 64. Disable to show each vault slot separately.
  - **UI Style Submenu**: Choose between `Default` (Create-styled) UI or `Legacy` UI (exact classic `210×222` layout with 2px vanilla bezel, 3D recessed slots, `#`/`E`/`A`/`M` sort button, scaled `PAGE` box, flat bordered fullness bar with rich breakdown tooltip, compact scaled `k`/`M` counts, and original click controls: left-click takes a stack, right-click takes `1`). When `Legacy` is selected, a `Legacy Theme` (`Light` / `Dark`) option appears.
- **Optional Vault Locking**: Added server config `enableVaultLocking` (default `false`). When enabled, shows Create's Stock Keeper lock/unlock button so players can lock vaults (across the entire multiblock) and block other players from opening them with Create's localized hotbar message.
- **Inventory QoL Controls**: Added Middle-click to take a full stack to the cursor, Shift+click instant stack transfer to the player inventory, Shift+double-click to take or deposit all matching items, and Ctrl+Q capping drops at one stack.

### Fixed
- **Recipe Viewer Search Sync**: Fixed JEI/EMI search synchronization across all 4 sync modes by upgrading to Revel Lib `1.0.1.2`.
- **Item Loss on `> 64` Stacking**: Fixed identical items disappearing when stacking past 64 in combined vault slots via live-stack writeback and chunked vault insertion.

### Changed
- **Create: Shared UI Helpers**: Switched to `Create: Shared` `1.0.0.3`'s `CreateGui` helpers for Stock Keeper textures, bitmap count font, recipe viewer sync button, lock button, slot backgrounds, scrollbar thumb, and localized tooltips.
- **Dev Client**: Added optional JEI (+ `mezz_config`) auto-staging to `create-shared-runclient.gradle` for testing recipe viewer sync.

## [2.0.1] - 2026-12-27

### Added
- **Create: Vibrant Vaults Support**: Added `create_vibrant_vaults` as an optional dependency (with automatic `runclient` staging) and selective accent-tinted UI variants painting the title ribbon, outer casing rails, bottom rim, title text, and scrollbar while keeping the oak interior, slots, and player inventory natural.
- **Dynamic Localized Titles**: Displays each vault block's localized Minecraft display name instead of a hardcoded `"Item Vault"` label.
- **Persistent Recipe Viewer Sync**: Saved the Create Stock Keeper sync mode per player across all vaults and game restarts (`config/vault_ui-client.properties`) with Create's own localized tooltip descriptions.
- **Create Visuals & Animations**: Added Create's custom pixel count font (`0123456789.KMB`), 180 ms slot click bounce animation, and right-click hand swing animation.
- **Scrolling & Inventory QoL**: Replaced pagination with mouse-wheel + draggable scrollbar scrolling (disabled when not needed), dynamic slot count matching real vault capacity, single-click takes `1`, Shift+click moves full stacks, and Shift+hold/drag multi-transfers items.
- **Stable Open-Instance Ordering**: Sorts vault slots by item count descending on open, keeps positions frozen while open (search remains live and exempt), and appends newly inserted items after the last occupied slot.
- **Smart Interaction Bypass**: Right-clicking with vault-interacting items (funnels, chutes, packagers, stock links, frogports, display links, wrenches, hoppers, pipes, cables, etc.) performs the normal interaction instead of opening the Vault UI.

### Changed
- **Author & Dependencies**: Changed author to `Yigit_Guven`; updated dependencies to Revel Lib `1.0.1.1` and Create: Shared `1.0.0.2`.

## [2.0.0] - 2026-12-27

### Added
- Rebuilt Create: Vault UI as a single universal Java 17 mod powered by **Create: Shared** and **Revel Lib**, styled using Create's own built-in Stock Keeper, Player Inventory, and widget textures.

## [1.0.0-beta10] - 2026-07-18

### Added
- **Server Configuration**: Added server-side configuration options (`preventItemRetrieval`, `preventItemInsertion`) that only operators can modify, which prevent players from retrieving items from or inserting items into the vault interface directly.

### Fixed
- **Log Spam**: Removed debug log messages that were spamming the server console on every block interaction.
- **Server Crash**: Fixed a server crash (`Cannot encode empty ItemStack`) that occurred when attempting to save the vault sorting data with an empty or invalid item.