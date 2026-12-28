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
 * Configuration for Create: Vault UI backed by Revel Lib's {@link ConfigSpec}.
 * Automatically exposed in the Mods menu config screen on supported loaders.
 */
public final class VaultConfig {
    private static final Path CLIENT_STATE_FILE = Path.of("config", "vault_ui-state.properties");
    private static final String KEY_JEI_SYNC_MODE = "jeiSyncMode";
    private static final String KEY_LEGACY_SORT_MODE = "legacySortMode";
    private static volatile int savedJeiSyncMode = 0;
    private static volatile VaultSortMode savedLegacySortMode = VaultSortMode.COUNT;

    public static final ConfigValue<VaultItemOrder> ITEM_ORDER;
    public static final ConfigValue<Boolean> GROUP_SAME_ITEMS;
    public static final ConfigValue<VaultUiStyle> UI_STYLE;
    public static final ConfigValue<VaultLegacyTheme> LEGACY_THEME;
    public static final ConfigSpec CLIENT_SPEC;

    public static final ConfigValue<Boolean> PREVENT_ITEM_RETRIEVAL;
    public static final ConfigValue<Boolean> PREVENT_ITEM_INSERTION;
    public static final ConfigValue<Boolean> ENABLE_VAULT_LOCKING;
    public static final ConfigSpec SERVER_SPEC;

    static {
        ConfigSpec.Builder client = ConfigSpec.builder(ConfigSide.CLIENT);
        ITEM_ORDER = client
                .comment("Order of items when opening the Vault UI (NUMBER = highest count first, ALPHABETIC = A-Z).")
                .defineEnum("itemOrder", VaultItemOrder.NUMBER);
        GROUP_SAME_ITEMS = client
                .comment("Combine identical items into one slot (counts can exceed 64). Disable to show each vault slot separately.")
                .defineBoolean("groupSameItems", true);
        client.push("uiStyle");
        UI_STYLE = client
                .comment("Choose between Default (Create-styled) UI or Legacy UI.")
                .defineEnum("uiStyle", VaultUiStyle.DEFAULT);
        LEGACY_THEME = client
                .comment("[when:uiStyle=LEGACY] Color theme used when Legacy UI is active (LIGHT or DARK).")
                .defineEnum("legacyTheme", VaultLegacyTheme.LIGHT);
        client.pop();
        CLIENT_SPEC = client.build();

        ConfigSpec.Builder server = ConfigSpec.builder(ConfigSide.SERVER);
        PREVENT_ITEM_RETRIEVAL = server
                .comment("If true, players cannot withdraw items directly from the Vault UI.")
                .defineBoolean("preventItemRetrieval", false);
        PREVENT_ITEM_INSERTION = server
                .comment("If true, players cannot deposit items directly through the Vault UI.")
                .defineBoolean("preventItemInsertion", false);
        ENABLE_VAULT_LOCKING = server
                .comment("If true, shows a lock button in the Vault UI allowing players to lock their vaults so other players cannot open them.")
                .defineBoolean("enableVaultLocking", false);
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
        return Math.floorMod(savedJeiSyncMode, 4);
    }

    public static VaultSortMode getSavedLegacySortMode() {
        return savedLegacySortMode != null ? savedLegacySortMode : VaultSortMode.COUNT;
    }

    public static void loadSavedJeiSyncMode() {
        if (!Files.exists(CLIENT_STATE_FILE)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(CLIENT_STATE_FILE)) {
            props.load(in);
            String raw = props.getProperty(KEY_JEI_SYNC_MODE);
            if (raw != null) {
                savedJeiSyncMode = Math.floorMod(Integer.parseInt(raw.trim()), 4);
            }
            String rawSort = props.getProperty(KEY_LEGACY_SORT_MODE);
            if (rawSort != null) {
                try {
                    savedLegacySortMode = VaultSortMode.valueOf(rawSort.trim());
                } catch (IllegalArgumentException ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static void saveLegacySortMode(VaultSortMode mode) {
        VaultSortMode target = mode != null ? mode : VaultSortMode.COUNT;
        savedLegacySortMode = target;
        Properties props = new Properties();
        try {
            if (Files.exists(CLIENT_STATE_FILE)) {
                try (InputStream in = Files.newInputStream(CLIENT_STATE_FILE)) {
                    props.load(in);
                }
            } else if (CLIENT_STATE_FILE.getParent() != null) {
                Files.createDirectories(CLIENT_STATE_FILE.getParent());
            }
            props.setProperty(KEY_LEGACY_SORT_MODE, target.name());
            try (OutputStream out = Files.newOutputStream(CLIENT_STATE_FILE)) {
                props.store(out, "Create: Vault UI saved client state");
            }
        } catch (Exception ignored) {
        }
    }

    public static void saveJeiSyncMode(int mode) {
        int clamped = Math.floorMod(mode, 4);
        savedJeiSyncMode = clamped;
        Properties props = new Properties();
        try {
            if (Files.exists(CLIENT_STATE_FILE)) {
                try (InputStream in = Files.newInputStream(CLIENT_STATE_FILE)) {
                    props.load(in);
                }
            } else if (CLIENT_STATE_FILE.getParent() != null) {
                Files.createDirectories(CLIENT_STATE_FILE.getParent());
            }
            props.setProperty(KEY_JEI_SYNC_MODE, Integer.toString(clamped));
            try (OutputStream out = Files.newOutputStream(CLIENT_STATE_FILE)) {
                props.store(out, "Create: Vault UI saved client state");
            }
        } catch (Exception ignored) {
        }
    }
}
