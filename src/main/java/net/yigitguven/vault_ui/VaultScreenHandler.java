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
    public static final int ROWS = 5;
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
        int slotBg = darkMode ? 0x1A1D24 : 0x7A7A7A;
        int slotBorder = darkMode ? 0x0E1014 : 0x555555;

        ScreenSettings.Builder builder = ScreenSettings.builder("vault_ui.screen.title")
                .size(224, 150)
                .syncIntervalTicks(5)
                .showPlayerInventory(false);

        // Main themed frame
        builder.addWidget(new PanelWidget("bg", 0, 0, 224, 150, theme.backgroundRgb(), theme.borderRgb()));
        builder.addWidget(new PanelWidget("grid_bg", 8, 35, 184, 94, theme.panelRgb(), theme.borderRgb()));

        // Header controls
        builder.addWidget(LabelWidget.colored("title", 10, 6, "Item Vault", theme.textRgb()));
        builder.addWidget(new TextFieldWidget("search", 8, 17, 114, 14, search, "Search...", 64, ACTION_SEARCH));
        builder.addWidget(ButtonWidget.colored("sort_btn", 125, 16, 46, 15, sortMode.label(), ACTION_SORT, theme.accentRgb()));
        builder.addWidget(ButtonWidget.of("theme_btn", 174, 16, 18, 15, darkMode ? "D" : "L", ACTION_THEME));
        builder.addWidget(ButtonWidget.colored("deposit_btn", 196, 16, 20, 15, "+", ACTION_DEPOSIT_HAND, theme.accentRgb()));

        // Draw 9x5 recessed slot cells for crisp Minecraft-like grid look
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLUMNS; col++) {
                int sx = 10 + col * 20;
                int sy = 37 + row * 18;
                builder.addWidget(new PanelWidget("slot_" + row + "_" + col, sx, sy, 18, 18, slotBg, slotBorder));
            }
        }

        if (hasData) {
            int totalPages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            page = Math.max(0, Math.min(page, totalPages - 1));
            state.page = page;

            // Fullness bar
            float itemRatio = (float) totalItems / (float) capacity;
            float slotRatio = totalSlots > 0 ? (float) occupied / (float) totalSlots : 0.0f;
            float fullness = Math.max(itemRatio, slotRatio);
            String tooltip = String.format("%s / %s items (%d / %d slots)",
                    VaultAggregator.formatCount(totalItems),
                    VaultAggregator.formatCount(capacity),
                    occupied,
                    totalSlots);
            builder.addWidget(ProgressBarWidget.verticalBar("fullness", 199, 35, 14, 54, fullness, theme.accentRgb(), tooltip));

            // Paging controls
            builder.addWidget(new ButtonWidget("prev_btn", 196, 93, 20, 12, "<", ACTION_PREV_PAGE, page > 0));
            builder.addWidget(new LabelWidget("page_lbl", 206, 108, (page + 1) + "/" + totalPages, theme.textRgb(), true, false));
            builder.addWidget(new ButtonWidget("next_btn", 196, 117, 20, 12, ">", ACTION_NEXT_PAGE, page + 1 < totalPages));

            // Populate aggregated 9x5 item grid
            int start = page * PAGE_SIZE;
            for (int idx = 0; idx < PAGE_SIZE && start + idx < items.size(); idx++) {
                VaultAggregator.AggregatedItem entry = items.get(start + idx);
                int col = idx % COLUMNS;
                int row = idx / COLUMNS;
                int x = 10 + col * 20;
                int y = 37 + row * 18;
                String itemTooltip = VaultAggregator.prettyName(entry.itemId())
                        + " x" + entry.totalCount()
                        + " (Click to take stack)";
                builder.addWidget(new ItemIconWidget("icon_" + idx, x + 1, y + 1, entry.itemId(), itemTooltip));
                builder.addWidget(ButtonWidget.of(
                        "take_" + idx,
                        x, y + 11, 18, 7,
                        VaultAggregator.formatCount(entry.totalCount()),
                        ACTION_TAKE_PREFIX + entry.itemId()
                ));
            }

            // Status footer
            String status = String.format("%s / %s items  |  %d / %d slots",
                    VaultAggregator.formatCount(totalItems),
                    VaultAggregator.formatCount(capacity),
                    occupied,
                    totalSlots);
            builder.addWidget(LabelWidget.colored("status", 10, 134, status, theme.textRgb()));
        } else {
            builder.addWidget(new LabelWidget("empty", 100, 78, "Syncing vault...", theme.textRgb(), true, false));
            builder.addWidget(LabelWidget.colored("status", 10, 134, "Right-click vault again to refresh", theme.textRgb()));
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
