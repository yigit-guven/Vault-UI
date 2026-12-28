package net.yigitguven.vault_ui;

/**
 * Sorting modes for the aggregated Vault UI item grid.
 */
public enum VaultSortMode {
    COUNT("Most Items", "#"),
    LAST_EDITED("Last Edited", "E"),
    NAME("A-Z", "A"),
    MOD_ID("A-Z (Mod ID)", "M");

    private final String label;
    private final String icon;

    VaultSortMode(String label, String icon) {
        this.label = label;
        this.icon = icon;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    public VaultSortMode next() {
        VaultSortMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
