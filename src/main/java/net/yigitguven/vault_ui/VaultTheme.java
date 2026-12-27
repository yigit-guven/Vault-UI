package net.yigitguven.vault_ui;

import java.util.Locale;
import java.util.Map;

/**
 * Light, Dark, and Create: Vibrant Vaults color themes for the Vault UI.
 */
public record VaultTheme(
        int backgroundRgb,
        int borderRgb,
        int panelRgb,
        int textRgb,
        int accentRgb
) {
    public static final VaultTheme LIGHT = new VaultTheme(0xC6C6C6, 0x373737, 0x8B8B8B, 0x202020, 0x4E95CE);
    public static final VaultTheme DARK = new VaultTheme(0x23262E, 0x111317, 0x323742, 0xF0F4F8, 0xE8B949);

    private static final Map<String, Integer> VIBRANT_ACCENTS = Map.ofEntries(
            Map.entry("white", 0xD9DCDF),
            Map.entry("orange", 0xE8822F),
            Map.entry("magenta", 0xC653BA),
            Map.entry("light_blue", 0x56A8E8),
            Map.entry("yellow", 0xEBC944),
            Map.entry("lime", 0x7BC433),
            Map.entry("pink", 0xE685A8),
            Map.entry("gray", 0x5A616A),
            Map.entry("light_gray", 0x9DA3AA),
            Map.entry("cyan", 0x2C96A3),
            Map.entry("purple", 0x8B4EC7),
            Map.entry("blue", 0x3B66C4),
            Map.entry("brown", 0x8C5835),
            Map.entry("green", 0x4D7C35),
            Map.entry("red", 0xC43E3E),
            Map.entry("black", 0x2D3138)
    );

    public static VaultTheme resolve(boolean darkMode, String vaultColor) {
        VaultTheme base = darkMode ? DARK : LIGHT;
        if (vaultColor == null || vaultColor.isBlank() || !VaultConfig.VIBRANT_COLORS.get()) {
            return base;
        }
        Integer tint = VIBRANT_ACCENTS.get(vaultColor.toLowerCase(Locale.ROOT));
        if (tint == null) {
            return base;
        }
        return new VaultTheme(
                blend(base.backgroundRgb, tint, darkMode ? 0.25f : 0.30f),
                blend(base.borderRgb, tint, 0.35f),
                blend(base.panelRgb, tint, 0.20f),
                base.textRgb,
                tint
        );
    }

    private static int blend(int baseRgb, int tintRgb, float amount) {
        float inv = 1.0f - amount;
        int r = Math.round(((baseRgb >> 16) & 0xFF) * inv + ((tintRgb >> 16) & 0xFF) * amount);
        int g = Math.round(((baseRgb >> 8) & 0xFF) * inv + ((tintRgb >> 8) & 0xFF) * amount);
        int b = Math.round((baseRgb & 0xFF) * inv + (tintRgb & 0xFF) * amount);
        return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }
}
