## [2.0.6] - 2026-12-30

### Fixed
- **Prevent Off-Hand & Main-Hand Item Use on Vault Click**: Cancels client-side and off-hand `BlockInteractEvent`s when opening a Vault so held items (such as fireworks, food, blocks, or ender pearls) no longer activate alongside opening the Vault UI.
- **Open Vault UI for Interacting Player**: Uses `player.openScreen(...)` (Revel Lib `1.0.1.6`) instead of `world.openScreen(...)` so multiplayer right-clicks always open the UI for the player who clicked instead of the nearest player.

## [2.0.5] - 2026-12-29

### Fixed
- **Zero Data Loss & Native `IItemHandler` Vault Access**: Switched container interactions to native `IItemHandler` access (via Revel Lib `1.0.1.5` and Create: Shared `1.0.0.5`) so modded items, enchantments, durability, and NBT/component variants never merge incorrectly or lose/reset their data.
- **Create-Style Native `InventorySummary` Grouping**: Replaced custom `64+` server slot merging with Create's exact `InventorySummary` / `BigItemStack` grouping algorithm (`ItemStack.isSameItemSameComponents`) over native `IItemHandler`, keeping all container stacks legal (`<= maxStackSize`) while showing full-vault totals.
- **Single-Stack Shift+Click, Shift+Drag & Open Flash**: Single Shift+Click on grouped `>64` slots now moves exactly 1 stack (Shift+Double-Click still moves all possible stacks); Shift+Drag routes cleanly through `slotClicked` with zero disappearing-slot desync; and `revel_summary_counts` is included on the initial `openMenu` packet to eliminate the 1–2 frame `64` flash on open.

### Changed
- **Generic `ScreenHandler.onSlotClick(SlotClickContext)` Migration**: Moved all Vault UI click rules (Default and Legacy) out of Revel Lib flags into `VaultScreenHandler.onSlotClick`, explicitly opted into `revel_shift_double_click` and `revel_shift_drag`, and updated Default UI empty-cursor clicks to match vanilla (left-click takes the slot capped at 1 stack; right-click takes half a stack).

## [2.0.4] - 2026-12-28

### Fixed
- **Legacy UI Slot Sync & Misalignment**: `writeSyncData` now includes authoritative `totalSlots` and vault metadata (`totalItems`, `capacity`, `occupied`, `color`, `lockEnabled`, `locked`) synchronously on menu open, preventing the client from defaulting to `54` slots and shifting player inventory items into the vault grid.
- **Legacy UI Layout & Client Flag Preservation**: Requires Revel Lib `1.0.1.4` so client-only Legacy UI layout/style flags (`revel_player_inv_x`, `revel_player_inv_y`, `revel_hotbar_y`, `revel_inv_label_y`, `revel_slot_style`, `revel_panel_bezel`, `revel_flat_progress_bar`, `revel_bulk_slot_clicks`) are merged cleanly on top of server sync packets and honored for 3D player inventory/hotbar slots.
- **Legacy Search Box Visibility**: Adjusted the Legacy search field to `y = 3, height = 13` so it keeps its crisp visible border and readable text instead of triggering borderless white-text mode.
- **Legacy Server-Side Sort & Bulk Click Sync**: Added `SessionState.useLegacySort` so clicking the Legacy sort button (`# / E / A / M`) also sorts properly on the server, and updated bulk clicks to refresh and sync slots cleanly.

## [2.0.3] - 2026-12-28

### Fixed
- **Enchantment, Durability & Component Loss**: Requires Revel Lib `1.0.1.3` and Create: Shared `1.0.0.4` with full lossless `DataComponentPatch` round-trip preservation so enchantments, stored enchantments, durability, custom names, potions, shulker contents, and modded item components are never stripped inside Item Vaults. Fixed `VaultAggregator` to group and extract stacks by both item ID and component data.
- **EMI / JEI Bottom Search Bar Overlap**: Compacted the Default Vault UI height from `262px` down to `248px` (keeping all 6 full rows / 54 slots and Create's untouched `176×100` player inventory) and enabled automatic recipe-viewer bottom-margin clearance so the player hotbar stays completely accessible above EMI/JEI search bars.
- **Easy Item Deposit / Putting Items Back**: Enabled direct backing-vault insertion when left-clicking (deposits whole cursor stack), right-clicking (deposits `1`), or Shift+clicking from the player inventory—even when all visible vault slots are full or a search filter is active. Removed the accidental take-more-on-left-click behavior while holding a cursor stack and hardened chunked insertion for unstackable items.
- **Grouped Slot Safety**: Added defense-in-depth so oversized (`> 64`) grouped slots are never accidentally wiped during slot replacement.

### Changed
- **Create Item Vault Palette Redesign**: Kept Create's authentic `stock_keeper.png` layout (curled parchment ribbon, weathered gray-iron outer frame and beveled bottom rim, magnifying glass, scrollbar thumb, bitmap count font) and untouched `player_inventory.png`, re-theming the interior, recessed search bar, slots, JEI/EMI sync icons, Quick Stack icon, and Lock/Unlock button to Create's Item Vault blue-slate palette. Vibrant Vaults dye variants tint only the interior vault plates, search bar, slots, and button bases while keeping the outer Create frame and player inventory natural.

### Added
- **Quick Stack Matching Button**: Added a Quick Stack toolbar button (hidden when `preventItemInsertion` is enabled) that deposits matching items from your main inventory into the vault while leaving your hotbar untouched.
- **Component-Aware Search & Search UX**: Searching now also matches item component data (e.g. enchantment names like `mending` or `silk touch`), right-clicking the search box clears it, and clicking outside unfocuses it so `E` immediately closes the screen.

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