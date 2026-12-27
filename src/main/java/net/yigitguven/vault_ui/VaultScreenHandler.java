package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.BlockPos;
import com.reveltechnologies.revel_lib.api.data.DataTag;
import com.reveltechnologies.revel_lib.api.item.ItemStackData;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-loader Revel Lib {@link ScreenHandler} providing the unified Create Item Vault UI.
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

    private static final String TAG_PAGE = "page";
    private static final String TAG_SEARCH = "search";
    private static final String TAG_SORT = "sort";
    private static final String TAG_DARK = "dark";

    private static final Map<BlockPos, SessionState> SESSIONS = new ConcurrentHashMap<>();

    private static final class SessionState {
        int page = 0;
        String search = "";
        VaultSortMode sortMode = VaultConfig.SORT_MODE.get();
        boolean darkMode = VaultConfig.DARK_MODE.get();
    }

    private SessionState session(BlockPos pos) {
        return SESSIONS.computeIfAbsent(pos, p -> new SessionState());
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

        Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
        String vaultColor = vaultOpt.flatMap(VaultAccess::getVaultColor).orElse(null);
        VaultTheme theme = VaultTheme.resolve(darkMode, vaultColor);

        ScreenSettings.Builder builder = ScreenSettings.builder("vault_ui.screen.title")
                .size(224, 224)
                .syncIntervalTicks(5)
                .showPlayerInventory();

        // Main themed backdrop
        builder.addWidget(new PanelWidget("bg", 0, 0, 224, 224, theme.backgroundRgb(), theme.borderRgb()));
        builder.addWidget(new PanelWidget("grid_bg", 8, 34, 182, 92, theme.panelRgb(), theme.borderRgb()));

        // Header title + search box + sort/theme toggles
        builder.addWidget(LabelWidget.colored("title", 10, 7, "Item Vault", theme.textRgb()));
        builder.addWidget(new TextFieldWidget("search", 8, 18, 108, 14, search, "Search...", 64, ACTION_SEARCH));
        builder.addWidget(ButtonWidget.colored("sort_btn", 120, 17, 54, 15, sortMode.label(), ACTION_SORT, theme.accentRgb()));
        builder.addWidget(ButtonWidget.of("theme_btn", 177, 17, 16, 15, darkMode ? "D" : "L", ACTION_THEME));

        // Deposit held item shortcut button
        builder.addWidget(ButtonWidget.colored("deposit_btn", 196, 17, 20, 15, "+", ACTION_DEPOSIT_HAND, theme.accentRgb()));

        if (vaultOpt.isPresent()) {
            VaultAccess vault = vaultOpt.get();
            List<VaultAggregator.AggregatedItem> items = VaultAggregator.aggregate(vault, search, sortMode);
            int totalPages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            page = Math.max(0, Math.min(page, totalPages - 1));
            state.page = page;

            // Fullness bar on the right
            long totalItems = vault.getTotalItemCount();
            long capacity = Math.max(1L, vault.getEstimatedCapacity());
            int occupied = vault.getOccupiedSlots();
            int totalSlots = vault.getSlotCount();
            float itemRatio = (float) totalItems / (float) capacity;
            float slotRatio = totalSlots > 0 ? (float) occupied / (float) totalSlots : 0.0f;
            float fullness = Math.max(itemRatio, slotRatio);
            String tooltip = String.format("%s / %s items (%d / %d slots)",
                    VaultAggregator.formatCount(totalItems),
                    VaultAggregator.formatCount(capacity),
                    occupied,
                    totalSlots);
            builder.addWidget(ProgressBarWidget.verticalBar("fullness", 198, 36, 14, 62, fullness, theme.accentRgb(), tooltip));

            // Paging controls
            builder.addWidget(new ButtonWidget("prev_btn", 196, 102, 20, 12, "<", ACTION_PREV_PAGE, page > 0));
            builder.addWidget(LabelWidget.colored("page_lbl", 197, 116, (page + 1) + "/" + totalPages, theme.textRgb()));
            builder.addWidget(new ButtonWidget("next_btn", 196, 126, 20, 12, ">", ACTION_NEXT_PAGE, page + 1 < totalPages));

            // Aggregated 9x5 item grid
            int start = page * PAGE_SIZE;
            for (int idx = 0; idx < PAGE_SIZE && start + idx < items.size(); idx++) {
                VaultAggregator.AggregatedItem entry = items.get(start + idx);
                int col = idx % COLUMNS;
                int row = idx / COLUMNS;
                int x = 10 + col * 20;
                int y = 36 + row * 18;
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
        } else {
            builder.addWidget(LabelWidget.colored("empty", 16, 70, "Vault unavailable", theme.textRgb()));
        }

        return builder.build();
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
        Optional<PlayerAccess> playerOpt = world.getNearestPlayer(
                com.reveltechnologies.revel_lib.api.Vec3.blockCenter(pos), 8.0);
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
        } else if (VaultConfig.PREVENT_ITEM_INSERTION.get()) {
            player.sendActionBar("Vault insertion is disabled by server config.");
        }
    }

    private void handleTakeItem(WorldAccess world, BlockPos pos, String itemIdStr) {
        if (world.isClientSide()) {
            return;
        }
        Optional<VaultAccess> vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
        Optional<PlayerAccess> playerOpt = world.getNearestPlayer(
                com.reveltechnologies.revel_lib.api.Vec3.blockCenter(pos), 8.0);
        if (vaultOpt.isEmpty() || playerOpt.isEmpty()) {
            return;
        }
        PlayerAccess player = playerOpt.get();
        if (VaultConfig.PREVENT_ITEM_RETRIEVAL.get()) {
            player.sendActionBar("Vault retrieval is disabled by server config.");
            return;
        }
        var targetId = com.reveltechnologies.revel_lib.api.ResourceId.parse(itemIdStr);
        ItemStackData extracted = VaultAggregator.extractMatching(vaultOpt.get(), targetId, 64);
        if (extracted != null && !extracted.isEmpty()) {
            player.giveItem(extracted);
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
