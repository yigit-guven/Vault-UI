package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.RegistryService;
import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.RevelLibMod;
import com.reveltechnologies.revel_lib.api.event.BlockInteractEvent;
import com.reveltechnologies.revel_lib.api.event.EventBus;
import com.reveltechnologies.revel_lib.api.network.NetworkService;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import net.yigitguven.create_shared.api.CreateWorldService;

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
        if (!event.mainHand()) {
            return;
        }
        CreateWorldService createWorld = CreateWorldService.INSTANCE;
        if (!createWorld.isItemVault(event.blockId())) {
            return;
        }
        PlayerAccess player = event.player();
        if (player == null || player.isSneaking()) {
            return;
        }
        // Allow vault expansion when holding another vault block
        if (isHoldingVault(player, createWorld)) {
            return;
        }
        if (event.world().isClientSide()) {
            // Do not open client-only screen; let the server open the real container screen and sync inventory
            return;
        }
        VaultScreenHandler.onOpen(event.world(), event.pos());
        VaultScreenHandler.syncVault(event.world(), event.pos(), player);
        event.world().openScreen(VAULT_SCREEN, event.pos());
        event.cancel();
    }

    private static boolean isHoldingVault(PlayerAccess player, CreateWorldService createWorld) {
        var main = player.mainHand();
        if (main != null && !main.isEmpty() && createWorld.isItemVault(main.itemId())) {
            return true;
        }
        var off = player.offHand();
        return off != null && !off.isEmpty() && createWorld.isItemVault(off.itemId());
    }
}
