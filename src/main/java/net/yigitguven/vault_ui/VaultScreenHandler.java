package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.BlockPos;
import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.Vec3;
import com.reveltechnologies.revel_lib.api.data.DataTag;
import com.reveltechnologies.revel_lib.api.inventory.ItemInventory;
import com.reveltechnologies.revel_lib.api.item.ItemStackData;
import com.reveltechnologies.revel_lib.api.network.NetworkService;
import com.reveltechnologies.revel_lib.api.ui.ButtonWidget;
import com.reveltechnologies.revel_lib.api.ui.LabelWidget;
import com.reveltechnologies.revel_lib.api.ui.PanelWidget;
import com.reveltechnologies.revel_lib.api.ui.ProgressBarWidget;
import com.reveltechnologies.revel_lib.api.ui.ScreenHandler;
import com.reveltechnologies.revel_lib.api.ui.ScreenSettings;
import com.reveltechnologies.revel_lib.api.ui.SlotWidget;
import com.reveltechnologies.revel_lib.api.ui.TextFieldWidget;
import com.reveltechnologies.revel_lib.api.ui.TextureWidget;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import com.reveltechnologies.revel_lib.api.world.WorldAccess;
import net.yigitguven.create_shared.api.CreateWorldService;
import net.yigitguven.create_shared.api.storage.VaultAccess;
import net.yigitguven.create_shared.api.ui.CreateGui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-loader Revel Lib {@link ScreenHandler} providing a Create-styled, scrollable,
 * fully interactive Item Vault container UI using Create's own built-in GUI textures.
 */
public final class VaultScreenHandler implements ScreenHandler {
    public static final int COLUMNS = 9;
    public static final int ROWS = 6;
    public static final int PAGE_SIZE = COLUMNS * ROWS;

    private static final ResourceId VAULT_UI_TEXTURE =
            ResourceId.of(VaultUiMod.MOD_ID, "textures/gui/vault_ui.png");
    private static final String ACTION_SEARCH = "search";
    private static final String ACTION_JEI_SYNC = "jei_sync";
    private static final String ACTION_DEPOSIT_MATCHING = "deposit_matching";
    private static final String ACTION_TOGGLE_LOCK = "toggle_lock";
    private static final String ACTION_PREV_PAGE = "prev_page";
    private static final String ACTION_NEXT_PAGE = "next_page";
    private static final String ACTION_SORT = "sort";

    private static final String TAG_POS = "pos";
    private static final String TAG_SCROLL_ROW = "scrollRow";
    private static final String TAG_SEARCH = "search";
    private static final String TAG_JEI_SYNC = "jeiSync";
    private static final String TAG_SORT = "sort";
    private static final String TAG_TOTAL_SLOTS = "totalSlots";
    private static final String TAG_TOTAL_ITEMS = "totalItems";
    private static final String TAG_CAPACITY = "capacity";
    private static final String TAG_OCCUPIED = "occupied";
    private static final String TAG_COLOR = "color";
    private static final String TAG_LOCK_ENABLED = "lockEnabled";
    private static final String TAG_LOCKED = "locked";

    private static final Map<BlockPos, SessionState> SERVER_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, SessionState> CLIENT_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, DataTag> CLIENT_SNAPSHOTS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Map<ItemKey, Long>> LAST_EDITED_TIMES = new ConcurrentHashMap<>();

    // Player-wide saved recipe viewer sync preference (separate client/server fields avoid double-stepping in singleplayer)
    private static volatile int clientJeiSyncMode = VaultConfig.getSavedJeiSyncMode();
    private static volatile int serverJeiSyncMode = VaultConfig.getSavedJeiSyncMode();
    private static volatile VaultSortMode clientLegacySortMode = VaultConfig.getSavedLegacySortMode();
    private static volatile VaultSortMode serverLegacySortMode = VaultConfig.getSavedLegacySortMode();

    private record ItemKey(ResourceId itemId, Map<String, Object> dataMap, DataTag dataCopy) {
        static ItemKey of(ItemStackData stack) {
            DataTag copy = (stack.data() == null || stack.data().isEmpty()) ? new DataTag() : stack.data().copy();
            return new ItemKey(stack.itemId(), Map.copyOf(copy.asMap()), copy);
        }

        boolean matches(ItemStackData stack) {
            if (stack == null || stack.isEmpty() || !itemId.equals(stack.itemId())) {
                return false;
            }
            Map<String, Object> otherMap = (stack.data() == null || stack.data().isEmpty())
                    ? Map.of()
                    : stack.data().asMap();
            return Objects.equals(dataMap, otherMap);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof ItemKey other)) return false;
            return itemId.equals(other.itemId) && Objects.equals(dataMap, other.dataMap);
        }

        @Override
        public int hashCode() {
            return Objects.hash(itemId, dataMap);
        }
    }

    private static final class SessionState {
        int scrollRow = 0;
        String search = "";
        boolean groupedMode = VaultConfig.GROUP_SAME_ITEMS.get();
        VaultItemOrder itemOrder = VaultConfig.ITEM_ORDER.get();
        boolean useLegacySort = VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY;
        VaultSortMode legacySortMode = VaultConfig.getSavedLegacySortMode();
        final List<ItemKey> groupedOrder = new ArrayList<>();
        final List<Integer> slotOrder = new ArrayList<>();
        final Set<Integer> knownOccupied = new HashSet<>();
    }

    private static void markEdited(BlockPos pos, ItemStackData stack) {
        if (pos == null || stack == null || stack.isEmpty()) {
            return;
        }
        LAST_EDITED_TIMES
                .computeIfAbsent(pos, p -> new ConcurrentHashMap<>())
                .put(ItemKey.of(stack), System.currentTimeMillis());
    }

    private static long lastEditedTime(BlockPos pos, ItemKey key) {
        Map<ItemKey, Long> map = LAST_EDITED_TIMES.get(pos);
        return map != null ? map.getOrDefault(key, 0L) : 0L;
    }

    private static Comparator<ItemKey> groupedComparator(BlockPos pos, SessionState state, Map<ItemKey, Long> totals) {
        if (state.useLegacySort || VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY) {
            return switch (state.legacySortMode) {
                case COUNT -> Comparator.comparingLong((ItemKey k) -> totals.getOrDefault(k, 0L)).reversed()
                        .thenComparing(k -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER);
                case LAST_EDITED -> Comparator.comparingLong((ItemKey k) -> lastEditedTime(pos, k)).reversed()
                        .thenComparing(Comparator.comparingLong((ItemKey k) -> totals.getOrDefault(k, 0L)).reversed());
                case NAME -> Comparator.comparing((ItemKey k) -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER);
                case MOD_ID -> Comparator.comparing((ItemKey k) -> k.itemId().namespace(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(k -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER);
            };
        }
        return state.itemOrder == VaultItemOrder.ALPHABETIC
                ? Comparator.comparing((ItemKey k) -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingLong((ItemKey k) -> totals.getOrDefault(k, 0L)).reversed())
                : Comparator.comparingLong((ItemKey k) -> totals.getOrDefault(k, 0L)).reversed()
                        .thenComparing(k -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER);
    }

    private static Comparator<Integer> slotComparator(BlockPos pos, VaultAccess vault, SessionState state) {
        if (state.useLegacySort || VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY) {
            return switch (state.legacySortMode) {
                case COUNT -> Comparator.<Integer>comparingInt(i -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? 0 : s.count();
                        }).reversed()
                        .thenComparing(i -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? "" : VaultAggregator.prettyName(s.itemId());
                        }, String.CASE_INSENSITIVE_ORDER)
                        .thenComparingInt(i -> i);
                case LAST_EDITED -> Comparator.<Integer>comparingLong(i -> {
                            ItemStackData s = vault.getStack(i);
                            return (s == null || s.isEmpty()) ? 0L : lastEditedTime(pos, ItemKey.of(s));
                        }).reversed()
                        .thenComparing(Comparator.<Integer>comparingInt(i -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? 0 : s.count();
                        }).reversed())
                        .thenComparingInt(i -> i);
                case NAME -> Comparator.comparing((Integer i) -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? "" : VaultAggregator.prettyName(s.itemId());
                        }, String.CASE_INSENSITIVE_ORDER)
                        .thenComparingInt(i -> i);
                case MOD_ID -> Comparator.comparing((Integer i) -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? "" : s.itemId().namespace();
                        }, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing((Integer i) -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? "" : VaultAggregator.prettyName(s.itemId());
                        }, String.CASE_INSENSITIVE_ORDER)
                        .thenComparingInt(i -> i);
            };
        }
        return state.itemOrder == VaultItemOrder.ALPHABETIC
                ? Comparator.comparing((Integer i) -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? "" : VaultAggregator.prettyName(s.itemId());
                        }, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.<Integer>comparingInt(i -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? 0 : s.count();
                        }).reversed())
                        .thenComparingInt(i -> i)
                : Comparator.<Integer>comparingInt(i -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? 0 : s.count();
                        }).reversed()
                        .thenComparing(i -> {
                            ItemStackData s = vault.getStack(i);
                            return s == null ? "" : VaultAggregator.prettyName(s.itemId());
                        }, String.CASE_INSENSITIVE_ORDER)
                        .thenComparingInt(i -> i);
    }

    private static SessionState session(WorldAccess world, BlockPos pos) {
        Map<BlockPos, SessionState> map = world.isClientSide() ? CLIENT_SESSIONS : SERVER_SESSIONS;
        return map.computeIfAbsent(pos, p -> new SessionState());
    }

    /**
     * Called when opening the vault UI: captures current config settings and freshly sorts slots.
     */
    public static void onOpen(WorldAccess world, BlockPos pos) {
        SessionState state = session(world, pos);
        state.scrollRow = 0;
        state.search = "";
        state.groupedMode = VaultConfig.GROUP_SAME_ITEMS.get();
        state.itemOrder = VaultConfig.ITEM_ORDER.get();
        state.useLegacySort = VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY;
        state.legacySortMode = world.isClientSide() ? clientLegacySortMode : serverLegacySortMode;
        state.groupedOrder.clear();
        state.slotOrder.clear();
        state.knownOccupied.clear();
        if (!world.isClientSide()) {
            CreateWorldService.INSTANCE.getVault(world, pos).ifPresent(vault -> {
                if (state.groupedMode) {
                    initSortedGroupedOrder(pos, vault, state);
                } else {
                    initSortedSlotOrder(pos, vault, state);
                }
            });
        }
    }

    private static void initSortedGroupedOrder(BlockPos pos, VaultAccess vault, SessionState state) {
        Map<ItemKey, Long> totals = new LinkedHashMap<>();
        int slotCount = vault.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty()) continue;
            ItemKey key = ItemKey.of(stack);
            totals.merge(key, (long) stack.count(), Long::sum);
        }
        List<ItemKey> keys = new ArrayList<>(totals.keySet());
        keys.sort(groupedComparator(pos, state, totals));
        state.groupedOrder.clear();
        state.groupedOrder.addAll(keys);
    }

    private static void syncOpenGroupedOrder(VaultAccess vault, SessionState state) {
        int slotCount = vault.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty()) continue;
            ItemKey key = ItemKey.of(stack);
            if (!state.groupedOrder.contains(key)) {
                state.groupedOrder.add(key);
            }
        }
    }

    private static void initSortedSlotOrder(BlockPos pos, VaultAccess vault, SessionState state) {
        int slotCount = vault.getSlotCount();
        List<Integer> occupied = new ArrayList<>();
        List<Integer> empty = new ArrayList<>();
        for (int i = 0; i < slotCount; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack != null && !stack.isEmpty()) {
                occupied.add(i);
            } else {
                empty.add(i);
            }
        }
        occupied.sort(slotComparator(pos, vault, state));

        state.slotOrder.clear();
        state.slotOrder.addAll(occupied);
        state.slotOrder.addAll(empty);
        state.knownOccupied.clear();
        state.knownOccupied.addAll(occupied);
    }

    /**
     * Keeps existing slot positions stable while open; places any newly occupied slots right after the last occupied slot.
     */
    private static void syncOpenSlotOrder(BlockPos pos, VaultAccess vault, SessionState state) {
        int slotCount = vault.getSlotCount();
        if (state.slotOrder.size() != slotCount) {
            initSortedSlotOrder(pos, vault, state);
            return;
        }
        for (int s = 0; s < slotCount; s++) {
            ItemStackData stack = vault.getStack(s);
            boolean hasItem = stack != null && !stack.isEmpty();
            if (hasItem && !state.knownOccupied.contains(s)) {
                state.knownOccupied.add(s);
                int lastOccPos = -1;
                int currentPos = -1;
                for (int i = 0; i < state.slotOrder.size(); i++) {
                    int slotIdx = state.slotOrder.get(i);
                    if (slotIdx == s) {
                        currentPos = i;
                        continue;
                    }
                    ItemStackData other = vault.getStack(slotIdx);
                    if (other != null && !other.isEmpty()) {
                        lastOccPos = i;
                    }
                }
                int targetPos = lastOccPos + 1;
                if (currentPos > targetPos) {
                    state.slotOrder.remove(currentPos);
                    state.slotOrder.add(targetPos, s);
                }
            }
        }
    }

    public static void receiveSyncSnapshot(DataTag payload) {
        if (payload == null) {
            return;
        }
        BlockPos pos = payload.getBlockPos(TAG_POS);
        if (pos != null) {
            CLIENT_SNAPSHOTS.put(pos, payload.copy());
        }
    }

    public static void syncVault(WorldAccess world, BlockPos pos, PlayerAccess player) {
        if (world.isClientSide()) {
            return;
        }
        Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
        if (vaultOpt.isEmpty()) {
            return;
        }
        VaultAccess vault = vaultOpt.get();
        DataTag tag = new DataTag();
        tag.putBlockPos(TAG_POS, pos);
        tag.putInt(TAG_TOTAL_SLOTS, vault.getSlotCount());
        tag.putLong(TAG_TOTAL_ITEMS, vault.getTotalItemCount());
        tag.putLong(TAG_CAPACITY, vault.getEstimatedCapacity());
        tag.putInt(TAG_OCCUPIED, vault.getOccupiedSlots());
        vault.getVaultColor().ifPresent(c -> tag.putString(TAG_COLOR, c));
        boolean lockEnabled = VaultConfig.ENABLE_VAULT_LOCKING.get();
        tag.putBoolean(TAG_LOCK_ENABLED, lockEnabled);
        tag.putBoolean(TAG_LOCKED, lockEnabled && VaultLockManager.isLocked(world, pos));

        if (player != null) {
            NetworkService.INSTANCE.sendToPlayer(player.uuid(), VaultUiMod.VAULT_SYNC_PACKET, tag);
        } else {
            NetworkService.INSTANCE.sendToTracking(pos, VaultUiMod.VAULT_SYNC_PACKET, tag);
        }
    }

    private static void cacheClientSnapshotFromSync(BlockPos pos, DataTag syncData) {
        if (pos == null || syncData == null || !syncData.contains(TAG_TOTAL_SLOTS)) {
            return;
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.computeIfAbsent(pos, p -> new DataTag());
        snapshot.putBlockPos(TAG_POS, pos);
        snapshot.putInt(TAG_TOTAL_SLOTS, syncData.getInt(TAG_TOTAL_SLOTS, PAGE_SIZE));
        if (syncData.contains(TAG_TOTAL_ITEMS)) {
            snapshot.putLong(TAG_TOTAL_ITEMS, syncData.getLong(TAG_TOTAL_ITEMS, 0L));
        }
        if (syncData.contains(TAG_CAPACITY)) {
            snapshot.putLong(TAG_CAPACITY, syncData.getLong(TAG_CAPACITY, 1L));
        }
        if (syncData.contains(TAG_OCCUPIED)) {
            snapshot.putInt(TAG_OCCUPIED, syncData.getInt(TAG_OCCUPIED, 0));
        }
        if (syncData.contains(TAG_COLOR)) {
            snapshot.putString(TAG_COLOR, syncData.getString(TAG_COLOR));
        }
        if (syncData.contains(TAG_LOCK_ENABLED)) {
            snapshot.putBoolean(TAG_LOCK_ENABLED, syncData.getBoolean(TAG_LOCK_ENABLED, false));
        }
        if (syncData.contains(TAG_LOCKED)) {
            snapshot.putBoolean(TAG_LOCKED, syncData.getBoolean(TAG_LOCKED, false));
        }
    }

    @Override
    public void writeSyncData(WorldAccess world, BlockPos pos, DataTag out) {
        SessionState state = session(world, pos);
        int syncMode = world.isClientSide() ? clientJeiSyncMode : serverJeiSyncMode;
        VaultSortMode sortMode = world.isClientSide() ? clientLegacySortMode : serverLegacySortMode;
        out.putInt(TAG_SCROLL_ROW, state.scrollRow);
        out.putString(TAG_SEARCH, state.search);
        out.putInt(TAG_JEI_SYNC, syncMode);
        out.putString(TAG_SORT, sortMode.name());
        if (!world.isClientSide()) {
            CreateWorldService.INSTANCE.getVault(world, pos).ifPresent(vault -> {
                out.putBlockPos(TAG_POS, pos);
                out.putInt(TAG_TOTAL_SLOTS, vault.getSlotCount());
                out.putLong(TAG_TOTAL_ITEMS, vault.getTotalItemCount());
                out.putLong(TAG_CAPACITY, vault.getEstimatedCapacity());
                out.putInt(TAG_OCCUPIED, vault.getOccupiedSlots());
                vault.getVaultColor().ifPresent(c -> out.putString(TAG_COLOR, c));
            });
            boolean lockEnabled = VaultConfig.ENABLE_VAULT_LOCKING.get();
            out.putBoolean(TAG_LOCK_ENABLED, lockEnabled);
            out.putBoolean(TAG_LOCKED, lockEnabled && VaultLockManager.isLocked(world, pos));
        } else if (out.contains(TAG_TOTAL_SLOTS)) {
            cacheClientSnapshotFromSync(pos, out);
        }
        if (VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY) {
            boolean darkMode = VaultConfig.LEGACY_THEME.get() == VaultLegacyTheme.DARK;
            VaultTheme theme = VaultTheme.resolve(darkMode, resolveVaultColor(world, pos));
            out.putInt("revel_recipe_viewer_sync", syncMode);
            out.putInt("revel_player_inv_x", 8);
            out.putInt("revel_player_inv_y", 140);
            out.putInt("revel_hotbar_y", 198);
            out.putInt("revel_inv_label_y", 128);
            out.putInt("revel_inv_label_color", darkMode ? 0xAAAAAA : 0x404040);
            out.putBoolean("revel_panel_bezel", !darkMode);
            out.putString("revel_slot_style", darkMode ? "dark_3d" : "light_3d");
            out.putBoolean("revel_custom_slot_textures", false);
            out.putBoolean("revel_single_item_take", false);
            out.putInt("revel_scrollbar_x", -1);
            out.putBoolean("revel_flat_progress_bar", true);
            out.putInt("revel_progress_bg_rgb", darkMode ? 0x0A0A0A : 0x8B8B8B);
            out.putInt("revel_progress_border_rgb", theme.outlineRgb());
            out.putBoolean("revel_bulk_slot_clicks", true);
            out.putBoolean("revel_compact_slot_counts", true);
            out.putBoolean("revel_direct_deposit", true);
            out.putString("revel_deposit_matching_action", ACTION_DEPOSIT_MATCHING);
        } else {
            CreateGui.applyStockKeeperBehavior(out, syncMode, 195, 34, 11, 108);
            out.putBoolean("revel_direct_deposit", true);
            out.putString("revel_deposit_matching_action", ACTION_DEPOSIT_MATCHING);
            out.putBoolean("revel_custom_slot_textures", true);
            out.putString("revel_slot_style", "");
            out.putBoolean("revel_panel_bezel", false);
            out.putBoolean("revel_flat_progress_bar", false);
            out.putBoolean("revel_bulk_slot_clicks", false);
            out.putInt("revel_player_inv_x", 32);
            out.putInt("revel_player_inv_y", 166);
            out.putInt("revel_hotbar_y", 224);
            out.putInt("revel_inv_label_y", 154);
            out.putInt("revel_inv_label_color", 0x404040);
        }
    }

    @Override
    public ItemInventory getInventory(WorldAccess world, BlockPos pos) {
        return new VaultScrollInventory(world, pos);
    }

    @Override
    public ScreenSettings buildScreen(WorldAccess world, BlockPos pos, DataTag syncData) {
        if (world.isClientSide() && syncData != null && syncData.contains(TAG_TOTAL_SLOTS)) {
            cacheClientSnapshotFromSync(pos, syncData);
        }
        if (VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY) {
            return buildLegacyScreen(world, pos, syncData);
        }
        return buildDefaultScreen(world, pos, syncData);
    }

    private ScreenSettings buildLegacyScreen(WorldAccess world, BlockPos pos, DataTag syncData) {
        SessionState state = session(world, pos);
        int scrollRow = syncData.getInt(TAG_SCROLL_ROW, state.scrollRow);
        String search = syncData.getString(TAG_SEARCH, state.search);
        boolean darkMode = VaultConfig.LEGACY_THEME.get() == VaultLegacyTheme.DARK;

        int totalSlots = resolveTotalSlots(world, pos);
        int visibleSlots = Math.max(0, Math.min(PAGE_SIZE, totalSlots));
        int totalRows = (totalSlots + COLUMNS - 1) / COLUMNS;
        int maxScrollRow = Math.max(0, totalRows - ROWS);
        scrollRow = Math.max(0, Math.min(scrollRow, maxScrollRow));
        state.scrollRow = scrollRow;

        int totalPages = Math.max(1, (totalRows + ROWS - 1) / ROWS);
        int currentPage = Math.max(0, Math.min(scrollRow / ROWS, totalPages - 1));

        boolean allowInsert = !VaultConfig.PREVENT_ITEM_INSERTION.get();
        boolean allowExtract = !VaultConfig.PREVENT_ITEM_RETRIEVAL.get();
        boolean lockEnabled = resolveLockEnabled(world, pos);
        VaultSortMode sortMode = world.isClientSide() ? clientLegacySortMode : serverLegacySortMode;
        VaultTheme theme = VaultTheme.resolve(darkMode, resolveVaultColor(world, pos));

        ScreenSettings.Builder builder = ScreenSettings.builder("")
                .size(210, 222)
                .syncIntervalTicks(5)
                .showPlayerInventory(true);

        // Main frame matching classic 210x222 Legacy VaultScreen (bezel drawn via revel_panel_bezel in light mode)
        builder.addWidget(new PanelWidget("bg", 0, 0, 210, 222, theme.backgroundRgb(), theme.outlineRgb()));

        // Header: Truncated localized vault title, optional lock button, search box, sort button (# / E / A / M)
        ResourceId blockId = world.getBlockId(pos);
        String titleText = (blockId != null && !blockId.path().isEmpty())
                ? ("key:block." + blockId.namespace() + "." + blockId.path())
                : "Item Vault";
        int titleMaxW = lockEnabled ? 88 : 102;
        builder.addWidget(new LabelWidget("title", 8, 6, "maxw:" + titleMaxW + ":" + titleText, theme.titleRgb(), false, darkMode));
        if (lockEnabled) {
            boolean locked = resolveLocked(world, pos);
            builder.addWidget(new ButtonWidget("lock_btn", 101, 4, 14, 12, locked ? "L" : "U", ACTION_TOGGLE_LOCK, true)
                    .withTooltip(CreateGui.lockButtonTooltip(locked)));
        }
        builder.addWidget(new TextFieldWidget("search", 117, 3, 70, 13, search, "Search", 50, ACTION_SEARCH));
        builder.addWidget(new ButtonWidget("sort_btn", 188, 4, 14, 12, sortMode.icon(), ACTION_SORT, true)
                .withTooltip("Sort: " + sortMode.label()));

        // Vault 9x6 grid background + interactive slots (3D recessed borders drawn via revel_slot_style)
        builder.addWidget(new PanelWidget("grid_bg", 7, 17, 162, 108, theme.gridBgRgb(), theme.gridBgRgb()));
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                int slotIndex = row * COLUMNS + col;
                int sx = 7 + col * 18;
                int sy = 17 + row * 18;
                if (slotIndex < visibleSlots) {
                    builder.addWidget(new SlotWidget(
                            "vslot_" + row + "_" + col,
                            slotIndex,
                            sx + 1, sy + 1,
                            allowInsert,
                            allowExtract
                    ));
                } else {
                    builder.addWidget(new PanelWidget("vslot_empty_" + row + "_" + col, sx, sy, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
                }
            }
        }

        // Player inventory area background (aligned with revel_player_inv_x = 8 -> x = 7..169, zero overlap with sidebar)
        int invBg = darkMode ? theme.gridBgRgb() : theme.backgroundRgb();
        builder.addWidget(new PanelWidget("inv_bg", 7, 139, 162, 76, invBg, invBg));

        // Right sidebar: <, >, PAGE box (0.8x scaled), vertical fullness bar with rich colored tooltip
        builder.addWidget(new ButtonWidget("prev_btn", 177, 17, 25, 20, "<", ACTION_PREV_PAGE, currentPage > 0));
        builder.addWidget(new ButtonWidget("next_btn", 177, 42, 25, 20, ">", ACTION_NEXT_PAGE, currentPage + 1 < totalPages));

        builder.addWidget(new PanelWidget("page_box", 177, 67, 25, 40, theme.infoBgRgb(), theme.outlineRgb()));
        builder.addWidget(new LabelWidget("page_hdr", 189, 79, "scale:0.8:PAGE", darkMode ? 0x777777 : 0xFFFFFF, true, false));
        builder.addWidget(new LabelWidget("page_num", 189, 89, "scale:0.8:" + (currentPage + 1) + "/" + totalPages, darkMode ? 0xFF8800 : 0xFFFFFF, true, false));

        long totalItems = resolveTotalItems(world, pos);
        long capacity = Math.max(1L, resolveCapacity(world, pos));
        int occupied = resolveOccupiedSlots(world, pos);
        float itemRatio = (float) totalItems / (float) capacity;
        float slotRatio = totalSlots > 0 ? (float) occupied / (float) totalSlots : 0.0f;
        float fullness = Math.max(0.0f, Math.min(1.0f, Math.max(itemRatio, slotRatio)));
        int barColor = VaultTheme.interpolatedFullnessColor(fullness);
        int itemColor = VaultTheme.interpolatedFullnessColor(Math.max(0.0f, Math.min(1.0f, itemRatio)));
        int slotColor = VaultTheme.interpolatedFullnessColor(Math.max(0.0f, Math.min(1.0f, slotRatio)));
        String percentStr = fullness >= 1.0f ? "100%"
                : fullness <= 0.0f ? "0%"
                : String.format("%.1f%%", Math.max(0.1f, Math.min(99.9f, fullness * 100.0f)));
        String tooltip = String.format(
                "gold:Vault Storage Status\n#%06X:%s Full\n\ngray:underline:Breakdown:\n#%06X:Items: %s / %s\n#%06X:Slots: %d / %d",
                barColor, percentStr,
                itemColor, VaultAggregator.formatCount(totalItems), VaultAggregator.formatCount(capacity),
                slotColor, occupied, totalSlots
        );
        builder.addWidget(ProgressBarWidget.verticalBar("fullness", 177, 115, 25, 100, fullness, barColor, tooltip));

        return builder.build();
    }

    private ScreenSettings buildDefaultScreen(WorldAccess world, BlockPos pos, DataTag syncData) {
        SessionState state = session(world, pos);
        int scrollRow = syncData.getInt(TAG_SCROLL_ROW, state.scrollRow);
        String search = syncData.getString(TAG_SEARCH, state.search);
        int jeiSyncMode = world.isClientSide() ? clientJeiSyncMode : serverJeiSyncMode;

        int totalSlots = resolveTotalSlots(world, pos);
        int visibleSlots = Math.max(0, Math.min(PAGE_SIZE, totalSlots));
        int totalRows = (totalSlots + COLUMNS - 1) / COLUMNS;
        int maxScrollRow = Math.max(0, totalRows - ROWS);
        scrollRow = Math.max(0, Math.min(scrollRow, maxScrollRow));
        state.scrollRow = scrollRow;

        boolean allowInsert = !VaultConfig.PREVENT_ITEM_INSERTION.get();
        boolean allowExtract = !VaultConfig.PREVENT_ITEM_RETRIEVAL.get();
        VaultTheme.CreateTint tint = VaultTheme.resolveCreateTint(resolveVaultColor(world, pos));

        ScreenSettings.Builder builder = ScreenSettings.builder("")
                .size(224, 248)
                .syncIntervalTicks(5)
                .showPlayerInventory(true);

        // 1. Create's curled parchment title ribbon (always natural Create)
        builder.addWidget(TextureWidget.of("bg_header_ribbon", 0, 0, 224, 16, VAULT_UI_TEXTURE, 0, 0));

        // 2. Toolbar row (y = 16..34): natural Create gray-iron rails + tinted vault interior
        builder.addWidget(TextureWidget.of("bg_toolbar_l", 8, 16, 8, 18, VAULT_UI_TEXTURE, 0, 20));
        builder.addWidget(TextureWidget.of("bg_toolbar_m", 16, 16, 192, 18, VAULT_UI_TEXTURE, 8, 20)
                .withTint(tint.interiorTintRgb()));
        builder.addWidget(TextureWidget.of("bg_toolbar_r", 208, 16, 8, 18, VAULT_UI_TEXTURE, 200, 20));

        // 3. 6-row body (y = 34..142, 108px): natural Create gray-iron rails + tinted vault interior
        for (int i = 0; i < 5; i++) {
            int y = 34 + i * 20;
            builder.addWidget(TextureWidget.of("bg_body_l_" + i, 8, y, 8, 20, VAULT_UI_TEXTURE, 0, 20));
            builder.addWidget(TextureWidget.of("bg_body_m_" + i, 16, y, 192, 20, VAULT_UI_TEXTURE, 8, 20)
                    .withTint(tint.interiorTintRgb()));
            builder.addWidget(TextureWidget.of("bg_body_r_" + i, 208, y, 8, 20, VAULT_UI_TEXTURE, 200, 20));
        }
        builder.addWidget(TextureWidget.of("bg_body_l_5", 8, 134, 8, 8, VAULT_UI_TEXTURE, 0, 20));
        builder.addWidget(TextureWidget.of("bg_body_m_5", 16, 134, 192, 8, VAULT_UI_TEXTURE, 8, 20)
                .withTint(tint.interiorTintRgb()));
        builder.addWidget(TextureWidget.of("bg_body_r_5", 208, 134, 8, 8, VAULT_UI_TEXTURE, 200, 20));

        // 4. Create's beveled bottom iron rim (y = 142..148, always natural Create)
        builder.addWidget(TextureWidget.of("bg_footer", 8, 142, 208, 6, VAULT_UI_TEXTURE, 0, 44));

        // 5. Untouched natural Create arrow-free Player Inventory panel (y = 148..248)
        CreateGui.addArrowFreePlayerInventory(builder, 24, 148);

        // 6. Header title on curled parchment ribbon (natural Create dark-brown)
        ResourceId blockId = world.getBlockId(pos);
        String titleText = (blockId != null && !blockId.path().isEmpty())
                ? ("key:block." + blockId.namespace() + "." + blockId.path())
                : "Item Vault";
        builder.addWidget(new LabelWidget("title", 112, 4, titleText, 0x592424, true, false));

        // Vault-themed Create JEI/EMI sync icon (tinted base + untinted icon overlay)
        int syncU = 160 + Math.floorMod(jeiSyncMode, 4) * 16;
        builder.addWidget(TextureWidget.of("jei_sync_tex", 25, 17, 15, 15, VAULT_UI_TEXTURE, syncU, 176)
                .withTint(tint.interiorTintRgb()));
        builder.addWidget(TextureWidget.of("jei_sync_icon", 25, 17, 15, 15, VAULT_UI_TEXTURE, syncU, 196));
        builder.addWidget(new ButtonWidget("jei_sync_btn", 25, 17, 15, 15, "", ACTION_JEI_SYNC, true)
                .withTooltip(CreateGui.jeiSyncTooltip(jeiSyncMode)));

        // Recessed search trough (tinted) with untinted Create magnifying glass
        builder.addWidget(TextureWidget.of("bg_search_trough", 44, 18, 118, 14, VAULT_UI_TEXTURE, 0, 56)
                .withTint(tint.interiorTintRgb()));
        builder.addWidget(TextureWidget.of("bg_search_lens", 47, 19, 12, 12, VAULT_UI_TEXTURE, 176, 56));
        builder.addWidget(new TextFieldWidget("search", 60, 20, 99, 10, search, "Search...", 50, ACTION_SEARCH));

        // Vault-themed Create Quick Stack icon button (tinted base + untinted icon overlay)
        if (allowInsert) {
            builder.addWidget(TextureWidget.of("quick_stack_tex", 166, 17, 15, 15, VAULT_UI_TEXTURE, 128, 176)
                    .withTint(tint.interiorTintRgb()));
            builder.addWidget(TextureWidget.of("quick_stack_icon", 166, 17, 15, 15, VAULT_UI_TEXTURE, 128, 196));
            builder.addWidget(new ButtonWidget("quick_stack_btn", 166, 17, 15, 15, "", ACTION_DEPOSIT_MATCHING, true)
                    .withTooltip("key:vault_ui.gui.quick_stack\ngray:key:vault_ui.gui.quick_stack.tip"));
        }

        // Vault-themed Create Lock/Unlock padlock button (tinted base + untinted padlock overlay)
        if (resolveLockEnabled(world, pos)) {
            boolean locked = resolveLocked(world, pos);
            int lockU = locked ? 16 : 32;
            builder.addWidget(TextureWidget.of("lock_tex", 184, 17, 15, 16, VAULT_UI_TEXTURE, lockU, 176)
                    .withTint(locked ? tint.lockedTintRgb() : tint.interiorTintRgb()));
            builder.addWidget(TextureWidget.of("lock_icon", 184, 17, 15, 16, VAULT_UI_TEXTURE, lockU, 196));
            builder.addWidget(new ButtonWidget("lock_btn", 184, 17, 15, 16, "", ACTION_TOGGLE_LOCK, true)
                    .withTooltip(CreateGui.lockButtonTooltip(locked)));
        }

        // 7. Centered 9x6 Create-styled tinted Item Vault slots
        for (int slotIndex = 0; slotIndex < PAGE_SIZE; slotIndex++) {
            int row = slotIndex / COLUMNS;
            int col = slotIndex % COLUMNS;
            int sx = 31 + col * 18;
            int sy = 34 + row * 18;
            if (slotIndex < visibleSlots) {
                builder.addWidget(TextureWidget.of("vslot_bg_" + row + "_" + col, sx, sy, 18, 18, VAULT_UI_TEXTURE, 124, 56)
                        .withTint(tint.interiorTintRgb()));
                builder.addWidget(new SlotWidget(
                        "vslot_" + row + "_" + col,
                        slotIndex,
                        sx + 1, sy + 1,
                        allowInsert,
                        allowExtract
                ));
            } else {
                builder.addWidget(TextureWidget.of("vslot_filler_" + row + "_" + col, sx, sy, 18, 18, VAULT_UI_TEXTURE, 146, 56)
                        .withTint(tint.interiorTintRgb()));
            }
        }

        // 8. Create's native scrollbar thumb (untinted, only shown when vault exceeds visible slots)
        if (maxScrollRow > 0) {
            int thumbY = 35 + Math.round((86.0f * scrollRow) / maxScrollRow);
            CreateGui.addScrollbarThumb(builder, 197, thumbY, 0xFFFFFF);
        }

        return builder.build();
    }

    @Override
    public void onTextChanged(WorldAccess world, BlockPos pos, String actionId, String value) {
        if (ACTION_SEARCH.equals(actionId)) {
            SessionState state = session(world, pos);
            state.search = value == null ? "" : value;
            state.scrollRow = 0;
        }
    }

    @Override
    public void onButtonClick(WorldAccess world, BlockPos pos, String actionId) {
        if (ACTION_JEI_SYNC.equals(actionId)) {
            if (world.isClientSide()) {
                clientJeiSyncMode = (clientJeiSyncMode + 1) % 4;
                VaultConfig.saveJeiSyncMode(clientJeiSyncMode);
            } else {
                serverJeiSyncMode = (serverJeiSyncMode + 1) % 4;
            }
        } else if (ACTION_SORT.equals(actionId)) {
            SessionState state = session(world, pos);
            VaultSortMode next;
            if (world.isClientSide()) {
                next = clientLegacySortMode.next();
                clientLegacySortMode = next;
                VaultConfig.saveLegacySortMode(next);
            } else {
                next = serverLegacySortMode.next();
                serverLegacySortMode = next;
            }
            state.useLegacySort = true;
            state.legacySortMode = next;
            state.scrollRow = 0;
            if (!world.isClientSide()) {
                CreateWorldService.INSTANCE.getVault(world, pos).ifPresent(vault -> {
                    if (state.groupedMode) {
                        initSortedGroupedOrder(pos, vault, state);
                    } else {
                        initSortedSlotOrder(pos, vault, state);
                    }
                });
            }
        } else if (ACTION_PREV_PAGE.equals(actionId)) {
            SessionState state = session(world, pos);
            state.scrollRow = Math.max(0, state.scrollRow - ROWS);
        } else if (ACTION_NEXT_PAGE.equals(actionId)) {
            int totalSlots = resolveTotalSlots(world, pos);
            int totalRows = (totalSlots + COLUMNS - 1) / COLUMNS;
            int maxScrollRow = Math.max(0, totalRows - ROWS);
            SessionState state = session(world, pos);
            state.scrollRow = Math.min(maxScrollRow, state.scrollRow + ROWS);
        } else if (ACTION_TOGGLE_LOCK.equals(actionId)) {
            if (world.isClientSide()) {
                DataTag snap = CLIENT_SNAPSHOTS.get(pos);
                if (snap != null) {
                    snap.putBoolean(TAG_LOCKED, !snap.getBoolean(TAG_LOCKED, false));
                }
            } else if (VaultConfig.ENABLE_VAULT_LOCKING.get()) {
                world.getNearestPlayer(Vec3.blockCenter(pos), 8.0).ifPresent(player -> {
                    VaultLockManager.toggleLock(world, pos, player);
                    syncVault(world, pos, null);
                });
            }
        }
    }

    @Override
    public void onSliderChanged(WorldAccess world, BlockPos pos, String actionId, double value) {
        if ("scrollbar".equals(actionId)) {
            int totalSlots = resolveTotalSlots(world, pos);
            int totalRows = (totalSlots + COLUMNS - 1) / COLUMNS;
            int maxScrollRow = Math.max(0, totalRows - ROWS);
            if (maxScrollRow > 0) {
                session(world, pos).scrollRow = Math.max(0, Math.min(maxScrollRow, (int) Math.round(value * maxScrollRow)));
            }
        }
    }

    @Override
    public void onMouseScroll(WorldAccess world, BlockPos pos, double deltaY) {
        if (deltaY == 0.0) {
            return;
        }
        int totalSlots = resolveTotalSlots(world, pos);
        int totalRows = (totalSlots + COLUMNS - 1) / COLUMNS;
        int maxScrollRow = Math.max(0, totalRows - ROWS);
        if (maxScrollRow <= 0) {
            return;
        }
        SessionState state = session(world, pos);
        int next = state.scrollRow + (deltaY > 0 ? -1 : 1);
        state.scrollRow = Math.max(0, Math.min(next, maxScrollRow));
    }

    private static boolean resolveLockEnabled(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            return VaultConfig.ENABLE_VAULT_LOCKING.get();
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        return snapshot != null && snapshot.getBoolean(TAG_LOCK_ENABLED, false);
    }

    private static boolean resolveLocked(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            return VaultConfig.ENABLE_VAULT_LOCKING.get() && VaultLockManager.isLocked(world, pos);
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        return snapshot != null && snapshot.getBoolean(TAG_LOCKED, false);
    }

    private static String resolveVaultColor(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
            if (vaultOpt.isPresent()) {
                return vaultOpt.get().getVaultColor().orElse(null);
            }
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        if (snapshot != null && snapshot.contains(TAG_COLOR)) {
            return snapshot.getString(TAG_COLOR);
        }
        return null;
    }

    private static int resolveTotalSlots(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
            if (vaultOpt.isPresent()) {
                return vaultOpt.get().getSlotCount();
            }
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        if (snapshot != null) {
            return snapshot.getInt(TAG_TOTAL_SLOTS, PAGE_SIZE);
        }
        return PAGE_SIZE;
    }

    private static long resolveTotalItems(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
            if (vaultOpt.isPresent()) {
                return vaultOpt.get().getTotalItemCount();
            }
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        return snapshot != null ? snapshot.getLong(TAG_TOTAL_ITEMS, 0L) : 0L;
    }

    private static long resolveCapacity(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
            if (vaultOpt.isPresent()) {
                return vaultOpt.get().getEstimatedCapacity();
            }
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        return snapshot != null ? snapshot.getLong(TAG_CAPACITY, 1L) : 1L;
    }

    private static int resolveOccupiedSlots(WorldAccess world, BlockPos pos) {
        if (!world.isClientSide()) {
            Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
            if (vaultOpt.isPresent()) {
                return vaultOpt.get().getOccupiedSlots();
            }
        }
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);
        return snapshot != null ? snapshot.getInt(TAG_OCCUPIED, 0) : 0;
    }

    private static boolean matchesSearch(ItemStackData stack, String filter) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceId id = stack.itemId();
        if (id.path().toLowerCase(Locale.ROOT).contains(filter)
                || id.namespace().toLowerCase(Locale.ROOT).contains(filter)
                || VaultAggregator.prettyName(id).toLowerCase(Locale.ROOT).contains(filter)) {
            return true;
        }
        DataTag data = stack.data();
        if (data != null && data.contains("__revel_components_snbt")) {
            String snbt = data.getString("__revel_components_snbt", "").toLowerCase(Locale.ROOT);
            return snbt.contains(filter) || snbt.contains(filter.replace(' ', '_'));
        }
        return false;
    }

    private static long sumForKey(VaultAccess vault, ItemKey key) {
        long total = 0L;
        int slotCount = vault.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            ItemStackData stack = vault.getStack(i);
            if (key.matches(stack)) {
                total += stack.count();
            }
        }
        return total;
    }

    private static void extractForKey(VaultAccess vault, ItemKey key, long amount) {
        long remaining = amount;
        int slotCount = vault.getSlotCount();
        for (int i = 0; i < slotCount && remaining > 0L; i++) {
            ItemStackData stack = vault.getStack(i);
            if (key.matches(stack)) {
                int take = (int) Math.min(remaining, stack.count());
                ItemStackData extracted = vault.extractItem(i, take, false);
                remaining -= (extracted == null ? 0 : extracted.count());
            }
        }
    }

    private static ItemStackData insertChunked(VaultAccess vault, ItemStackData template, long amount) {
        long remaining = amount;
        while (remaining > 0L) {
            int chunk = (int) Math.min(64L, remaining);
            ItemStackData remainder = vault.insertItem(template.withCount(chunk), false);
            int leftover = (remainder == null || remainder.isEmpty()) ? 0 : remainder.count();
            int inserted = chunk - leftover;
            if (inserted <= 0) {
                if (chunk > 1) {
                    ItemStackData singleRem = vault.insertItem(template.withCount(1), false);
                    int singleLeft = (singleRem == null || singleRem.isEmpty()) ? 0 : singleRem.count();
                    if (singleLeft == 0) {
                        remaining -= 1L;
                        continue;
                    }
                }
                break;
            }
            remaining -= inserted;
        }
        return remaining > 0L
                ? template.withCount((int) Math.min(Integer.MAX_VALUE, remaining))
                : ItemStackData.EMPTY;
    }

    private static final class VaultScrollInventory implements ItemInventory {
        private final WorldAccess world;
        private final BlockPos pos;
        private final ItemStackData[] clientSlots = new ItemStackData[PAGE_SIZE];

        private VaultScrollInventory(WorldAccess world, BlockPos pos) {
            this.world = world;
            this.pos = pos;
            Arrays.fill(this.clientSlots, ItemStackData.EMPTY);
        }

        private Optional<VaultAccess> vault() {
            if (world.isClientSide()) {
                return Optional.empty();
            }
            return CreateWorldService.INSTANCE.getVault(world, pos);
        }

        private ItemKey resolveGroupedKey(VaultAccess vault, SessionState state, int visibleIndex) {
            syncOpenGroupedOrder(vault, state);
            String filter = state.search == null ? "" : state.search.trim().toLowerCase(Locale.ROOT);
            int targetIdx = state.scrollRow * COLUMNS + visibleIndex;
            if (filter.isEmpty()) {
                return (targetIdx >= 0 && targetIdx < state.groupedOrder.size())
                        ? state.groupedOrder.get(targetIdx)
                        : null;
            }
            Map<ItemKey, Long> matchingTotals = new LinkedHashMap<>();
            int slotCount = vault.getSlotCount();
            for (int i = 0; i < slotCount; i++) {
                ItemStackData stack = vault.getStack(i);
                if (stack == null || stack.isEmpty()) continue;
                if (matchesSearch(stack, filter)) {
                    ItemKey key = ItemKey.of(stack);
                    matchingTotals.merge(key, (long) stack.count(), Long::sum);
                }
            }
            List<ItemKey> matching = new ArrayList<>(matchingTotals.keySet());
            matching.sort(groupedComparator(pos, state, matchingTotals));
            return (targetIdx >= 0 && targetIdx < matching.size()) ? matching.get(targetIdx) : null;
        }

        private int mapSlotIndex(VaultAccess vault, SessionState state, int visibleIndex) {
            syncOpenSlotOrder(pos, vault, state);

            String filter = state.search == null ? "" : state.search.trim().toLowerCase(Locale.ROOT);
            int targetIdx = state.scrollRow * COLUMNS + visibleIndex;
            if (filter.isEmpty()) {
                return (targetIdx >= 0 && targetIdx < state.slotOrder.size())
                        ? state.slotOrder.get(targetIdx)
                        : -1;
            }

            // Searches are exempt from the frozen open-instance order
            int slotCount = vault.getSlotCount();
            List<Integer> matching = new ArrayList<>();
            List<Integer> empty = new ArrayList<>();
            for (int i = 0; i < slotCount; i++) {
                ItemStackData stack = vault.getStack(i);
                if (stack == null || stack.isEmpty()) {
                    empty.add(i);
                } else if (matchesSearch(stack, filter)) {
                    matching.add(i);
                }
            }
            matching.sort(slotComparator(pos, vault, state));
            matching.addAll(empty);
            return (targetIdx >= 0 && targetIdx < matching.size()) ? matching.get(targetIdx) : -1;
        }

        @Override
        public int getSlotCount() {
            return Math.max(0, Math.min(PAGE_SIZE, resolveTotalSlots(world, pos)));
        }

        @Override
        public int getMaxStackSize(int slot) {
            return session(world, pos).groupedMode ? Integer.MAX_VALUE : 64;
        }

        @Override
        public ItemStackData getStack(int slot) {
            if (world.isClientSide()) {
                return (slot >= 0 && slot < PAGE_SIZE) ? clientSlots[slot] : ItemStackData.EMPTY;
            }
            Optional<VaultAccess> vaultOpt = vault();
            if (vaultOpt.isEmpty()) {
                return ItemStackData.EMPTY;
            }
            VaultAccess vault = vaultOpt.get();
            SessionState state = session(world, pos);
            if (state.groupedMode) {
                ItemKey key = resolveGroupedKey(vault, state, slot);
                if (key == null) {
                    return ItemStackData.EMPTY;
                }
                long total = sumForKey(vault, key);
                if (total <= 0L) {
                    return ItemStackData.EMPTY;
                }
                return new ItemStackData(key.itemId(), (int) Math.min(Integer.MAX_VALUE, total), key.dataCopy().copy());
            }
            int realSlot = mapSlotIndex(vault, state, slot);
            if (realSlot < 0) {
                return ItemStackData.EMPTY;
            }
            ItemStackData stack = vault.getStack(realSlot);
            return stack == null ? ItemStackData.EMPTY : stack;
        }

        @Override
        public void setStack(int slot, ItemStackData newStack) {
            if (world.isClientSide()) {
                if (slot >= 0 && slot < PAGE_SIZE) {
                    clientSlots[slot] = (newStack == null ? ItemStackData.EMPTY : newStack);
                }
                return;
            }
            Optional<VaultAccess> vaultOpt = vault();
            if (vaultOpt.isEmpty()) {
                return;
            }
            VaultAccess vault = vaultOpt.get();
            SessionState state = session(world, pos);
            boolean newEmpty = newStack == null || newStack.isEmpty();

            if (state.groupedMode) {
                ItemKey existingKey = resolveGroupedKey(vault, state, slot);
                if (existingKey == null) {
                    if (!newEmpty && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        insertChunked(vault, newStack, newStack.count());
                        markEdited(pos, newStack);
                        syncOpenGroupedOrder(vault, state);
                    }
                    return;
                }
                long oldTotal = sumForKey(vault, existingKey);
                if (newEmpty) {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get() && oldTotal > 0L) {
                        extractForKey(vault, existingKey, oldTotal);
                        markEdited(pos, new ItemStackData(existingKey.itemId(), 1, existingKey.dataCopy().copy()));
                    }
                } else if (existingKey.matches(newStack)) {
                    long delta = newStack.count() - oldTotal;
                    if (delta < 0L && !VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                        extractForKey(vault, existingKey, -delta);
                        markEdited(pos, newStack);
                    } else if (delta > 0L && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        insertChunked(vault, newStack, delta);
                        markEdited(pos, newStack);
                    }
                } else {
                    // Defense-in-depth: never wipe an oversized grouped stack when replacing with a different item
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get() && oldTotal > 0L && oldTotal <= 64L) {
                        extractForKey(vault, existingKey, oldTotal);
                    }
                    if (!VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        insertChunked(vault, newStack, newStack.count());
                    }
                    markEdited(pos, newStack);
                }
                syncOpenGroupedOrder(vault, state);
                return;
            }

            int realSlot = mapSlotIndex(vault, state, slot);
            if (realSlot < 0) {
                if (!newEmpty && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                    vault.insertItem(newStack, false);
                    markEdited(pos, newStack);
                    syncOpenSlotOrder(pos, vault, state);
                }
                return;
            }

            ItemStackData oldStack = vault.getStack(realSlot);
            boolean oldEmpty = oldStack == null || oldStack.isEmpty();

            if (!oldEmpty) {
                if (newEmpty) {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                        vault.extractItem(realSlot, oldStack.count(), false);
                        markEdited(pos, oldStack);
                    }
                } else if (oldStack.itemId().equals(newStack.itemId())
                        && Objects.equals(oldStack.data(), newStack.data())) {
                    if (newStack.count() < oldStack.count()) {
                        if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                            vault.extractItem(realSlot, oldStack.count() - newStack.count(), false);
                            markEdited(pos, newStack);
                        }
                    } else if (newStack.count() > oldStack.count()) {
                        if (!VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                            ItemStackData delta = newStack.withCount(newStack.count() - oldStack.count());
                            vault.insertItem(delta, false);
                            markEdited(pos, newStack);
                        }
                    }
                } else {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                        vault.extractItem(realSlot, oldStack.count(), false);
                    }
                    if (!VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        vault.insertItem(newStack, false);
                    }
                    markEdited(pos, newStack);
                }
            } else if (!newEmpty && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                vault.insertItem(newStack, false);
                markEdited(pos, newStack);
            }
            syncOpenSlotOrder(pos, vault, state);
        }

        @Override
        public boolean canInsert(int slot, ResourceId itemId) {
            if (VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                return false;
            }
            if (world.isClientSide()) {
                return slot >= 0 && slot < getSlotCount();
            }
            Optional<VaultAccess> vaultOpt = vault();
            if (vaultOpt.isEmpty()) {
                return false;
            }
            VaultAccess vault = vaultOpt.get();
            ItemStackData remainder = vault.insertItem(ItemStackData.of(itemId, 1), true);
            return remainder == null || remainder.isEmpty();
        }

        @Override
        public boolean canExtract(int slot) {
            return !VaultConfig.PREVENT_ITEM_RETRIEVAL.get();
        }

        @Override
        public ItemStackData insertDirect(ItemStackData stack, boolean simulate) {
            if (stack == null || stack.isEmpty()) {
                return ItemStackData.EMPTY;
            }
            if (VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                return stack;
            }
            if (world.isClientSide()) {
                return null;
            }
            Optional<VaultAccess> vaultOpt = vault();
            if (vaultOpt.isEmpty()) {
                return stack;
            }
            VaultAccess vault = vaultOpt.get();
            if (simulate) {
                ItemStackData rem = vault.insertItem(stack, true);
                return rem == null ? ItemStackData.EMPTY : rem;
            }
            ItemStackData rem = insertChunked(vault, stack, stack.count());
            if (rem.count() < stack.count()) {
                markEdited(pos, stack);
                SessionState state = session(world, pos);
                if (state.groupedMode) {
                    syncOpenGroupedOrder(vault, state);
                } else {
                    syncOpenSlotOrder(pos, vault, state);
                }
            }
            return rem;
        }

        @Override
        public boolean containsMatching(ItemStackData stack) {
            if (stack == null || stack.isEmpty() || world.isClientSide()) {
                return false;
            }
            Optional<VaultAccess> vaultOpt = vault();
            if (vaultOpt.isEmpty()) {
                return false;
            }
            VaultAccess vault = vaultOpt.get();
            ItemKey key = ItemKey.of(stack);
            int slotCount = vault.getSlotCount();
            for (int i = 0; i < slotCount; i++) {
                if (key.matches(vault.getStack(i))) {
                    return true;
                }
            }
            return false;
        }
    }
}
