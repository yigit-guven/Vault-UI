package net.yigitguven.vault_ui;

import java.util.Locale;
import java.util.Map;

/**
 * Light, Dark, and Create: Vibrant Vaults color themes matching the original 1.21.1 VaultScreen.
 */
public record VaultTheme(
        int backgroundRgb,
        int outlineRgb,
        int gridBgRgb,
        int titleRgb,
        int infoBgRgb,
        int slotBgRgb,
        int slotBorderRgb
) {
    public static final VaultTheme LIGHT = new VaultTheme(
            0xC6C6C6,
            0x333333,
            0x8B8B8B,
            0x404040,
            0x8B8B8B,
            0x8B8B8B,
            0x373737
    );

    public static final VaultTheme DARK = new VaultTheme(
            0x181818,
            0x555555,
            0x0F0F0F,
            0xFFFFFF,
            0x0A0A0A,
            0x181818,
            0x333333
    );

    private static final Map<String, Integer> VIBRANT_COLORS = Map.ofEntries(
            Map.entry("white", 0xFFFFFF),
            Map.entry("orange", 0xF9801D),
            Map.entry("magenta", 0xC74EBD),
            Map.entry("light_blue", 0x3AB3DA),
            Map.entry("yellow", 0xFED83D),
            Map.entry("lime", 0x80C71F),
            Map.entry("pink", 0xF38BAA),
            Map.entry("gray", 0x474F52),
            Map.entry("light_gray", 0x9D9D97),
            Map.entry("cyan", 0x169C9C),
            Map.entry("purple", 0x8932B8),
            Map.entry("blue", 0x3C44AA),
            Map.entry("brown", 0x835432),
            Map.entry("green", 0x5E7C16),
            Map.entry("red", 0xB02E26),
            Map.entry("black", 0x1D1D21)
    );

    public static VaultTheme resolve(boolean darkMode, String vaultColor) {
        VaultTheme base = darkMode ? DARK : LIGHT;
        if (vaultColor == null || vaultColor.isBlank()) {
            return base;
        }
        String normalized = vaultColor.toLowerCase(Locale.ROOT);
        Integer vColor = VIBRANT_COLORS.get(normalized);
        if (vColor == null) {
            return base;
        }
        if (darkMode) {
            return new VaultTheme(
                    multiplyColors(vColor, 0x66),
                    vColor,
                    multiplyColors(vColor, 0x44),
                    base.titleRgb,
                    base.infoBgRgb,
                    base.slotBgRgb,
                    base.slotBorderRgb
            );
        }
        return new VaultTheme(
                "white".equals(normalized) ? 0xF0F0F0 : vColor,
                base.outlineRgb,
                multiplyColors(vColor, 0x99),
                base.titleRgb,
                base.infoBgRgb,
                base.slotBgRgb,
                base.slotBorderRgb
        );
    }

    /**
     * Smooth green -> orange -> red fullness indicator color matching original VaultScreen.
     */
    public static int interpolatedFullnessColor(float ratio) {
        float clamped = Math.max(0.0f, Math.min(1.0f, ratio));
        if (clamped < 0.5f) {
            float t = clamped * 2.0f;
            int r = (int) (255 * t);
            int g = (int) (255 * (1 - t) + 165 * t);
            return (r << 16) | (g << 8);
        } else {
            float t = (clamped - 0.5f) * 2.0f;
            int r = 255;
            int g = (int) (165 * (1 - t));
            return (r << 16) | (g << 8);
        }
    }

    /**
     * Interior blue-slate tinting preset for the Vault UI.
     * The outer Create frame (curled parchment ribbon, gray-iron rails, bottom rim),
     * magnifying glass, button glyphs, scrollbar thumb, and player inventory stay natural Create;
     * Vibrant Vaults dye variants tint only the interior vault plates, search bar, slots, and button bases.
     */
    public record CreateTint(int interiorTintRgb, int lockedTintRgb) {
        public static final CreateTint DEFAULT = new CreateTint(0x5D6B85, 0x7A5060);
    }

    public static CreateTint resolveCreateTint(String vaultColor) {
        if (vaultColor == null || vaultColor.isBlank()) {
            return CreateTint.DEFAULT;
        }
        String normalized = vaultColor.toLowerCase(Locale.ROOT);
        Integer vColor = VIBRANT_COLORS.get(normalized);
        if (vColor == null) {
            return CreateTint.DEFAULT;
        }
        int interior = switch (normalized) {
            case "black" -> 0x353A44;
            case "white" -> 0xB8C0CC;
            case "gray" -> 0x5A6169;
            case "light_gray" -> 0x8A9199;
            default -> blend(0x282E38, vColor, 0.72f);
        };
        int locked = blend(interior, 0xA83848, 0.45f);
        return new CreateTint(interior, locked);
    }

    private static int blend(int baseRgb, int tintRgb, float amount) {
        float inv = 1.0f - amount;
        int r = Math.round(((baseRgb >> 16) & 0xFF) * inv + ((tintRgb >> 16) & 0xFF) * amount);
        int g = Math.round(((baseRgb >> 8) & 0xFF) * inv + ((tintRgb >> 8) & 0xFF) * amount);
        int b = Math.round((baseRgb & 0xFF) * inv + (tintRgb & 0xFF) * amount);
        return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    private static int multiplyColors(int color, int factor) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        float f = (factor & 0xFF) / 255.0f;
        return ((int) (r * f) << 16) | ((int) (g * f) << 8) | (int) (b * f);
    }
}
