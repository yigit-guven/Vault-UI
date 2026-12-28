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
import com.reveltechnologies.revel_lib.api.ui.ScreenHandler;
import com.reveltechnologies.revel_lib.api.ui.ScreenSettings;
import com.reveltechnologies.revel_lib.api.ui.SlotWidget;
import com.reveltechnologies.revel_lib.api.ui.TextFieldWidget;
import com.reveltechnologies.revel_lib.api.ui.TextureWidget;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import com.reveltechnologies.revel_lib.api.world.WorldAccess;
import net.yigitguven.create_shared.api.CreateWorldService;
import net.yigitguven.create_shared.api.storage.VaultAccess;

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

    private static final ResourceId TEX_STOCK_KEEPER = ResourceId.of("create", "textures/gui/stock_keeper.png");
    private static final ResourceId TEX_PLAYER_INV = ResourceId.of("create", "textures/gui/player_inventory.png");

    private static final String ACTION_SEARCH = "search";
    private static final String ACTION_JEI_SYNC = "jei_sync";
    private static final String ACTION_TOGGLE_LOCK = "toggle_lock";

    private static final String TAG_POS = "pos";
    private static final String TAG_SCROLL_ROW = "scrollRow";
    private static final String TAG_SEARCH = "search";
    private static final String TAG_JEI_SYNC = "jeiSync";
    private static final String TAG_TOTAL_SLOTS = "totalSlots";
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
        // Generic Revel Lib opt-in container UI flags
        out.putInt("revel_recipe_viewer_sync", syncMode);
        out.putBoolean("revel_single_item_take", true);
        out.putBoolean("revel_slot_bounce", true);
        out.putInt("revel_scrollbar_x", 194);
        out.putInt("revel_scrollbar_y", 36);
        out.putInt("revel_scrollbar_w", 12);
        out.putInt("revel_scrollbar_h", 110);
        out.putString("revel_scrollbar_action", "scrollbar");
        out.putString("revel_count_font_texture", "create:textures/gui/stock_keeper.png");
        out.putInt("revel_count_font_u", 48);
        out.putInt("revel_count_font_v", 177);
        out.putInt("revel_count_font_step", 6);
        out.putInt("revel_count_font_h", 7);
        out.putInt("revel_count_font_tex_w", 256);
        out.putInt("revel_count_font_tex_h", 256);
        out.putInt("revel_count_font_dot_u", 108);
        out.putInt("revel_count_font_k_u", 112);
        out.putInt("revel_count_font_m_u", 118);
        out.putInt("revel_count_font_b_u", 126);
    }

    @Override
    public ItemInventory getInventory(WorldAccess world, BlockPos pos) {
        return new VaultScrollInventory(world, pos);
    }

    private static String jeiSyncTooltip(int mode) {
        return switch (Math.floorMod(mode, 4)) {
            case 0 -> "key:create.gui.stock_keeper.jei_sync.sync_both\n"
                    + "key:create.gui.stock_keeper.jei_sync.sync_both.description\n"
                    + "dark_gray:key:create.gui.stock_keeper.click_to_cycle";
            case 1 -> "key:create.gui.stock_keeper.jei_sync.sync_from_jei\n"
                    + "key:create.gui.stock_keeper.jei_sync.sync_from_jei.description\n"
                    + "dark_gray:key:create.gui.stock_keeper.click_to_cycle";
            case 2 -> "key:create.gui.stock_keeper.jei_sync.sync_from_stock_keeper\n"
                    + "key:create.gui.stock_keeper.jei_sync.sync_from_stock_keeper.description\n"
                    + "dark_gray:key:create.gui.stock_keeper.click_to_cycle";
            default -> "key:create.gui.stock_keeper.jei_sync.none\n"
                    + "key:create.gui.stock_keeper.jei_sync.none.description\n"
                    + "dark_gray:key:create.gui.stock_keeper.click_to_cycle";
        };
    }

    @Override
    public ScreenSettings buildScreen(WorldAccess world, BlockPos pos, DataTag syncData) {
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
        builder.addWidget(TextureWidget.of("bg_header_ribbon", 0, 0, 224, 16, TEX_STOCK_KEEPER, 16, 0)
                .withTint(tint.ribbonTintRgb()));

        // Search row: tinted outer casing rails + natural dark-oak search bar interior
        builder.addWidget(TextureWidget.of("bg_search_l", 8, 16, 8, 20, TEX_STOCK_KEEPER, 24, 16)
                .withTint(tint.trimTintRgb()));
        builder.addWidget(TextureWidget.of("bg_search_mid", 16, 16, 192, 20, TEX_STOCK_KEEPER, 32, 16));
        builder.addWidget(TextureWidget.of("bg_search_r", 208, 16, 8, 20, TEX_STOCK_KEEPER, 224, 16)
                .withTint(tint.trimTintRgb()));

        // 2. Repeatable body (y = 36..144, 108px = 6 rows): tinted outer casing rails + natural oak interior
        for (int i = 0; i < 5; i++) {
            int y = 36 + i * 20;
            builder.addWidget(TextureWidget.of("bg_body_l_" + i, 8, y, 8, 20, TEX_STOCK_KEEPER, 24, 48)
                    .withTint(tint.trimTintRgb()));
            builder.addWidget(TextureWidget.of("bg_body_m_" + i, 16, y, 192, 20, TEX_STOCK_KEEPER, 32, 48));
            builder.addWidget(TextureWidget.of("bg_body_r_" + i, 208, y, 8, 20, TEX_STOCK_KEEPER, 224, 48)
                    .withTint(tint.trimTintRgb()));
        }
        builder.addWidget(TextureWidget.of("bg_body_l_5", 8, 136, 8, 8, TEX_STOCK_KEEPER, 24, 48)
                .withTint(tint.trimTintRgb()));
        builder.addWidget(TextureWidget.of("bg_body_m_5", 16, 136, 192, 8, TEX_STOCK_KEEPER, 32, 48));
        builder.addWidget(TextureWidget.of("bg_body_r_5", 208, 136, 8, 8, TEX_STOCK_KEEPER, 224, 48)
                .withTint(tint.trimTintRgb()));

        // 3. Beveled bottom rim (y = 144..160, accent-tinted for Vibrant Vaults)
        builder.addWidget(TextureWidget.of("bg_footer", 8, 144, 208, 16, TEX_STOCK_KEEPER, 24, 144)
                .withTint(tint.trimTintRgb()));

        // 4. Arrow-free Create Player Inventory panel centered at x = 24 (y = 162..262, untouched natural silver)
        builder.addWidget(TextureWidget.of("bg_player_inv_top", 24, 162, 176, 97, TEX_PLAYER_INV, 0, 0));
        builder.addWidget(TextureWidget.of("bg_player_inv_bl", 24, 259, 4, 3, TEX_PLAYER_INV, 0, 97));
        builder.addWidget(TextureWidget.of("bg_player_inv_bm1", 28, 259, 84, 3, TEX_PLAYER_INV, 80, 97));
        builder.addWidget(TextureWidget.of("bg_player_inv_bm2", 112, 259, 84, 3, TEX_PLAYER_INV, 80, 97));
        builder.addWidget(TextureWidget.of("bg_player_inv_br", 196, 259, 4, 3, TEX_PLAYER_INV, 172, 97));

        // 5. Header title (vault block's localized display name) on painted ribbon, natural Create JEI sync icon button + tooltip, borderless search bar
        ResourceId blockId = world.getBlockId(pos);
        String titleText = (blockId != null && !blockId.path().isEmpty())
                ? ("key:block." + blockId.namespace() + "." + blockId.path())
                : "Item Vault";
        builder.addWidget(new LabelWidget("title", 112, 4, titleText, tint.titleRgb(), true, false));

        int syncU = 160 + (Math.floorMod(jeiSyncMode, 4)) * 16;
        builder.addWidget(TextureWidget.of("jei_sync_tex", 25, 18, 15, 15, TEX_STOCK_KEEPER, syncU, 176));
        builder.addWidget(new ButtonWidget("jei_sync_btn", 25, 18, 15, 15, "", ACTION_JEI_SYNC, true)
                .withTooltip(jeiSyncTooltip(jeiSyncMode)));

        builder.addWidget(new TextFieldWidget("search", 65, 22, 108, 10, search, "Search...", 50, ACTION_SEARCH));

        // Optional Create Stock Keeper lock/unlock button (controlled by server config enableVaultLocking)
        if (resolveLockEnabled(world, pos)) {
            boolean locked = resolveLocked(world, pos);
            int lockU = locked ? 16 : 32;
            String lockTooltip = locked
                    ? "key:create.gui.stock_keeper.network_locked\n"
                            + "key:create.gui.stock_keeper.network_lock_tip\n"
                            + "key:create.gui.stock_keeper.network_lock_tip_2"
                    : "key:create.gui.stock_keeper.network_open\n"
                            + "key:create.gui.stock_keeper.network_lock_tip\n"
                            + "key:create.gui.stock_keeper.network_lock_tip_2";
            builder.addWidget(TextureWidget.of("lock_tex", 186, 18, 15, 16, TEX_STOCK_KEEPER, lockU, 176));
            builder.addWidget(new ButtonWidget("lock_btn", 186, 18, 15, 16, "", ACTION_TOGGLE_LOCK, true)
                    .withTooltip(lockTooltip));
        }

        // 6. Centered interactive natural oak vault slots scaled to actual vault capacity (up to 9x6 = 54 visible)
        for (int slotIndex = 0; slotIndex < visibleSlots; slotIndex++) {
            int row = slotIndex / COLUMNS;
            int col = slotIndex % COLUMNS;
            int sx = 31 + col * 18;
            int sy = 36 + row * 18;
            builder.addWidget(TextureWidget.of(
                    "vslot_bg_" + row + "_" + col,
                    sx, sy, 18, 18,
                    TEX_STOCK_KEEPER, 32, 200
            ));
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
            builder.addWidget(TextureWidget.of("scrollbar_thumb", 197, thumbY, 5, 20, TEX_STOCK_KEEPER, 219, 192)
                    .withTint(tint.ribbonTintRgb()));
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
