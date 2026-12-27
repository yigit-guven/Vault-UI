package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.RegistryService;
import com.reveltechnologies.revel_lib.api.config.ConfigSide;
import com.reveltechnologies.revel_lib.api.config.ConfigSpec;
import com.reveltechnologies.revel_lib.api.config.ConfigValue;

/**
 * Cross-loader configuration for Create: Vault UI backed by Revel Lib's {@link ConfigSpec}.
 */
public final class VaultConfig {
    public static final ConfigValue<Boolean> DARK_MODE;
    public static final ConfigValue<VaultSortMode> SORT_MODE;
    public static final ConfigValue<Boolean> VIBRANT_COLORS;
    public static final ConfigValue<Boolean> JEI_SYNC;
    public static final ConfigSpec CLIENT_SPEC;

    public static final ConfigValue<Boolean> PREVENT_ITEM_RETRIEVAL;
    public static final ConfigValue<Boolean> PREVENT_ITEM_INSERTION;
    public static final ConfigSpec SERVER_SPEC;

    static {
        ConfigSpec.Builder client = ConfigSpec.builder(ConfigSide.CLIENT);
        DARK_MODE = client
                .comment("Whether to use the dark theme for the Vault UI. If false, uses a vanilla-like light theme.")
                .defineBoolean("darkMode", false);
        SORT_MODE = client
                .comment("Default sorting mode for the Vault UI (COUNT, LAST_EDITED, NAME, or MOD_ID).")
                .defineEnum("sortMode", VaultSortMode.COUNT);
        VIBRANT_COLORS = client
                .comment("Whether to tint the Vault UI to match Create: Vibrant Vaults block colors.")
                .defineBoolean("vibrantColors", true);
        JEI_SYNC = client
                .comment("Whether to sync the Vault UI search bar with JEI/EMI when supported by the platform.")
                .defineBoolean("jeiSync", true);
        CLIENT_SPEC = client.build();

        ConfigSpec.Builder server = ConfigSpec.builder(ConfigSide.SERVER);
        PREVENT_ITEM_RETRIEVAL = server
                .comment("If true, players cannot withdraw items directly from the Vault UI.")
                .defineBoolean("preventItemRetrieval", false);
        PREVENT_ITEM_INSERTION = server
                .comment("If true, players cannot deposit items directly through the Vault UI.")
                .defineBoolean("preventItemInsertion", false);
        SERVER_SPEC = server.build();
    }

    private VaultConfig() {
    }

    public static void register() {
        RegistryService registry = RegistryService.INSTANCE;
        registry.registerConfig(VaultUiMod.MOD_ID, CLIENT_SPEC);
        registry.registerConfig(VaultUiMod.MOD_ID, SERVER_SPEC);
    }
}
