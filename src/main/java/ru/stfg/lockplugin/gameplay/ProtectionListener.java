package ru.stfg.lockplugin.gameplay;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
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

    /** The two independent interaction results must both be denied. */
    private static void cancelInteraction(PlayerInteractEvent event) {
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        ItemStack held = event.getItem();
        ItemFactory.Kind kind = items.kind(held);
        boolean main = event.getHand() == EquipmentSlot.HAND;
        LockRecord lock = locks.at(block);

        // A second hand must never execute a key action or open the block immediately
        // after a main-hand key action releases the lock.
        if (!main && (kind != null || items.kind(player.getInventory().getItemInMainHand()) != null)) {
            cancelInteraction(event);
            locks.resync(player, lock);
            return;
        }

        // Do this even if Paper or another plugin already denied the block half of
        // this event: the held item can have an independent ALLOW result.
        if (kind == null) {
            if (lock != null && lock.locked()) {
                cancelInteraction(event);
                locks.resync(player, lock);
                if (main) locks.deny(player, lock, "interact");
            }
            return;
        }

        // Consume plugin-item interactions, not the vanilla block/item interaction.
        // Respect existing denials from world protection or spectator mode.
        boolean previouslyDenied = event.useInteractedBlock() == Event.Result.DENY
                || event.useItemInHand() == Event.Result.DENY;
        cancelInteraction(event);
        locks.resync(player, lock);
        if (previouslyDenied || !main || player.getGameMode() == GameMode.SPECTATOR) return;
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
            locks.wrongKey(player, lock, kind);
            return;
        }
        boolean next = !lock.locked();
        String action = kind == ItemFactory.Kind.MASTER ? "MASTER_KEY_USE" : next ? "LOCK_CLOSE" : "LOCK_OPEN";
        if (locks.setLocked(lock, next, player.getName(), action)) {
            locks.resync(player, locks.get(lock.id()));
            locks.toggled(player, next);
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

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(BlockDamageEvent event) {
        for (LockRecord lock : locks.affected(event.getBlock())) {
            if (!locks.mayBreak(event.getPlayer(), lock)) {
                event.setCancelled(true);
                locks.resync(event.getPlayer(), lock);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void breakAllowed(BlockBreakEvent event) {
        // Do not mutate the world or cancel a MONITOR event. A different plugin may
        // still prevent the break. Verify actual disappearance on the next tick.
        List<LockRecord> affected = locks.affected(event.getBlock());
        if (affected.isEmpty() || affected.stream().anyMatch(record -> !locks.mayBreak(event.getPlayer(), record))) return;
        confirmRemoval(event.getBlock(), affected, event.getPlayer().getName(), "LOCK_BREAK");
    }

    private void confirmRemoval(Block block, List<LockRecord> affected, String actor, String action) {
        if (affected.isEmpty()) return;
        BlockPos position = BlockGroups.pos(block);
        Material previous = block.getType();
        Location drop = block.getLocation().add(.5, .5, .5);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Block actual = BlockGroups.loaded(position);
            if (actual == null) return;
            for (LockRecord old : affected) {
                LockRecord current = locks.get(old.id());
                if (current == null) continue;
                // The event was for a real block break, not a visual state change.
                if (actual.getType() != previous || !locks.valid(current)) {
                    locks.remove(current, actor, action, drop);
                }
            }
        });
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
        LockRecord lock = locks.at(event.getBlock());
        if (lock != null && lock.locked() && event.getBlock().getBlockData() instanceof Openable) {
            event.setNewCurrent(0);
            locks.queuePhysics(event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void physics(BlockPhysicsEvent event) {
        // Never cancel door physics. Neighbor/half updates are needed for vanilla
        // consistency. A bounded, deduplicated follow-up repairs unexpected changes.
        locks.queuePhysics(event.getBlock());
        locks.queuePhysics(event.getSourceBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void entityInteract(EntityInteractEvent event) {
        LockRecord lock = locks.at(event.getBlock());
        if (lock != null && lock.locked()) {
            event.setCancelled(true);
            locks.queuePhysics(event.getBlock());
        }
    }

    private boolean protectedFromEnvironment(Block block) {
        return locks.affected(block).stream().anyMatch(LockRecord::locked);
    }

    private void removeUnlocked(Block block, String action) {
        List<LockRecord> unlocked = locks.affected(block).stream().filter(lock -> !lock.locked()).toList();
        confirmRemoval(block, unlocked, "environment", action);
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
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void entityRemoval(EntityChangeBlockEvent event) {
        if (event.getTo() != event.getBlock().getType()) removeUnlocked(event.getBlock(), "LOCK_ENTITY_CHANGE");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fade(BlockFadeEvent event) {
        if (protectedFromEnvironment(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void flow(BlockFromToEvent event) {
        if (protectedFromEnvironment(event.getToBlock())) event.setCancelled(true);
    }

    private boolean immovable(Block block) {
        BlockPos pos = BlockGroups.pos(block);
        return locks.at(block) != null || !store.supporting(pos).isEmpty();
    }

    private boolean piston(List<Block> blocks, org.bukkit.block.BlockFace direction) {
        for (Block block : blocks) {
            if (immovable(block) || immovable(block.getRelative(direction))) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent event) {
        if (immovable(event.getBlock().getRelative(event.getDirection()))
                || piston(event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent event) {
        if (piston(event.getBlocks(), event.getDirection().getOppositeFace())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void inventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && !locks.mayOpenInventory(player, event.getInventory())) {
            event.setCancelled(true);
            locks.tell(player, "denied", false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(InventoryMoveItemEvent event) {
        if (locks.inventoryLocked(event.getSource()) || locks.inventoryLocked(event.getDestination())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void inventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && !locks.mayUseInventory(player, event.getView())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && !locks.mayUseInventory(player, event.getView())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void close(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) locks.closeInventory(player, event.getView());
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) { locks.playerQuit(event.getPlayer()); }
}
