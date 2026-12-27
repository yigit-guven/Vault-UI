package net.yigitguven.vault_ui;

import net.yigitguven.create_shared.api.CreateIds;
import net.yigitguven.create_shared.api.CreateRegistryService;
import net.yigitguven.create_shared.api.CreateSharedMod;
import net.yigitguven.create_shared.api.CreateWorldService;

/**
 * Create Shared entrypoint for Create: Vault UI.
 * Adds Engineer's Goggles vault summary tooltip integration on Create Item Vaults.
 */
public class VaultUiCreateEntrypoint implements CreateSharedMod {
    @Override
    public void onInitialize() {
        CreateRegistryService.INSTANCE.registerGoggleTooltip(
                CreateIds.ITEM_VAULT,
                (world, pos, state, sneaking, tooltip) -> {
                    var vaultOpt = CreateWorldService.INSTANCE.getVault(world, pos);
                    if (vaultOpt.isEmpty()) {
                        return false;
                    }
                    var vault = vaultOpt.get();
                    tooltip.header("Item Vault");
                    tooltip.text(
                            VaultAggregator.formatCount(vault.getTotalItemCount())
                                    + " / " + VaultAggregator.formatCount(vault.getEstimatedCapacity())
                                    + " items (" + vault.getOccupiedSlots() + "/" + vault.getSlotCount() + " slots)",
                            net.yigitguven.create_shared.api.interaction.TooltipStyle.AQUA
                    );
                    return true;
                }
        );
    }
}
