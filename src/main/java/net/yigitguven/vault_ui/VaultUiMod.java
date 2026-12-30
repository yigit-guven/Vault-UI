package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.RegistryService;
import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.RevelLibMod;
import com.reveltechnologies.revel_lib.api.event.BlockInteractEvent;
import com.reveltechnologies.revel_lib.api.event.EventBus;
import com.reveltechnologies.revel_lib.api.network.NetworkService;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import net.yigitguven.create_shared.api.CreateWorldService;
import net.yigitguven.create_shared.api.ui.CreateGui;

/**
 * Revel Lib entrypoint for Create: Vault UI.
 * Registers configs, sync packets, the unified vault screen, and vault right-click interaction handling.
 */
public class VaultUiMod implements RevelLibMod {
    public static final String MOD_ID = "vault_ui";
    public static final ResourceId VAULT_SCREEN = ResourceId.of(MOD_ID, "vault_screen");
    public static final ResourceId VAULT_SYNC_PACKET = ResourceId.of(MOD_ID, "vault_sync");

    @Override
    public void onInitialize() {
        VaultConfig.register();
        RegistryService.INSTANCE.registerScreen(VAULT_SCREEN, new VaultScreenHandler());

        NetworkService.INSTANCE.registerPacket(VAULT_SYNC_PACKET, (payload, isClientbound) -> {
            if (isClientbound) {
                VaultScreenHandler.receiveSyncSnapshot(payload);
            }
        });

        EventBus.INSTANCE.subscribe(BlockInteractEvent.class, this::onBlockInteract);
    }

    private void onBlockInteract(BlockInteractEvent event) {
        CreateWorldService createWorld = CreateWorldService.INSTANCE;
        if (!createWorld.isItemVault(event.blockId())) {
            return;
        }
        PlayerAccess player = event.player();
        if (player == null || player.isSneaking()) {
            return;
        }
        // Allow vault expansion and Create/logistics attachments (funnels, chutes, packagers, wrenches, etc.)
        if (shouldBypassVaultUi(player, createWorld)) {
            return;
        }
        if (!event.mainHand()) {
            // Cancel off-hand pass-through so held items (fireworks, food, blocks, pearls, etc.) don't fire
            event.cancel();
            return;
        }
        if (event.world().isClientSide()) {
            // Cancel client-side interaction so main-hand/off-hand items don't activate while the server opens the screen
            event.cancel();
            return;
        }
        if (!VaultLockManager.canAccess(event.world(), event.pos(), player)) {
            player.sendActionBar(CreateGui.LOCKED_ACTION_BAR);
            event.cancel();
            return;
        }
        VaultScreenHandler.onOpen(event.world(), event.pos());
        VaultScreenHandler.syncVault(event.world(), event.pos(), player);
        player.openScreen(VAULT_SCREEN, event.pos());
        event.cancel();
    }

    private static final String[] INTERACT_ITEM_KEYWORDS = {
            "funnel", "chute", "packager", "repackager", "stock_link", "stock_ticker",
            "requester", "factory_gauge", "frogport", "mailbox", "postbox",
            "display_link", "redstone_link", "threshold_switch", "stockpile_switch",
            "observer", "wrench", "clipboard", "filter", "hopper", "comparator",
            "sign", "item_frame", "pipe", "duct", "cable", "conduit",
            "importer", "exporter", "storage_bus", "tunnel"
    };

    private static boolean shouldBypassVaultUi(PlayerAccess player, CreateWorldService createWorld) {
        var main = player.mainHand();
        if (main != null && !main.isEmpty()) {
            return isBypassItem(main.itemId(), createWorld);
        }
        var off = player.offHand();
        return off != null && !off.isEmpty() && isBypassItem(off.itemId(), createWorld);
    }

    private static boolean isBypassItem(ResourceId id, CreateWorldService createWorld) {
        if (id == null) {
            return false;
        }
        if (createWorld.isItemVault(id)) {
            return true;
        }
        String path = id.path().toLowerCase(java.util.Locale.ROOT);
        for (String keyword : INTERACT_ITEM_KEYWORDS) {
            if (path.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}
