package ru.stfg.lockplugin.gameplay;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DoorStateTest {
    @Test void closingPoweredPairRepairsBothHalvesWithoutPhysics() {
        Block bottom = mock(Block.class), top = mock(Block.class);
        Door lower = mock(Door.class), upper = mock(Door.class);
        when(bottom.getRelative(BlockFace.UP)).thenReturn(top);
        when(bottom.getType()).thenReturn(Material.OAK_DOOR);
        when(top.getType()).thenReturn(Material.OAK_DOOR);
        when(bottom.getBlockData()).thenReturn(lower);
        when(top.getBlockData()).thenReturn(upper);
        when(lower.getHalf()).thenReturn(Bisected.Half.BOTTOM);
        when(upper.getHalf()).thenReturn(Bisected.Half.TOP);
        when(lower.getFacing()).thenReturn(BlockFace.NORTH);
        when(upper.getFacing()).thenReturn(BlockFace.EAST);
        when(lower.getHinge()).thenReturn(Door.Hinge.LEFT);
        when(upper.getHinge()).thenReturn(Door.Hinge.RIGHT);
        when(lower.isOpen()).thenReturn(true);
        when(upper.isOpen()).thenReturn(false);
        when(lower.isPowered()).thenReturn(true);
        when(upper.isPowered()).thenReturn(true);

        assertTrue(BlockGroups.setDoor(bottom, false, true));
        verify(lower).setOpen(false);
        verify(upper).setOpen(false);
        verify(lower).setPowered(false);
        verify(upper).setPowered(false);
        verify(upper).setFacing(BlockFace.NORTH);
        verify(upper).setHinge(Door.Hinge.LEFT);
        verify(bottom).setBlockData(lower, false);
        verify(top).setBlockData(upper, false);
        verify(bottom, never()).setBlockData(any(), eq(true));
        verify(top, never()).setBlockData(any(), eq(true));
    }

    @Test void openingFromUpperHalfUpdatesBoth() {
        Block bottom = mock(Block.class), top = mock(Block.class);
        Door lower = mock(Door.class), upper = mock(Door.class);
        when(top.getRelative(BlockFace.DOWN)).thenReturn(bottom);
        when(bottom.getRelative(BlockFace.UP)).thenReturn(top);
        when(bottom.getType()).thenReturn(Material.OAK_DOOR);
        when(top.getType()).thenReturn(Material.OAK_DOOR);
        when(bottom.getBlockData()).thenReturn(lower);
        when(top.getBlockData()).thenReturn(upper);
        when(lower.getHalf()).thenReturn(Bisected.Half.BOTTOM);
        when(upper.getHalf()).thenReturn(Bisected.Half.TOP);
        when(lower.getFacing()).thenReturn(BlockFace.NORTH);
        when(upper.getFacing()).thenReturn(BlockFace.NORTH);
        when(lower.getHinge()).thenReturn(Door.Hinge.LEFT);
        when(upper.getHinge()).thenReturn(Door.Hinge.LEFT);
        assertTrue(BlockGroups.setOpen(top, true, true));
        verify(lower).setOpen(true);
        verify(upper).setOpen(true);
        verify(bottom).setBlockData(lower, false);
        verify(top).setBlockData(upper, false);
    }

    @Test void geometryUpdatesDoNotInvalidateLegacyRecords() {
        assertTrue(BlockGroups.sameMaterial("OAK_DOOR:BOTTOM:NORTH:LEFT", "OAK_DOOR:TOP:EAST:RIGHT"));
        assertTrue(BlockGroups.sameMaterial("COPPER_CHEST:SINGLE:NORTH", "COPPER_CHEST:LEFT:EAST"));
        assertFalse(BlockGroups.sameMaterial("OAK_DOOR:BOTTOM:NORTH:LEFT", "SPRUCE_DOOR:BOTTOM:NORTH:LEFT"));
        assertFalse(BlockGroups.sameMaterial("BARREL", null));
    }
}
