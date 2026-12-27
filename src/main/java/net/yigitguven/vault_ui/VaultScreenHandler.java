package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.BlockPos;
import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.Vec3;
import com.reveltechnologies.revel_lib.api.data.DataTag;
import com.reveltechnologies.revel_lib.api.item.ItemStackData;
import com.reveltechnologies.revel_lib.api.network.NetworkService;
import com.reveltechnologies.revel_lib.api.ui.ButtonWidget;
import com.reveltechnologies.revel_lib.api.ui.ItemIconWidget;
import com.reveltechnologies.revel_lib.api.ui.LabelWidget;
import com.reveltechnologies.revel_lib.api.ui.PanelWidget;
import com.reveltechnologies.revel_lib.api.ui.ProgressBarWidget;
import com.reveltechnologies.revel_lib.api.ui.ScreenHandler;
import com.reveltechnologies.revel_lib.api.ui.ScreenSettings;
import com.reveltechnologies.revel_lib.api.ui.TextFieldWidget;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import com.reveltechnologies.revel_lib.api.world.WorldAccess;
import net.yigitguven.create_shared.api.CreateWorldService;
import net.yigitguven.create_shared.api.storage.VaultAccess;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-loader Revel Lib {@link ScreenHandler} providing the unified Create Item Vault UI
 * with server-to-client vault inventory synchronization.
 */
public final class VaultScreenHandler implements ScreenHandler {
    public static final int COLUMNS = 9;
    public static final int ROWS = 6;
    public static final int PAGE_SIZE = COLUMNS * ROWS;

    private static final String ACTION_SEARCH = "search";
    private static final String ACTION_SORT = "sort";
    private static final String ACTION_THEME = "theme";
    private static final String ACTION_PREV_PAGE = "prev_page";
    private static final String ACTION_NEXT_PAGE = "next_page";
    private static final String ACTION_DEPOSIT_HAND = "deposit_hand";
    private static final String ACTION_TAKE_PREFIX = "take:";

    private static final String TAG_POS = "pos";
    private static final String TAG_PAGE = "page";
    private static final String TAG_SEARCH = "search";
    private static final String TAG_SORT = "sort";
    private static final String TAG_DARK = "dark";
    private static final String TAG_TOTAL_ITEMS = "totalItems";
    private static final String TAG_CAPACITY = "capacity";
    private static final String TAG_OCCUPIED = "occupied";
    private static final String TAG_TOTAL_SLOTS = "totalSlots";
    private static final String TAG_COLOR = "color";
    private static final String TAG_ITEMS = "items";
    private static final String TAG_ITEM_ID = "id";
    private static final String TAG_ITEM_COUNT = "count";
    private static final String TAG_ITEM_LAST_SLOT = "lastSlot";

    private static final Map<BlockPos, SessionState> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, DataTag> CLIENT_SNAPSHOTS = new ConcurrentHashMap<>();

    private static final class SessionState {
        int page = 0;
        String search = "";
        VaultSortMode sortMode = VaultConfig.SORT_MODE.get();
        boolean darkMode = VaultConfig.DARK_MODE.get();
    }

    private SessionState session(BlockPos pos) {
        return SESSIONS.computeIfAbsent(pos, p -> new SessionState());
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
        tag.putLong(TAG_TOTAL_ITEMS, vault.getTotalItemCount());
        tag.putLong(TAG_CAPACITY, vault.getEstimatedCapacity());
        tag.putInt(TAG_OCCUPIED, vault.getOccupiedSlots());
        tag.putInt(TAG_TOTAL_SLOTS, vault.getSlotCount());
        vault.getVaultColor().ifPresent(c -> tag.putString(TAG_COLOR, c));

        List<VaultAggregator.AggregatedItem> aggregated = VaultAggregator.aggregate(vault, "", VaultSortMode.COUNT);
        List<DataTag> itemTags = new ArrayList<>(aggregated.size());
        for (VaultAggregator.AggregatedItem entry : aggregated) {
            DataTag itemTag = new DataTag();
            itemTag.putResourceId(TAG_ITEM_ID, entry.itemId());
            itemTag.putLong(TAG_ITEM_COUNT, entry.totalCount());
            itemTag.putInt(TAG_ITEM_LAST_SLOT, entry.lastSlot());
            itemTags.add(itemTag);
        }
        tag.putTagList(TAG_ITEMS, itemTags);

        if (player != null) {
            NetworkService.INSTANCE.sendToPlayer(player.uuid(), VaultUiMod.VAULT_SYNC_PACKET, tag);
        } else {
            NetworkService.INSTANCE.sendToTracking(pos, VaultUiMod.VAULT_SYNC_PACKET, tag);
        }
    }

    @Override
    public void writeSyncData(WorldAccess world, BlockPos pos, DataTag out) {
        SessionState state = session(pos);
        out.putInt(TAG_PAGE, state.page);
        out.putString(TAG_SEARCH, state.search);
        out.putString(TAG_SORT, state.sortMode.name());
        out.putBoolean(TAG_DARK, state.darkMode);
    }

    @Override
    public ScreenSettings buildScreen(WorldAccess world, BlockPos pos, DataTag syncData) {
        SessionState state = session(pos);
        int page = syncData.getInt(TAG_PAGE, state.page);
        String search = syncData.getString(TAG_SEARCH, state.search);
        VaultSortMode sortMode = parseSortMode(syncData.getString(TAG_SORT, state.sortMode.name()));
        boolean darkMode = syncData.getBoolean(TAG_DARK, state.darkMode);

        // Prefer live server VaultAccess on server; use synced snapshot on client when available
        Optional<VaultAccess> liveVaultOpt = world.isClientSide() ? Optional.empty() : CreateWorldService.INSTANCE.getVault(world, pos);
        DataTag snapshot = CLIENT_SNAPSHOTS.get(pos);

        List<VaultAggregator.AggregatedItem> items;
        long totalItems;
        long capacity;
        int occupied;
        int totalSlots;
        String vaultColor;
        boolean hasData;

        if (liveVaultOpt.isPresent()) {
            VaultAccess vault = liveVaultOpt.get();
            items = VaultAggregator.aggregate(vault, search, sortMode);
            totalItems = vault.getTotalItemCount();
            capacity = Math.max(1L, vault.getEstimatedCapacity());
            occupied = vault.getOccupiedSlots();
            totalSlots = vault.getSlotCount();
            vaultColor = vault.getVaultColor().orElse(null);
            hasData = true;
        } else if (snapshot != null) {
            items = readItemsFromSnapshot(snapshot, search, sortMode);
            totalItems = snapshot.getLong(TAG_TOTAL_ITEMS, 0L);
            capacity = Math.max(1L, snapshot.getLong(TAG_CAPACITY, 1L));
            occupied = snapshot.getInt(TAG_OCCUPIED, 0);
            totalSlots = snapshot.getInt(TAG_TOTAL_SLOTS, 0);
            vaultColor = snapshot.contains(TAG_COLOR) ? snapshot.getString(TAG_COLOR) : null;
            hasData = true;
        } else {
            items = List.of();
            totalItems = 0L;
            capacity = 1L;
            occupied = 0;
            totalSlots = 0;
            vaultColor = null;
            hasData = false;
        }

        VaultTheme theme = VaultTheme.resolve(darkMode, vaultColor);

        ScreenSettings.Builder builder = ScreenSettings.builder("")
                .size(210, 222)
                .syncIntervalTicks(5)
                .showPlayerInventory(true);

        // Main frame matching original 1.21.1 VaultScreen (210 x 222)
        builder.addWidget(new PanelWidget("bg", 0, 0, 210, 222, theme.backgroundRgb(), theme.outlineRgb()));

        // Header controls: Title (top-left), Search box (117, 4, 70x12), Sort icon button (188, 4, 14x12)
        builder.addWidget(new LabelWidget("title", 8, 6, "Item Vault", theme.titleRgb(), false, darkMode));
        builder.addWidget(new TextFieldWidget("search", 117, 4, 70, 12, search, "Search", 50, ACTION_SEARCH));
        builder.addWidget(new ButtonWidget("sort_btn", 188, 4, 14, 12, sortMode.icon(), ACTION_SORT, true));

        // Vault 9x6 grid background (7, 17, 162x108)
        builder.addWidget(new PanelWidget("grid_bg", 7, 17, 162, 108, theme.gridBgRgb(), theme.outlineRgb()));
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                int sx = 7 + col * 18;
                int sy = 17 + row * 18;
                builder.addWidget(new PanelWidget("vslot_" + row + "_" + col, sx, sy, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
            }
        }

        // Player inventory slot backgrounds aligned with RevelContainerMenu (invY = 222 - 82 = 140, hotbarY = 222 - 24 = 198)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = 7 + col * 18;
                int sy = 139 + row * 18;
                builder.addWidget(new PanelWidget("pslot_" + row + "_" + col, sx, sy, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
            }
        }
        for (int col = 0; col < 9; col++) {
            int sx = 7 + col * 18;
            builder.addWidget(new PanelWidget("hslot_" + col, sx, 197, 18, 18, theme.slotBgRgb(), theme.slotBorderRgb()));
        }

        int totalPages = hasData ? Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE) : 1;
        page = Math.max(0, Math.min(page, totalPages - 1));
        state.page = page;

        // Right sidebar (x = 177, width = 25): <, >, PAGE box, vertical fullness bar
        builder.addWidget(new ButtonWidget("prev_btn", 177, 17, 25, 20, "<", ACTION_PREV_PAGE, hasData && page > 0));
        builder.addWidget(new ButtonWidget("next_btn", 177, 42, 25, 20, ">", ACTION_NEXT_PAGE, hasData && page + 1 < totalPages));

        builder.addWidget(new PanelWidget("page_box", 177, 67, 25, 40, theme.infoBgRgb(), theme.outlineRgb()));
        builder.addWidget(new LabelWidget("page_hdr", 189, 75, "PAGE", darkMode ? 0x777777 : 0xFFFFFF, true, false));
        builder.addWidget(new LabelWidget("page_num", 189, 89, (page + 1) + "/" + totalPages, darkMode ? 0xFF8800 : 0xFFFFFF, true, false));

        if (hasData) {
            float itemRatio = (float) totalItems / (float) capacity;
            float slotRatio = totalSlots > 0 ? (float) occupied / (float) totalSlots : 0.0f;
            float fullness = Math.max(itemRatio, slotRatio);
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

            // Populate aggregated 9x6 item grid
            int start = page * PAGE_SIZE;
            for (int idx = 0; idx < PAGE_SIZE && start + idx < items.size(); idx++) {
                VaultAggregator.AggregatedItem entry = items.get(start + idx);
                int col = idx % COLUMNS;
                int row = idx / COLUMNS;
                int ix = 8 + col * 18;
                int iy = 18 + row * 18;
                String itemTooltip = VaultAggregator.prettyName(entry.itemId())
                        + " x" + entry.totalCount()
                        + " (Click to take stack)";
                builder.addWidget(new ItemIconWidget("icon_" + idx, ix, iy, entry.itemId(), itemTooltip));
                builder.addWidget(ButtonWidget.of(
                        "take_" + idx,
                        ix - 1, iy + 10, 18, 7,
                        VaultAggregator.formatCount(entry.totalCount()),
                        ACTION_TAKE_PREFIX + entry.itemId()
                ));
            }
        } else {
            builder.addWidget(ProgressBarWidget.verticalBar("fullness", 177, 115, 25, 100, 0.0f, 0x00FF00, "Syncing vault..."));
            builder.addWidget(new LabelWidget("empty", 88, 67, "Syncing...", theme.titleRgb(), true, false));
        }

        return builder.build();
    }

    private static List<VaultAggregator.AggregatedItem> readItemsFromSnapshot(
            DataTag snapshot, String searchQuery, VaultSortMode sortMode
    ) {
        String filter = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<VaultAggregator.AggregatedItem> result = new ArrayList<>();
        for (DataTag itemTag : snapshot.getTagList(TAG_ITEMS)) {
            ResourceId id = itemTag.getResourceId(TAG_ITEM_ID);
            if (id == null) {
                continue;
            }
            long count = itemTag.getLong(TAG_ITEM_COUNT, 0L);
            if (count <= 0L) {
                continue;
            }
            int lastSlot = itemTag.getInt(TAG_ITEM_LAST_SLOT, 0);
            if (filter.isEmpty()
                    || id.path().toLowerCase(Locale.ROOT).contains(filter)
                    || id.namespace().toLowerCase(Locale.ROOT).contains(filter)
                    || VaultAggregator.prettyName(id).toLowerCase(Locale.ROOT).contains(filter)) {
                result.add(new VaultAggregator.AggregatedItem(id, count, lastSlot, lastSlot));
            }
        }
        Comparator<VaultAggregator.AggregatedItem> comparator = switch (sortMode) {
            case COUNT -> Comparator.comparingLong(VaultAggregator.AggregatedItem::totalCount).reversed()
                    .thenComparing(e -> e.itemId().path());
            case LAST_EDITED -> Comparator.comparingInt(VaultAggregator.AggregatedItem::lastSlot).reversed()
                    .thenComparing(e -> e.itemId().path());
            case NAME -> Comparator.comparing(e -> VaultAggregator.prettyName(e.itemId()), String.CASE_INSENSITIVE_ORDER);
            case MOD_ID -> Comparator.comparing((VaultAggregator.AggregatedItem e) -> e.itemId().namespace(), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(e -> e.itemId().path(), String.CASE_INSENSITIVE_ORDER);
        };
        result.sort(comparator);
        return result;
    }

    @Override
    public void onTextChanged(WorldAccess world, BlockPos pos, String actionId, String value) {
        if (ACTION_SEARCH.equals(actionId)) {
            SessionState state = session(pos);
            state.search = value == null ? "" : value;
            state.page = 0;
        }
    }

    @Override
    public void onButtonClick(WorldAccess world, BlockPos pos, String actionId) {
        SessionState state = session(pos);
        if (ACTION_SORT.equals(actionId)) {
            state.sortMode = state.sortMode.next();
            state.page = 0;
        } else if (ACTION_THEME.equals(actionId)) {
            state.darkMode = !state.darkMode;
        } else if (ACTION_PREV_PAGE.equals(actionId)) {
            state.page = Math.max(0, state.page - 1);
        } else if (ACTION_NEXT_PAGE.equals(actionId)) {
            state.page = state.page + 1;
        } else if (ACTION_DEPOSIT_HAND.equals(actionId)) {
            handleDepositHand(world, pos);
        } else if (actionId.startsWith(ACTION_TAKE_PREFIX)) {
            String itemStr = actionId.substring(ACTION_TAKE_PREFIX.length());
            handleTakeItem(world, pos, itemStr);
        }
    }

    private void handleDepositHand(WorldAccess world, BlockPos pos) {
        if (world.isClientSide()) {
            return;
        }
        Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
        Optional<PlayerAccess> playerOpt = world.getNearestPlayer(Vec3.blockCenter(pos), 8.0);
        if (vaultOpt.isEmpty() || playerOpt.isEmpty()) {
            return;
        }
        PlayerAccess player = playerOpt.get();
        ItemStackData held = player.mainHand();
        if (held == null || held.isEmpty()) {
            return;
        }
        ItemStackData remainder = VaultAggregator.deposit(vaultOpt.get(), held);
        int deposited = held.count() - (remainder == null ? 0 : remainder.count());
        if (deposited > 0) {
            player.sendActionBar("Deposited " + deposited + "x " + VaultAggregator.prettyName(held.itemId()));
            syncVault(world, pos, player);
        } else if (VaultConfig.PREVENT_ITEM_INSERTION.get()) {
            player.sendActionBar("Vault insertion is disabled by server config.");
        }
    }

    private void handleTakeItem(WorldAccess world, BlockPos pos, String itemIdStr) {
        if (world.isClientSide()) {
            return;
        }
        Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
        Optional<PlayerAccess> playerOpt = world.getNearestPlayer(Vec3.blockCenter(pos), 8.0);
        if (vaultOpt.isEmpty() || playerOpt.isEmpty()) {
            return;
        }
        PlayerAccess player = playerOpt.get();
        if (VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
            player.sendActionBar("Vault retrieval is disabled by server config.");
            return;
        }
        ResourceId targetId = ResourceId.parse(itemIdStr);
        ItemStackData extracted = VaultAggregator.extractMatching(vaultOpt.get(), targetId, 64);
        if (extracted != null && !extracted.isEmpty()) {
            player.giveItem(extracted);
            syncVault(world, pos, player);
        }
    }

    private static VaultSortMode parseSortMode(String raw) {
        try {
            return VaultSortMode.valueOf(raw);
        } catch (Exception ignored) {
            return VaultSortMode.COUNT;
        }
    }
}
