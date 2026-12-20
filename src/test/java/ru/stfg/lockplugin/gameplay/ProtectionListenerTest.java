package ru.stfg.lockplugin.gameplay;

import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.*;
import ru.stfg.lockplugin.storage.LockStore;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProtectionListenerTest {
    private final Player player = mock(Player.class);
    private final Block block = mock(Block.class);
    private final PlayerInventory playerInventory = mock(PlayerInventory.class);
    private final ItemFactory items = mock(ItemFactory.class);
    private final LockService locks = mock(LockService.class);
    private final LockRecord locked = new LockRecord(UUID.randomUUID(), UUID.randomUUID(), false,
            UUID.randomUUID(), "Test", true, Map.of(new BlockPos(UUID.randomUUID(), 1, 64, 1), "BARREL"), Set.of());
    private final ProtectionListener listener = new ProtectionListener(mock(LockPlugin.class),
            mock(LockStore.class), items, locks, mock(BindingMenu.class));

    @BeforeEach void setup() {
        when(player.getInventory()).thenReturn(playerInventory);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(locks.at(block)).thenReturn(locked);
    }

    private PlayerInteractEvent click(EquipmentSlot hand, ItemStack stack) {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, stack, block, BlockFace.NORTH, hand);
    }

    private void assertBothDenied(PlayerInteractEvent event) {
        assertEquals(Event.Result.DENY, event.useInteractedBlock());
        assertEquals(Event.Result.DENY, event.useItemInHand());
    }

    @Test void lockedBlockDeniesBothChannelsEvenForOp() {
        when(player.isOp()).thenReturn(true);
        when(player.hasPermission("lockplugin.admin")).thenReturn(true);
        when(locks.isAdmin(player)).thenReturn(true);
        PlayerInteractEvent event = click(EquipmentSlot.HAND, null);
        listener.interact(event);
        assertBothDenied(event);
        verify(locks).deny(player, locked, "interact");
        verify(locks).resync(player, locked);
    }

    @Test void ownerCannotOpenOrdinarilyEither() {
        when(player.getUniqueId()).thenReturn(locked.owner());
        PlayerInteractEvent event = click(EquipmentSlot.HAND, null);
        listener.interact(event);
        assertBothDenied(event);
    }

    @Test void preDeniedBlockStillDeniesItemChannel() {
        PlayerInteractEvent event = click(EquipmentSlot.HAND, null);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.ALLOW);
        listener.interact(event);
        assertBothDenied(event);
    }

    @Test void offhandNormalInteractionCannotOpenLockedBlock() {
        PlayerInteractEvent event = click(EquipmentSlot.OFF_HAND, null);
        listener.interact(event);
        assertBothDenied(event);
    }

    @Test void unlockedAndUnprotectedBlocksAreNotCancelled() {
        when(locks.at(block)).thenReturn(locked.withLocked(false));
        PlayerInteractEvent unlocked = click(EquipmentSlot.HAND, null);
        listener.interact(unlocked);
        assertEquals(Event.Result.ALLOW, unlocked.useInteractedBlock());
        assertEquals(Event.Result.DEFAULT, unlocked.useItemInHand());
        when(locks.at(block)).thenReturn(null);
        PlayerInteractEvent unprotected = click(EquipmentSlot.HAND, null);
        listener.interact(unprotected);
        assertEquals(Event.Result.ALLOW, unprotected.useInteractedBlock());
    }

    @Test void offhandAfterKeyUnlockCannotTriggerVanillaOpen() {
        ItemStack key = mock(ItemStack.class);
        when(items.kind(key)).thenReturn(ItemFactory.Kind.KEY);
        when(playerInventory.getItemInMainHand()).thenReturn(key);
        when(locks.at(block)).thenReturn(locked.withLocked(false));
        PlayerInteractEvent offhand = click(EquipmentSlot.OFF_HAND, null);
        listener.interact(offhand);
        assertBothDenied(offhand);
        verify(locks, never()).setLocked(any(), anyBoolean(), any(), any());
    }

    @Test void keyTogglesStateWithoutRunningVanillaInteraction() {
        ItemStack key = mock(ItemStack.class);
        when(items.kind(key)).thenReturn(ItemFactory.Kind.KEY);
        when(items.opens(key, locked)).thenReturn(true);
        when(player.getName()).thenReturn("Tester");
        when(locks.setLocked(locked, false, "Tester", "LOCK_OPEN")).thenReturn(true);
        when(locks.get(locked.id())).thenReturn(locked.withLocked(false));
        PlayerInteractEvent event = click(EquipmentSlot.HAND, key);
        listener.interact(event);
        assertBothDenied(event);
        verify(locks).setLocked(locked, false, "Tester", "LOCK_OPEN");
        verify(locks).toggled(player, false);
    }

    @Test void wrongKeyAndExternallyDeniedKeyCannotToggle() {
        ItemStack key = mock(ItemStack.class);
        when(items.kind(key)).thenReturn(ItemFactory.Kind.COPY);
        when(items.opens(key, locked)).thenReturn(false);
        PlayerInteractEvent wrong = click(EquipmentSlot.HAND, key);
        listener.interact(wrong);
        assertBothDenied(wrong);
        verify(locks).wrongKey(player, locked, ItemFactory.Kind.COPY);
        when(items.opens(key, locked)).thenReturn(true);
        PlayerInteractEvent external = click(EquipmentSlot.HAND, key);
        external.setUseInteractedBlock(Event.Result.DENY);
        listener.interact(external);
        assertBothDenied(external);
        verify(locks, never()).setLocked(any(), anyBoolean(), any(), any());
    }

    @Test void inventoryOpenHasIndependentGuardForOp() {
        InventoryView view = mock(InventoryView.class);
        Inventory inventory = mock(Inventory.class);
        when(view.getPlayer()).thenReturn(player);
        when(view.getTopInventory()).thenReturn(inventory);
        when(player.hasPermission("lockplugin.admin")).thenReturn(true);
        when(locks.mayOpenInventory(player, inventory)).thenReturn(false);
        InventoryOpenEvent event = new InventoryOpenEvent(view);
        listener.inventoryOpen(event);
        assertTrue(event.isCancelled());
        when(locks.mayOpenInventory(player, inventory)).thenReturn(true);
        InventoryOpenEvent authorized = new InventoryOpenEvent(view);
        listener.inventoryOpen(authorized);
        assertFalse(authorized.isCancelled());
    }

    @Test void physicsIsNeverCancelledAndRedstoneIsDenied() {
        Door door = mock(Door.class);
        when(block.getBlockData()).thenReturn(door);
        Block source = mock(Block.class);
        BlockPhysicsEvent physics = new BlockPhysicsEvent(block, mock(BlockData.class), source);
        listener.physics(physics);
        assertFalse(physics.isCancelled());
        verify(locks).queuePhysics(block);
        verify(locks).queuePhysics(source);
        BlockRedstoneEvent signal = new BlockRedstoneEvent(block, 0, 15);
        listener.redstone(signal);
        assertEquals(0, signal.getNewCurrent());
    }
}
