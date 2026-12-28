package net.yigitguven.vault_ui;

import com.reveltechnologies.revel_lib.api.BlockPos;
import com.reveltechnologies.revel_lib.api.Direction;
import com.reveltechnologies.revel_lib.api.ResourceId;
import com.reveltechnologies.revel_lib.api.data.DataTag;
import com.reveltechnologies.revel_lib.api.world.PlayerAccess;
import com.reveltechnologies.revel_lib.api.world.WorldAccess;
import net.yigitguven.create_shared.api.CreateWorldService;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Persists per-vault lock ownership in world saved data across all blocks of a multiblock vault.
 */
public final class VaultLockManager {
    private static final ResourceId LOCK_DATA_ID = ResourceId.of(VaultUiMod.MOD_ID, "vault_locks");
    private static final int MAX_BFS_BLOCKS = 256;

    private VaultLockManager() {
    }

    public static String canonicalKey(WorldAccess world, BlockPos start) {
        CreateWorldService createWorld = CreateWorldService.INSTANCE;
        Deque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(start);
        visited.add(start);

        BlockPos min = start;
        while (!queue.isEmpty() && visited.size() < MAX_BFS_BLOCKS) {
            BlockPos cur = queue.poll();
            if (comparePos(cur, min) < 0) {
                min = cur;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (visited.contains(next)) {
                    continue;
                }
                if (createWorld.isItemVault(world.getBlockId(next))) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        return min.x() + "," + min.y() + "," + min.z();
    }

    private static int comparePos(BlockPos a, BlockPos b) {
        int cx = Integer.compare(a.x(), b.x());
        if (cx != 0) return cx;
        int cy = Integer.compare(a.y(), b.y());
        if (cy != 0) return cy;
        return Integer.compare(a.z(), b.z());
    }

    public static UUID getLockOwner(WorldAccess world, BlockPos pos) {
        if (world.isClientSide()) {
            return null;
        }
        DataTag data = world.getWorldData(LOCK_DATA_ID);
        if (data == null) {
            return null;
        }
        String key = canonicalKey(world, pos);
        if (!data.contains(key)) {
            return null;
        }
        String raw = data.getString(key, "");
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static boolean isLocked(WorldAccess world, BlockPos pos) {
        return getLockOwner(world, pos) != null;
    }

    public static boolean canAccess(WorldAccess world, BlockPos pos, PlayerAccess player) {
        if (!VaultConfig.ENABLE_VAULT_LOCKING.get()) {
            return true;
        }
        UUID owner = getLockOwner(world, pos);
        return owner == null || (player != null && owner.equals(player.uuid()));
    }

    public static boolean toggleLock(WorldAccess world, BlockPos pos, PlayerAccess player) {
        if (world.isClientSide() || player == null || !VaultConfig.ENABLE_VAULT_LOCKING.get()) {
            return false;
        }
        DataTag data = world.getWorldData(LOCK_DATA_ID);
        if (data == null) {
            data = new DataTag();
        }
        String key = canonicalKey(world, pos);
        String raw = data.getString(key, "");
        if (raw == null || raw.isBlank()) {
            data.putString(key, player.uuid().toString());
            world.saveWorldData(LOCK_DATA_ID, data);
            return true;
        }
        try {
            UUID owner = UUID.fromString(raw.trim());
            if (owner.equals(player.uuid())) {
                data.remove(key);
                world.saveWorldData(LOCK_DATA_ID, data);
                return false;
            }
            return true;
        } catch (IllegalArgumentException ignored) {
            data.putString(key, player.uuid().toString());
            world.saveWorldData(LOCK_DATA_ID, data);
            return true;
        }
    }
}
