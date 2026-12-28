package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.data.DataTag;
import com.reveltechnologies.revel_lib.api.item.ItemStackData;
import net.yigitguven.create_shared.api.storage.VaultAccess;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Aggregates, filters, sorts, and formats stacks from a {@link VaultAccess}.
 */
public final class VaultAggregator {
    private record StackKey(ResourceId itemId, DataTag data) {
        static StackKey of(ItemStackData stack) {
            DataTag copy = (stack.data() == null || stack.data().isEmpty()) ? new DataTag() : stack.data().copy();
            return new StackKey(stack.itemId(), copy);
        }
    }

    public record AggregatedItem(ResourceId itemId, DataTag data, long totalCount, int firstSlot, int lastSlot) {
        public AggregatedItem(ResourceId itemId, long totalCount, int firstSlot, int lastSlot) {
            this(itemId, new DataTag(), totalCount, firstSlot, lastSlot);
        }
    }

    private VaultAggregator() {
    }

    public static List<AggregatedItem> aggregate(VaultAccess vault, String searchQuery, VaultSortMode sortMode) {
        Map<StackKey, AggregatedItem> merged = new LinkedHashMap<>();
        int slots = vault.getSlotCount();
        for (int i = 0; i < slots; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            StackKey key = StackKey.of(stack);
            AggregatedItem prev = merged.get(key);
            if (prev == null) {
                merged.put(key, new AggregatedItem(key.itemId(), key.data(), stack.count(), i, i));
            } else {
                merged.put(key, new AggregatedItem(key.itemId(), key.data(), prev.totalCount() + stack.count(), prev.firstSlot(), i));
            }
        }

        String filter = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<AggregatedItem> result = new ArrayList<>();
        for (AggregatedItem entry : merged.values()) {
            if (matchesFilter(entry.itemId(), entry.data(), filter)) {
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

    private static boolean matchesFilter(ResourceId id, DataTag data, String filter) {
        if (filter.isEmpty()
                || id.path().toLowerCase(Locale.ROOT).contains(filter)
                || id.namespace().toLowerCase(Locale.ROOT).contains(filter)
                || prettyName(id).toLowerCase(Locale.ROOT).contains(filter)) {
            return true;
        }
        if (data != null && data.contains("__revel_components_snbt")) {
            String snbt = data.getString("__revel_components_snbt", "").toLowerCase(Locale.ROOT);
            return snbt.contains(filter) || snbt.contains(filter.replace(' ', '_'));
        }
        return false;
    }

    public static ItemStackData extractMatching(VaultAccess vault, ResourceId targetItem, int maxAmount) {
        return extractMatching(vault, targetItem, null, maxAmount);
    }

    public static ItemStackData extractMatching(VaultAccess vault, ResourceId targetItem, DataTag targetData, int maxAmount) {
        if (VaultConfig.PREVENT_ITEM_RETRIEVAL.get() || maxAmount <= 0) {
            return ItemStackData.EMPTY;
        }
        DataTag normalizedTarget = targetData == null ? null : (targetData.isEmpty() ? new DataTag() : targetData);
        int remaining = maxAmount;
        int collected = 0;
        DataTag matchedData = null;
        int slots = vault.getSlotCount();
        for (int i = 0; i < slots && remaining > 0; i++) {
            ItemStackData stack = vault.getStack(i);
            if (stack == null || stack.isEmpty() || !stack.itemId().equals(targetItem)) {
                continue;
            }
            DataTag stackData = (stack.data() == null || stack.data().isEmpty()) ? new DataTag() : stack.data();
            if (normalizedTarget != null) {
                if (!Objects.equals(normalizedTarget, stackData)) {
                    continue;
                }
            } else if (matchedData != null && !Objects.equals(matchedData, stackData)) {
                continue;
            }
            ItemStackData extracted = vault.extractItem(i, remaining, false);
            if (extracted != null && !extracted.isEmpty()) {
                if (matchedData == null) {
                    matchedData = stackData.copy();
                }
                collected += extracted.count();
                remaining -= extracted.count();
            }
        }
        return collected > 0
                ? new ItemStackData(targetItem, collected, matchedData != null ? matchedData : new DataTag())
                : ItemStackData.EMPTY;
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
