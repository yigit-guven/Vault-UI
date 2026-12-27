package net.yigitguven.vault_ui;

/**
 * Sorting modes for the aggregated Vault UI item grid.
 */
public enum VaultSortMode {
    COUNT("Count"),
    LAST_EDITED("Recent"),
    NAME("A-Z"),
    MOD_ID("Mod");

    private final String label;

    VaultSortMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public VaultSortMode next() {
        VaultSortMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
