package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.RegistryService;
import com.reveltechnologies.revel_lib.api.config.ConfigSide;
import com.reveltechnologies.revel_lib.api.config.ConfigSpec;
import com.reveltechnologies.revel_lib.api.config.ConfigValue;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Cross-loader configuration for Create: Vault UI backed by Revel Lib's {@link ConfigSpec}.
 */
public final class VaultConfig {
    private static final Path CLIENT_PREFS_FILE = Path.of("config", "vault_ui-client.properties");
    private static final String KEY_JEI_SYNC_MODE = "jeiSyncMode";

    public static final ConfigValue<Boolean> DARK_MODE;
    public static final ConfigValue<VaultSortMode> SORT_MODE;
    public static final ConfigValue<Boolean> VIBRANT_COLORS;
    public static final ConfigValue<Boolean> JEI_SYNC;
    public static final ConfigValue<Integer> JEI_SYNC_MODE;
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
        JEI_SYNC_MODE = client
                .comment("Recipe viewer search sync mode (0=both, 1=from JEI, 2=from vault, 3=none).")
                .defineInt("jeiSyncMode", 0, 0, 3);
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
        loadSavedJeiSyncMode();
    }

    public static int getSavedJeiSyncMode() {
        return Math.floorMod(JEI_SYNC_MODE.get(), 4);
    }

    public static void loadSavedJeiSyncMode() {
        if (!Files.exists(CLIENT_PREFS_FILE)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(CLIENT_PREFS_FILE)) {
            props.load(in);
            String raw = props.getProperty(KEY_JEI_SYNC_MODE);
            if (raw != null) {
                int parsed = Math.floorMod(Integer.parseInt(raw.trim()), 4);
                JEI_SYNC_MODE.set(parsed);
            }
        } catch (Exception ignored) {
        }
    }

    public static void saveJeiSyncMode(int mode) {
        int clamped = Math.floorMod(mode, 4);
        JEI_SYNC_MODE.set(clamped);
        Properties props = new Properties();
        try {
            if (Files.exists(CLIENT_PREFS_FILE)) {
                try (InputStream in = Files.newInputStream(CLIENT_PREFS_FILE)) {
                    props.load(in);
                }
            } else if (CLIENT_PREFS_FILE.getParent() != null) {
                Files.createDirectories(CLIENT_PREFS_FILE.getParent());
            }
            props.setProperty(KEY_JEI_SYNC_MODE, Integer.toString(clamped));
            try (OutputStream out = Files.newOutputStream(CLIENT_PREFS_FILE)) {
                props.store(out, "Create: Vault UI client preferences");
            }
        } catch (Exception ignored) {
        }
    }
}
