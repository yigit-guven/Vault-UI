package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.RegistryService;
import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.RevelLibMod;
import com.reveltechnologies.revel_lib.api.event.BlockInteractEvent;
import com.reveltechnologies.revel_lib.api.event.EventBus;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import net.yigitguven.create_shared.api.CreateWorldService;

/**
 * Revel Lib entrypoint for Create: Vault UI.
 * Registers configs, the unified vault screen, and vault right-click interaction handling.
 */
public class VaultUiMod implements RevelLibMod {
    public static final String MOD_ID = "vault_ui";
    public static final ResourceId VAULT_SCREEN = ResourceId.of(MOD_ID, "vault_screen");

    @Override
    public void onInitialize() {
        VaultConfig.register();
        RegistryService.INSTANCE.registerScreen(VAULT_SCREEN, new VaultScreenHandler());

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
        // Revel Lib 1.0.1.0 NeoForgeWorldAccess.openScreen only opens the screen on the client side
        if (event.world().isClientSide()) {
            event.world().openScreen(VAULT_SCREEN, event.pos());
            event.cancel();
            return;
        }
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
