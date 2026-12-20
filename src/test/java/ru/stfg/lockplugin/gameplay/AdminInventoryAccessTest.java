package ru.stfg.lockplugin.gameplay;

import org.bukkit.block.Block;
import org.bukkit.block.Barrel;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminInventoryAccessTest {
    @Test void permissionAloneDoesNotGrantAccessAndCommandGrantIsScoped() {
        AdminInventoryAccess access = new AdminInventoryAccess();
        Player admin = mock(Player.class), other = mock(Player.class);
        World world = mock(World.class);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(admin.getUniqueId()).thenReturn(UUID.randomUUID());
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(admin.hasPermission("lockplugin.admin")).thenReturn(true);
        when(other.hasPermission("lockplugin.admin")).thenReturn(true);
        Inventory target = inventory(world, 1);
        Inventory unrelated = inventory(world, 2);
        InventoryView view = mock(InventoryView.class);
        InventoryView unrelatedView = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(target);
        when(unrelatedView.getTopInventory()).thenReturn(unrelated);

        assertFalse(access.mayOpen(admin, target));
        assertFalse(access.mayUse(admin, view));
        when(admin.openInventory(target)).thenAnswer(invocation -> {
            assertTrue(access.mayOpen(admin, target));
            assertFalse(access.mayOpen(admin, unrelated));
            assertFalse(access.mayOpen(other, target));
            return view;
        });
        assertTrue(access.open(admin, target));
        assertFalse(access.mayOpen(admin, target));
        assertTrue(access.mayUse(admin, view));
        assertFalse(access.mayUse(admin, unrelatedView));
        assertFalse(access.mayUse(other, view));
        access.close(admin, view);
        assertFalse(access.mayUse(admin, view));
    }

    @Test void failedOpeningDoesNotLeavePendingGrant() {
        AdminInventoryAccess access = new AdminInventoryAccess();
        Player admin = mock(Player.class);
        World world = mock(World.class);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(admin.getUniqueId()).thenReturn(UUID.randomUUID());
        when(admin.hasPermission("lockplugin.admin")).thenReturn(true);
        Inventory target = inventory(world, 1);
        assertFalse(access.open(admin, target));
        assertFalse(access.mayOpen(admin, target));
    }

    private Inventory inventory(World world, int x) {
        Inventory inventory = mock(Inventory.class);
        Barrel holder = mock(Barrel.class);
        Block block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(64);
        when(holder.isPlaced()).thenReturn(true);
        when(holder.getBlock()).thenReturn(block);
        when(inventory.getHolder(false)).thenReturn(holder);
        return inventory;
    }
}
