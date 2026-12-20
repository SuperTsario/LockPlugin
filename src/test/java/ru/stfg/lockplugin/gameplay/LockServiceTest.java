package ru.stfg.lockplugin.gameplay;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.*;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.bukkit.inventory.Inventory;
import org.junit.jupiter.api.Test;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.*;
import ru.stfg.lockplugin.storage.*;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LockServiceTest {
    @Test void lookupsNeverDeleteLockDuringInteraction() {
        World world = mock(World.class);
        UUID worldId = UUID.randomUUID();
        when(world.getUID()).thenReturn(worldId);
        Block block = block(world, 2, 64);
        BlockPos position = new BlockPos(worldId, 2, 64, 0);
        LockRecord record = lock(position, "OAK_DOOR:BOTTOM:NORTH:LEFT");
        LockStore store = mock(LockStore.class);
        when(store.all()).thenReturn(List.of(record));
        when(store.at(position)).thenReturn(record);
        LockService service = service(store);
        assertEquals(record, service.at(block));
        // No world/geometry inspection or SQL removal at access time.
        verify(block, never()).getBlockData();
        verify(store).all();
        verify(store).at(position);
        verifyNoMoreInteractions(store);
    }

    @Test void upperHalfFindsProtectedLowerHalfEvenWhenIndexIsIncomplete() {
        World world = mock(World.class);
        UUID worldId = UUID.randomUUID();
        when(world.getUID()).thenReturn(worldId);
        Block bottom = block(world, 2, 64);
        Block top = block(world, 2, 65);
        Door lower = mock(Door.class);
        Door upper = mock(Door.class);
        when(bottom.getType()).thenReturn(Material.OAK_DOOR);
        when(top.getType()).thenReturn(Material.OAK_DOOR);
        when(bottom.getBlockData()).thenReturn(lower);
        when(top.getBlockData()).thenReturn(upper);
        when(top.getRelative(BlockFace.DOWN)).thenReturn(bottom);
        when(lower.getHalf()).thenReturn(Bisected.Half.BOTTOM);
        when(upper.getHalf()).thenReturn(Bisected.Half.TOP);
        BlockPos position = new BlockPos(worldId, 2, 64, 0);
        LockRecord record = lock(position, "OAK_DOOR:BOTTOM:NORTH:LEFT");
        LockStore store = mock(LockStore.class);
        when(store.all()).thenReturn(List.of(record));
        when(store.at(position)).thenReturn(record);
        LockService service = service(store);
        assertEquals(record, service.at(top));
    }

    @Test void bothDoubleChestHoldersAreChecked() {
        World world = mock(World.class);
        UUID worldId = UUID.randomUUID();
        when(world.getUID()).thenReturn(worldId);
        Block left = block(world, 1, 64), right = block(world, 2, 64);
        Chest leftHolder = mock(Chest.class), rightHolder = mock(Chest.class);
        when(leftHolder.isPlaced()).thenReturn(true);
        when(rightHolder.isPlaced()).thenReturn(true);
        when(leftHolder.getBlock()).thenReturn(left);
        when(rightHolder.getBlock()).thenReturn(right);
        DoubleChest holder = mock(DoubleChest.class);
        when(holder.getLeftSide(false)).thenReturn(leftHolder);
        when(holder.getRightSide(false)).thenReturn(rightHolder);
        Inventory inventory = mock(Inventory.class);
        when(inventory.getHolder(false)).thenReturn(holder);
        BlockPos first = new BlockPos(worldId, 1, 64, 0), second = new BlockPos(worldId, 2, 64, 0);
        assertEquals(Set.of(first, second), BlockGroups.inventoryPositions(inventory));
        LockRecord record = lock(second, "CHEST:RIGHT:NORTH");
        LockStore store = mock(LockStore.class);
        when(store.all()).thenReturn(List.of(record));
        when(store.at(second)).thenReturn(record);
        LockService service = service(store);
        assertTrue(service.inventoryLocked(inventory));
    }

    private LockService service(LockStore store) {
        return new LockService(mock(LockPlugin.class), store, mock(ItemFactory.class), mock(AuditLog.class));
    }

    private Block block(World world, int x, int y) {
        Block block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(y);
        return block;
    }

    private LockRecord lock(BlockPos position, String kind) {
        return new LockRecord(UUID.randomUUID(), UUID.randomUUID(), false, UUID.randomUUID(), "Test", true,
                Map.of(position, kind), Set.of());
    }
}
