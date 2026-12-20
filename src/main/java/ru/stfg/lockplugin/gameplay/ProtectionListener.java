package ru.stfg.lockplugin.gameplay;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.*;
import ru.stfg.lockplugin.storage.LockStore;

import java.util.*;

public final class ProtectionListener implements Listener {
    private final LockPlugin plugin;
    private final LockStore store;
    private final ItemFactory items;
    private final LockService locks;
    private final BindingMenu menu;

    public ProtectionListener(LockPlugin plugin, LockStore store, ItemFactory items, LockService locks, BindingMenu menu) {
        this.plugin = plugin; this.store = store; this.items = items; this.locks = locks; this.menu = menu;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        ItemStack held = event.getItem();
        ItemFactory.Kind kind = items.kind(held);
        boolean main = event.getHand() == EquipmentSlot.HAND;
        if (!main && (kind != null || items.kind(player.getInventory().getItemInMainHand()) != null)) {
            event.setCancelled(true); return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) return;
        LockRecord lock = locks.at(block);
        if (kind == null) {
            if (lock != null && lock.locked()) {
                if (!locks.isAdmin(player)) {
                    event.setCancelled(true);
                    if (main) locks.deny(player, lock, "interact");
                } else if (main) locks.log("ADMIN_BYPASS", player.getName(), lock, "interact");
            }
            return;
        }
        // Never let custom trial keys enter a vanilla vault or let a head become a block.
        event.setCancelled(true);
        if (!main || player.getGameMode() == GameMode.SPECTATOR) return;
        if (block.getType() == Material.VAULT) { locks.tell(player, "no-vault", false); return; }
        if (kind == ItemFactory.Kind.LOCK) {
            if (lock != null) { locks.tell(player, "already", false); return; }
            if (locks.install(player, block, false) != null) {
                ItemStack stack = player.getInventory().getItemInMainHand();
                stack.setAmount(stack.getAmount() - 1);
                player.getInventory().setItemInMainHand(stack.getAmount() == 0 ? null : stack);
            }
            return;
        }
        if (lock == null) { locks.tell(player, "missing", false); return; }
        if (items.reusable(held)) {
            if (lock.binding() != null) { locks.tell(player, "already-bound", false); return; }
            if (!lock.canBind(player.getUniqueId())) {
                locks.tell(player, "not-owner", false);
                locks.log("BIND_DENIED", player.getName(), lock, "not owner");
                return;
            }
            menu.open(player, lock, BlockGroups.pos(block)); return;
        }
        if (lock.binding() == null) { locks.tell(player, "unbound", false); return; }
        if (!items.opens(held, lock)) {
            locks.tell(player, "wrong-key", false);
            locks.sound(player, Sound.BLOCK_IRON_TRAPDOOR_CLOSE);
            locks.log("WRONG_KEY", player.getName(), lock, "kind=" + kind);
            return;
        }
        boolean next = !lock.locked();
        String action = kind == ItemFactory.Kind.MASTER ? "MASTER_KEY_USE" : next ? "LOCK_CLOSE" : "LOCK_OPEN";
        if (locks.setLocked(lock, next, player.getName(), action)) {
            locks.tell(player, next ? "locked" : "unlocked", true);
            locks.sound(player, next ? Sound.BLOCK_IRON_DOOR_CLOSE : Sound.BLOCK_IRON_DOOR_OPEN);
        } else locks.tell(player, "error", false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakProtection(BlockBreakEvent event) {
        for (LockRecord lock : locks.affected(event.getBlock())) {
            if (!locks.mayBreak(event.getPlayer(), lock)) {
                event.setCancelled(true);
                locks.deny(event.getPlayer(), lock, "break");
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void breakAllowed(BlockBreakEvent event) {
        // Commit only after ordinary protection callbacks have had a chance to cancel.
        List<LockRecord> affected = locks.affected(event.getBlock());
        if (affected.stream().anyMatch(record -> !locks.mayBreak(event.getPlayer(), record))) {
            event.setCancelled(true);
            return;
        }
        for (LockRecord record : affected) {
            if (!locks.remove(record, event.getPlayer().getName(), "LOCK_BREAK",
                    event.getBlock().getLocation().add(.5, .5, .5))) {
                // Fail closed on a storage error instead of leaving phantom protection.
                event.setCancelled(true); return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void placeGuard(BlockPlaceEvent event) {
        if (items.kind(event.getItemInHand()) == ItemFactory.Kind.LOCK) {
            event.setCancelled(true); locks.tell(event.getPlayer(), "no-place", false); return;
        }
        LockRecord existing = store.at(BlockGroups.pos(event.getBlockPlaced()));
        if (existing != null && existing.locked() && !locks.isAdmin(event.getPlayer())) {
            event.setCancelled(true); locks.deny(event.getPlayer(), existing, "replace");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void splitChest(BlockPlaceEvent event) {
        Block placed = event.getBlockPlaced();
        if (!(placed.getBlockData() instanceof Chest data) || data.getType() == Chest.Type.SINGLE) return;
        Block other = BlockGroups.otherChest(placed, data);
        if (other == null || store.at(BlockGroups.pos(other)) == null) return;
        if (other.getBlockData() instanceof Chest neighbor) {
            data.setType(Chest.Type.SINGLE);
            neighbor.setType(Chest.Type.SINGLE);
            placed.setBlockData(data, false);
            other.setBlockData(neighbor, false);
            locks.tell(event.getPlayer(), "chest-conflict", false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void redstone(BlockRedstoneEvent event) {
        LockRecord lock = store.at(BlockGroups.pos(event.getBlock()));
        if (lock != null && lock.locked()) event.setNewCurrent(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void physics(BlockPhysicsEvent event) {
        LockRecord lock = store.at(BlockGroups.pos(event.getBlock()));
        if (lock != null && lock.locked()
                && event.getBlock().getBlockData() instanceof org.bukkit.block.data.Openable) {
            event.setCancelled(true);
        }
    }

    private boolean protectedFromEnvironment(Block block) {
        return locks.affected(block).stream().anyMatch(LockRecord::locked);
    }

    private void removeUnlocked(Block block, String action) {
        for (LockRecord lock : locks.affected(block)) if (!lock.locked()) {
            locks.remove(lock, "environment", action, block.getLocation().add(.5, .5, .5));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void explode(EntityExplodeEvent event) { event.blockList().removeIf(this::protectedFromEnvironment); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void explode(BlockExplodeEvent event) { event.blockList().removeIf(this::protectedFromEnvironment); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explosionRemoval(EntityExplodeEvent event) {
        for (Block block : event.blockList()) removeUnlocked(block, "LOCK_EXPLOSION");
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explosionRemoval(BlockExplodeEvent event) {
        for (Block block : event.blockList()) removeUnlocked(block, "LOCK_EXPLOSION");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void burn(BlockBurnEvent event) {
        if (protectedFromEnvironment(event.getBlock())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void burnRemoval(BlockBurnEvent event) { removeUnlocked(event.getBlock(), "LOCK_BURN"); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void entityChange(EntityChangeBlockEvent event) {
        if (protectedFromEnvironment(event.getBlock())) event.setCancelled(true);
        else if (event.getTo() != event.getBlock().getType()) removeUnlocked(event.getBlock(), "LOCK_ENTITY_CHANGE");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fade(BlockFadeEvent event) {
        if (protectedFromEnvironment(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void flow(BlockFromToEvent event) {
        if (protectedFromEnvironment(event.getToBlock())) event.setCancelled(true);
    }

    private boolean piston(List<Block> blocks, org.bukkit.block.BlockFace direction) {
        for (Block block : blocks) {
            if (store.at(BlockGroups.pos(block)) != null || !store.supporting(BlockGroups.pos(block)).isEmpty()
                    || store.at(BlockGroups.pos(block.getRelative(direction))) != null) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent event) {
        if (piston(event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent event) {
        if (piston(event.getBlocks(), event.getDirection().getOppositeFace())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void inventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && locks.inventoryLocked(event.getInventory()) && !locks.isAdmin(player)) {
            event.setCancelled(true); locks.tell(player, "denied", false);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(InventoryMoveItemEvent event) {
        if (locks.inventoryLocked(event.getSource()) || locks.inventoryLocked(event.getDestination())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void inventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && !locks.isAdmin(player)
                && locks.inventoryLocked(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && !locks.isAdmin(player)
                && locks.inventoryLocked(event.getView().getTopInventory())) event.setCancelled(true);
    }
}
