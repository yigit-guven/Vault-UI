package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.item.ItemStackData;
import net.yigitguven.create_shared.api.storage.VaultAccess;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Aggregates, filters, sorts, and formats stacks from a {@link VaultAccess}.
 */
public final class VaultAggregator {
    public record AggregatedItem(ResourceId itemId, long totalCount, int firstSlot, int lastSlot) {
    }

    private VaultAggregator() {
    }

    public static List<AggregatedItem> aggregate(VaultAccess vault, String searchQuery, VaultSortMode sortMode) {
        Map<ResourceId, AggregatedItem> merged = new LinkedHashMap<>();
        int slots = vault.getSlotCount();
        for (int i = 0; i < slots; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ResourceId id = stack.itemId();
            AggregatedItem prev = merged.get(id);
            if (prev == null) {
                merged.put(id, new AggregatedItem(id, stack.count(), i, i));
            } else {
                merged.put(id, new AggregatedItem(id, prev.totalCount() + stack.count(), prev.firstSlot(), i));
            }
        }

        String filter = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<AggregatedItem> result = new ArrayList<>();
        for (AggregatedItem entry : merged.values()) {
            if (filter.isEmpty()
                    || entry.itemId().path().toLowerCase(Locale.ROOT).contains(filter)
                    || entry.itemId().namespace().toLowerCase(Locale.ROOT).contains(filter)
                    || prettyName(entry.itemId()).toLowerCase(Locale.ROOT).contains(filter)) {
                result.add(entry);
            }
        }

        Comparator<AggregatedItem> comparator = switch (sortMode) {
            case COUNT -> Comparator.comparingLong(AggregatedItem::totalCount).reversed()
                    .thenComparing(e -> e.itemId().path());
            case LAST_EDITED -> Comparator.comparingInt(AggregatedItem::lastSlot).reversed()
                    .thenComparing(e -> e.itemId().path());
            case NAME -> Comparator.comparing(e -> prettyName(e.itemId()), String.CASE_INSENSITIVE_ORDER);
            case MOD_ID -> Comparator.comparing((AggregatedItem e) -> e.itemId().namespace(), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(e -> e.itemId().path(), String.CASE_INSENSITIVE_ORDER);
        };
        result.sort(comparator);
        return result;
    }

    public static ItemStackData extractMatching(VaultAccess vault, ResourceId targetItem, int maxAmount) {
        if (VaultConfig.PREVENT_ITEM_RETRIEVAL.get() || maxAmount <= 0) {
            return ItemStackData.EMPTY;
        }
        int remaining = maxAmount;
        int collected = 0;
        int slots = vault.getSlotCount();
        for (int i = 0; i < slots && remaining > 0; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty() || !stack.itemId().equals(targetItem)) {
                continue;
            }
            ItemStackData extracted = vault.extractItem(i, remaining, false);
            if (extracted != null && !extracted.isEmpty()) {
                collected += extracted.count();
                remaining -= extracted.count();
            }
        }
        return collected > 0 ? ItemStackData.of(targetItem, collected) : ItemStackData.EMPTY;
    }

    public static ItemStackData deposit(VaultAccess vault, ItemStackData stack) {
        if (VaultConfig.PREVENT_ITEM_INSERTION.get() || stack == null || stack.isEmpty()) {
            return stack == null ? ItemStackData.EMPTY : stack;
        }
        return vault.insertItem(stack, false);
    }

    public static String formatCount(long count) {
        if (count >= 1_000_000_000L) {
            return String.format(Locale.ROOT, "%.1fB", count / 1_000_000_000.0);
        }
        if (count >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.1fM", count / 1_000_000.0);
        }
        if (count >= 10_000L) {
            return String.format(Locale.ROOT, "%.0fk", count / 1_000.0);
        }
        if (count >= 1_000L) {
            return String.format(Locale.ROOT, "%.1fk", count / 1_000.0);
        }
        return String.valueOf(count);
    }

    public static String prettyName(ResourceId id) {
        String[] parts = id.path().split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.toString();
    }
}
