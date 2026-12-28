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

    private static final String ACTION_SEARCH = "search";
    private static final String ACTION_JEI_SYNC = "jei_sync";
    private static final String ACTION_TOGGLE_LOCK = "toggle_lock";
    private static final String ACTION_PREV_PAGE = "prev_page";
    private static final String ACTION_NEXT_PAGE = "next_page";

    private static final String TAG_POS = "pos";
    private static final String TAG_SCROLL_ROW = "scrollRow";
    private static final String TAG_SEARCH = "search";
    private static final String TAG_JEI_SYNC = "jeiSync";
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

    // Player-wide saved recipe viewer sync preference (separate client/server fields avoid double-stepping in singleplayer)
    private static volatile int clientJeiSyncMode = VaultConfig.getSavedJeiSyncMode();
    private static volatile int serverJeiSyncMode = VaultConfig.getSavedJeiSyncMode();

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
        final List<ItemKey> groupedOrder = new ArrayList<>();
        final List<Integer> slotOrder = new ArrayList<>();
        final Set<Integer> knownOccupied = new HashSet<>();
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
        state.groupedOrder.clear();
        state.slotOrder.clear();
        state.knownOccupied.clear();
        if (!world.isClientSide()) {
            CreateWorldService.INSTANCE.getVault(world, pos).ifPresent(vault -> {
                if (state.groupedMode) {
                    initSortedGroupedOrder(vault, state);
                } else {
                    initSortedSlotOrder(vault, state);
                }
            });
        }
    }

    private static void initSortedGroupedOrder(VaultAccess vault, SessionState state) {
        Map<ItemKey, Long> totals = new LinkedHashMap<>();
        int slotCount = vault.getSlotCount();
        for (int i = 0; i < slotCount; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty()) continue;
            ItemKey key = ItemKey.of(stack);
            totals.merge(key, (long) stack.count(), Long::sum);
        }
        List<ItemKey> keys = new ArrayList<>(totals.keySet());
        Comparator<ItemKey> comp = state.itemOrder == VaultItemOrder.ALPHABETIC
                ? Comparator.comparing((ItemKey k) -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingLong((ItemKey k) -> totals.getOrDefault(k, 0L)).reversed())
                : Comparator.comparingLong((ItemKey k) -> totals.getOrDefault(k, 0L)).reversed()
                        .thenComparing(k -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER);
        keys.sort(comp);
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

    private static void initSortedSlotOrder(VaultAccess vault, SessionState state) {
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
        Comparator<Integer> comp = state.itemOrder == VaultItemOrder.ALPHABETIC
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
        occupied.sort(comp);

        state.slotOrder.clear();
        state.slotOrder.addAll(occupied);
        state.slotOrder.addAll(empty);
        state.knownOccupied.clear();
        state.knownOccupied.addAll(occupied);
    }

    /**
     * Keeps existing slot positions stable while open; places any newly occupied slots right after the last occupied slot.
     */
    private static void syncOpenSlotOrder(VaultAccess vault, SessionState state) {
        int slotCount = vault.getSlotCount();
        if (state.slotOrder.size() != slotCount) {
            initSortedSlotOrder(vault, state);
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

    @Override
    public void writeSyncData(WorldAccess world, BlockPos pos, DataTag out) {
        SessionState state = session(world, pos);
        int syncMode = world.isClientSide() ? clientJeiSyncMode : serverJeiSyncMode;
        out.putInt(TAG_SCROLL_ROW, state.scrollRow);
        out.putString(TAG_SEARCH, state.search);
        out.putInt(TAG_JEI_SYNC, syncMode);
        if (VaultConfig.UI_STYLE.get() == VaultUiStyle.LEGACY) {
            out.putInt("revel_recipe_viewer_sync", syncMode);
        } else {
            CreateGui.applyStockKeeperBehavior(out, syncMode, 194, 36, 12, 110);
        }
    }

    @Override
    public ItemInventory getInventory(WorldAccess world, BlockPos pos) {
        return new VaultScrollInventory(world, pos);
    }

    @Override
    public ScreenSettings buildScreen(WorldAccess world, BlockPos pos, DataTag syncData) {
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
        VaultTheme theme = VaultTheme.resolve(darkMode, resolveVaultColor(world, pos));

        ScreenSettings.Builder builder = ScreenSettings.builder("")
                .size(210, 222)
                .syncIntervalTicks(5)
                .showPlayerInventory(true);

        // Main frame matching classic 210x222 Legacy VaultScreen
        builder.addWidget(new PanelWidget("bg", 0, 0, 210, 222, theme.backgroundRgb(), theme.outlineRgb()));

        // Header: Localized vault title, search box, optional lock button
        ResourceId blockId = world.getBlockId(pos);
        String titleText = (blockId != null && !blockId.path().isEmpty())
                ? ("key:block." + blockId.namespace() + "." + blockId.path())
                : "Item Vault";
        builder.addWidget(new LabelWidget("title", 8, 6, titleText, theme.titleRgb(), false, darkMode));
        builder.addWidget(new TextFieldWidget("search", 117, 4, 70, 12, search, "Search", 50, ACTION_SEARCH));
        if (resolveLockEnabled(world, pos)) {
            boolean locked = resolveLocked(world, pos);
            builder.addWidget(new ButtonWidget("lock_btn", 188, 4, 14, 12, locked ? "L" : "U", ACTION_TOGGLE_LOCK, true)
                    .withTooltip(CreateGui.lockButtonTooltip(locked)));
        }

        // Vault 9x6 grid background + interactive slots
        builder.addWidget(new PanelWidget("grid_bg", 7, 17, 162, 108, theme.gridBgRgb(), theme.outlineRgb()));
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                int slotIndex = row * COLUMNS + col;
                int sx = 7 + col * 18;
                int sy = 17 + row * 18;
                builder.addWidget(new PanelWidget("vslot_bg_" + row + "_" + col, sx, sy, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
                if (slotIndex < visibleSlots) {
                    builder.addWidget(new SlotWidget(
                            "vslot_" + row + "_" + col,
                            slotIndex,
                            sx + 1, sy + 1,
                            allowInsert,
                            allowExtract
                    ));
                }
            }
        }

        // Player inventory slot frames aligned with RevelContainerMenu (width=210 -> invX = (210-176)/2+8 = 25, invY = 140, hotbarY = 198)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = 24 + col * 18;
                int sy = 139 + row * 18;
                builder.addWidget(new PanelWidget("pslot_" + row + "_" + col, sx, sy, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
            }
        }
        for (int col = 0; col < 9; col++) {
            int sx = 24 + col * 18;
            builder.addWidget(new PanelWidget("hslot_" + col, sx, 197, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
        }

        // Right sidebar: <, >, PAGE box, vertical fullness bar
        builder.addWidget(new ButtonWidget("prev_btn", 177, 17, 25, 20, "<", ACTION_PREV_PAGE, currentPage > 0));
        builder.addWidget(new ButtonWidget("next_btn", 177, 42, 25, 20, ">", ACTION_NEXT_PAGE, currentPage + 1 < totalPages));

        builder.addWidget(new PanelWidget("page_box", 177, 67, 25, 40, theme.infoBgRgb(), theme.outlineRgb()));
        builder.addWidget(new LabelWidget("page_hdr", 189, 75, "PAGE", darkMode ? 0x777777 : 0xFFFFFF, true, false));
        builder.addWidget(new LabelWidget("page_num", 189, 89, (currentPage + 1) + "/" + totalPages, darkMode ? 0xFF8800 : 0xFFFFFF, true, false));

        long totalItems = resolveTotalItems(world, pos);
        long capacity = Math.max(1L, resolveCapacity(world, pos));
        int occupied = resolveOccupiedSlots(world, pos);
        float itemRatio = (float) totalItems / (float) capacity;
        float slotRatio = totalSlots > 0 ? (float) occupied / (float) totalSlots : 0.0f;
        float fullness = Math.max(0.0f, Math.min(1.0f, Math.max(itemRatio, slotRatio)));
        int barColor = VaultTheme.interpolatedFullnessColor(fullness);
        String percentStr = fullness >= 1.0f ? "100%"
                : fullness <= 0.0f ? "0%"
                : String.format("%.1f%%", Math.max(0.1f, Math.min(99.9f, fullness * 100.0f)));
        String tooltip = String.format("%s Full — Items: %s / %s | Slots: %d / %d",
                percentStr,
                VaultAggregator.formatCount(totalItems),
                VaultAggregator.formatCount(capacity),
                occupied,
                totalSlots);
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
                .size(224, 262)
                .syncIntervalTicks(5)
                .showPlayerInventory(true);

        // 1. Top title ribbon (accent-tinted for Vibrant Vaults)
        builder.addWidget(TextureWidget.of("bg_header_ribbon", 0, 0, 224, 16, CreateGui.STOCK_KEEPER_TEXTURE, 16, 0)
                .withTint(tint.ribbonTintRgb()));

        // Search row: tinted outer casing rails + natural dark-oak search bar interior
        builder.addWidget(TextureWidget.of("bg_search_l", 8, 16, 8, 20, CreateGui.STOCK_KEEPER_TEXTURE, 24, 16)
                .withTint(tint.trimTintRgb()));
        builder.addWidget(TextureWidget.of("bg_search_mid", 16, 16, 192, 20, CreateGui.STOCK_KEEPER_TEXTURE, 32, 16));
        builder.addWidget(TextureWidget.of("bg_search_r", 208, 16, 8, 20, CreateGui.STOCK_KEEPER_TEXTURE, 224, 16)
                .withTint(tint.trimTintRgb()));

        // 2. Repeatable body (y = 36..144, 108px = 6 rows): tinted outer casing rails + natural oak interior
        for (int i = 0; i < 5; i++) {
            int y = 36 + i * 20;
            builder.addWidget(TextureWidget.of("bg_body_l_" + i, 8, y, 8, 20, CreateGui.STOCK_KEEPER_TEXTURE, 24, 48)
                    .withTint(tint.trimTintRgb()));
            builder.addWidget(TextureWidget.of("bg_body_m_" + i, 16, y, 192, 20, CreateGui.STOCK_KEEPER_TEXTURE, 32, 48));
            builder.addWidget(TextureWidget.of("bg_body_r_" + i, 208, y, 8, 20, CreateGui.STOCK_KEEPER_TEXTURE, 224, 48)
                    .withTint(tint.trimTintRgb()));
        }
        builder.addWidget(TextureWidget.of("bg_body_l_5", 8, 136, 8, 8, CreateGui.STOCK_KEEPER_TEXTURE, 24, 48)
                .withTint(tint.trimTintRgb()));
        builder.addWidget(TextureWidget.of("bg_body_m_5", 16, 136, 192, 8, CreateGui.STOCK_KEEPER_TEXTURE, 32, 48));
        builder.addWidget(TextureWidget.of("bg_body_r_5", 208, 136, 8, 8, CreateGui.STOCK_KEEPER_TEXTURE, 224, 48)
                .withTint(tint.trimTintRgb()));

        // 3. Beveled bottom rim (y = 144..160, accent-tinted for Vibrant Vaults)
        builder.addWidget(TextureWidget.of("bg_footer", 8, 144, 208, 16, CreateGui.STOCK_KEEPER_TEXTURE, 24, 144)
                .withTint(tint.trimTintRgb()));

        // 4. Arrow-free Create Player Inventory panel centered at x = 24 (y = 162..262, untouched natural silver)
        CreateGui.addArrowFreePlayerInventory(builder, 24, 162);

        // 5. Header title (vault block's localized display name) on painted ribbon, natural Create JEI sync icon button + tooltip, borderless search bar
        ResourceId blockId = world.getBlockId(pos);
        String titleText = (blockId != null && !blockId.path().isEmpty())
                ? ("key:block." + blockId.namespace() + "." + blockId.path())
                : "Item Vault";
        builder.addWidget(new LabelWidget("title", 112, 4, titleText, tint.titleRgb(), true, false));

        CreateGui.addJeiSyncButton(builder, 25, 18, jeiSyncMode, ACTION_JEI_SYNC);

        builder.addWidget(new TextFieldWidget("search", 65, 22, 108, 10, search, "Search...", 50, ACTION_SEARCH));

        // Optional Create Stock Keeper lock/unlock button (controlled by server config enableVaultLocking)
        if (resolveLockEnabled(world, pos)) {
            boolean locked = resolveLocked(world, pos);
            CreateGui.addLockButton(builder, 186, 18, locked, ACTION_TOGGLE_LOCK);
        }

        // 6. Centered interactive natural oak vault slots scaled to actual vault capacity (up to 9x6 = 54 visible)
        for (int slotIndex = 0; slotIndex < visibleSlots; slotIndex++) {
            int row = slotIndex / COLUMNS;
            int col = slotIndex % COLUMNS;
            int sx = 31 + col * 18;
            int sy = 36 + row * 18;
            CreateGui.addStockKeeperSlotBg(builder, "vslot_bg_" + row + "_" + col, sx, sy);
            builder.addWidget(new SlotWidget(
                    "vslot_" + row + "_" + col,
                    slotIndex,
                    sx + 1, sy + 1,
                    allowInsert,
                    allowExtract
            ));
        }

        // 7. Create scrollbar thumb (accent-tinted for Vibrant Vaults, only shown when vault exceeds visible slots)
        if (maxScrollRow > 0) {
            int thumbY = 37 + Math.round((88.0f * scrollRow) / maxScrollRow);
            CreateGui.addScrollbarThumb(builder, 197, thumbY, tint.ribbonTintRgb());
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

    private static boolean matchesSearch(ResourceId id, String filter) {
        return id.path().toLowerCase(Locale.ROOT).contains(filter)
                || id.namespace().toLowerCase(Locale.ROOT).contains(filter)
                || VaultAggregator.prettyName(id).toLowerCase(Locale.ROOT).contains(filter);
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

    private static void insertChunked(VaultAccess vault, ItemStackData template, long amount) {
        long remaining = amount;
        while (remaining > 0L) {
            int chunk = (int) Math.min(64L, remaining);
            ItemStackData remainder = vault.insertItem(template.withCount(chunk), false);
            int leftover = remainder == null || remainder.isEmpty() ? 0 : remainder.count();
            int inserted = chunk - leftover;
            if (inserted <= 0) {
                break;
            }
            remaining -= inserted;
        }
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
                if (matchesSearch(stack.itemId(), filter)) {
                    ItemKey key = ItemKey.of(stack);
                    matchingTotals.merge(key, (long) stack.count(), Long::sum);
                }
            }
            List<ItemKey> matching = new ArrayList<>(matchingTotals.keySet());
            Comparator<ItemKey> comp = state.itemOrder == VaultItemOrder.ALPHABETIC
                    ? Comparator.comparing((ItemKey k) -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(Comparator.comparingLong((ItemKey k) -> matchingTotals.getOrDefault(k, 0L)).reversed())
                    : Comparator.comparingLong((ItemKey k) -> matchingTotals.getOrDefault(k, 0L)).reversed()
                            .thenComparing(k -> VaultAggregator.prettyName(k.itemId()), String.CASE_INSENSITIVE_ORDER);
            matching.sort(comp);
            return (targetIdx >= 0 && targetIdx < matching.size()) ? matching.get(targetIdx) : null;
        }

        private int mapSlotIndex(VaultAccess vault, SessionState state, int visibleIndex) {
            syncOpenSlotOrder(vault, state);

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
                } else if (matchesSearch(stack.itemId(), filter)) {
                    matching.add(i);
                }
            }
            Comparator<Integer> comp = state.itemOrder == VaultItemOrder.ALPHABETIC
                    ? Comparator.comparing((Integer i) -> {
                                ItemStackData s = vault.getStack(i);
                                return s == null ? "" : VaultAggregator.prettyName(s.itemId());
                            }, String.CASE_INSENSITIVE_ORDER)
                    : Comparator.<Integer>comparingInt(i -> {
                                ItemStackData s = vault.getStack(i);
                                return s == null ? 0 : s.count();
                            }).reversed();
            matching.sort(comp);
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
                        syncOpenGroupedOrder(vault, state);
                    }
                    return;
                }
                long oldTotal = sumForKey(vault, existingKey);
                if (newEmpty) {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get() && oldTotal > 0L) {
                        extractForKey(vault, existingKey, oldTotal);
                    }
                } else if (existingKey.matches(newStack)) {
                    long delta = newStack.count() - oldTotal;
                    if (delta < 0L && !VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                        extractForKey(vault, existingKey, -delta);
                    } else if (delta > 0L && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        insertChunked(vault, newStack, delta);
                    }
                } else {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get() && oldTotal > 0L) {
                        extractForKey(vault, existingKey, oldTotal);
                    }
                    if (!VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        insertChunked(vault, newStack, newStack.count());
                    }
                }
                syncOpenGroupedOrder(vault, state);
                return;
            }

            int realSlot = mapSlotIndex(vault, state, slot);
            if (realSlot < 0) {
                if (!newEmpty && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                    vault.insertItem(newStack, false);
                    syncOpenSlotOrder(vault, state);
                }
                return;
            }

            ItemStackData oldStack = vault.getStack(realSlot);
            boolean oldEmpty = oldStack == null || oldStack.isEmpty();

            if (!oldEmpty) {
                if (newEmpty) {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                        vault.extractItem(realSlot, oldStack.count(), false);
                    }
                } else if (oldStack.itemId().equals(newStack.itemId())
                        && Objects.equals(oldStack.data(), newStack.data())) {
                    if (newStack.count() < oldStack.count()) {
                        if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                            vault.extractItem(realSlot, oldStack.count() - newStack.count(), false);
                        }
                    } else if (newStack.count() > oldStack.count()) {
                        if (!VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                            ItemStackData delta = newStack.withCount(newStack.count() - oldStack.count());
                            vault.insertItem(delta, false);
                        }
                    }
                } else {
                    if (!VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
                        vault.extractItem(realSlot, oldStack.count(), false);
                    }
                    if (!VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                        vault.insertItem(newStack, false);
                    }
                }
            } else if (!newEmpty && !VaultConfig.PREVENT_ITEM_INSERTION.get()) {
                vault.insertItem(newStack, false);
            }
            syncOpenSlotOrder(vault, state);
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
    }
}
