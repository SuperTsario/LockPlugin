package ru.stfg.lockplugin.gameplay;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.*;
import ru.stfg.lockplugin.storage.*;

import java.sql.SQLException;
import java.util.*;

public final class LockService {
    private final LockPlugin plugin;
    private final LockStore store;
    private final ItemFactory items;
    private final AuditLog audit;
    private final Deque<UUID> reconciliation = new ArrayDeque<>();
    private final Set<UUID> invalidLastPass = new HashSet<>();
    private final Set<UUID> pendingRepairs = new LinkedHashSet<>();
    private final Map<UUID, Set<BlockPos>> pendingResync = new HashMap<>();
    private final Map<UUID, Set<BlockPos>> forcedOpen = new HashMap<>();
    private final AdminInventoryAccess adminAccess = new AdminInventoryAccess();

    public LockService(LockPlugin plugin, LockStore store, ItemFactory items, AuditLog audit) {
        this.plugin = plugin; this.store = store; this.items = items; this.audit = audit;
        store.all().forEach(lock -> reconciliation.addLast(lock.id()));
    }

    public LockRecord at(Block block) {
        LockRecord direct = store.at(BlockGroups.pos(block));
        if (direct != null) return direct;
        // A valid physical counterpart shares protection even if an external edit changed
        // geometry before the next reconciliation. Never erase a record during interaction.
        Block other = BlockGroups.counterpart(block);
        return other == null ? null : store.at(BlockGroups.pos(other));
    }

    public List<LockRecord> affected(Block block) {
        Set<LockRecord> result = new LinkedHashSet<>(store.supporting(BlockGroups.pos(block)));
        LockRecord direct = at(block);
        if (direct != null) result.add(direct);
        return List.copyOf(result);
    }

    public boolean valid(LockRecord record) {
        for (var entry : record.blocks().entrySet()) {
            Block block = BlockGroups.loaded(entry.getKey());
            if (block != null && !BlockGroups.sameMaterial(entry.getValue(), BlockGroups.kind(block))) return false;
        }
        // Support checks are protection rules, not proof of deletion. Otherwise temporary
        // support updates could silently revoke a still-existing door.
        return true;
    }

    public void reconcile() {
        int count = Math.min(reconciliation.size(), Math.max(1, plugin.getConfig().getInt("reconcile-groups-per-pass", 100)));
        for (int i = 0; i < count; i++) {
            UUID id = reconciliation.removeFirst();
            LockRecord record = store.get(id);
            if (record == null) { invalidLastPass.remove(id); continue; }
            if (!valid(record)) {
                // Revoke only after two observations on different reconciliation passes.
                // A transient block update must not become an unlock or lose the key.
                if (!invalidLastPass.add(id) && remove(record, "world", "RECONCILE", null)) continue;
            } else {
                invalidLastPass.remove(id);
                repair(record);
            }
            reconciliation.addLast(id);
        }
    }

    /** Physics normally stays enabled. Only queue a cheap, deduplicated check of known locks. */
    public void queuePhysics(Block block) {
        LockRecord lock = store.at(BlockGroups.pos(block));
        if (lock != null && lock.locked()) pendingRepairs.add(lock.id());
    }

    public void resync(Player player, LockRecord lock) {
        if (lock == null) return;
        pendingRepairs.add(lock.id());
        Set<BlockPos> positions = pendingResync.computeIfAbsent(player.getUniqueId(), ignored -> new LinkedHashSet<>());
        for (BlockPos pos : lock.blocks().keySet()) {
            if (positions.size() >= 64) break;
            positions.add(pos);
        }
    }

    public void flushRepairs() {
        if (pendingRepairs.isEmpty() && pendingResync.isEmpty()) return;
        List<UUID> repairs = List.copyOf(pendingRepairs);
        pendingRepairs.clear();
        for (UUID id : repairs) {
            LockRecord lock = store.get(id);
            if (lock != null) repair(lock);
        }
        var resync = new HashMap<>(pendingResync);
        pendingResync.clear();
        for (var entry : resync.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue;
            for (BlockPos pos : entry.getValue()) {
                if (!player.getWorld().getUID().equals(pos.world())) continue;
                Block block = BlockGroups.loaded(pos);
                if (block != null && block.getBlockData() instanceof Openable) {
                    // Correct client prediction using the CURRENT server state, never an old
                    // snapshot which might undo the visuals of a subsequent valid click.
                    player.sendBlockChange(block.getLocation(), block.getBlockData());
                }
            }
        }
    }

    private void repair(LockRecord record) {
        Set<BlockPos> overrides = forcedOpen.getOrDefault(record.id(), Set.of());
        for (var entry : record.blocks().entrySet()) {
            BlockPos position = entry.getKey();
            Block block = BlockGroups.loaded(position);
            if (block == null || !BlockGroups.sameMaterial(entry.getValue(), BlockGroups.kind(block))) continue;
            if (block.getBlockData() instanceof Door lower) {
                // Use the persisted bottom coordinate, not potentially desynchronized Half data.
                if (!entry.getValue().contains(":BOTTOM:")) continue;
                BlockPos top = new BlockPos(position.world(), position.x(), position.y() + 1, position.z());
                if (!record.blocks().containsKey(top)) continue;
                boolean open = record.locked() ? overrides.contains(position) : lower.isOpen();
                BlockGroups.setDoor(block, open, record.locked());
            } else if (block.getBlockData() instanceof Openable && record.locked()) {
                BlockGroups.setOpen(block, overrides.contains(position), true);
            } else if (block.getBlockData() instanceof Chest chest && chest.getType() != Chest.Type.SINGLE) {
                Block other = BlockGroups.counterpart(block);
                if (other != null && !record.blocks().containsKey(BlockGroups.pos(other))
                        && other.getBlockData() instanceof Chest neighbor) {
                    // Existing locks never grow merely because a chest has merged.
                    chest.setType(Chest.Type.SINGLE);
                    neighbor.setType(Chest.Type.SINGLE);
                    block.setBlockData(chest, false);
                    other.setBlockData(neighbor, false);
                }
            }
        }
    }

    public boolean openAdmin(Player player, Block block, LockRecord lock) {
        if (!isAdmin(player)) return false;
        if (block.getBlockData() instanceof Openable) {
            Block root = BlockGroups.doorRoot(block);
            if (lock != null) {
                String geometry = lock.blocks().getOrDefault(BlockGroups.pos(block), "");
                if (geometry.contains(":TOP:")) root = block.getRelative(BlockFace.DOWN);
                else if (geometry.contains(":BOTTOM:")) root = block;
            }
            boolean door = root.getBlockData() instanceof Door;
            boolean opened = door ? BlockGroups.setDoor(root, true, lock != null && lock.locked())
                    : BlockGroups.setOpen(root, true, lock != null && lock.locked());
            if (opened && lock != null && lock.locked()) {
                forcedOpen.computeIfAbsent(lock.id(), ignored -> new HashSet<>()).add(BlockGroups.pos(root));
            }
            if (opened) resync(player, lock);
            return opened;
        }
        if (block.getState(false) instanceof Container container) {
            return adminAccess.open(player, container.getInventory());
        }
        return false;
    }

    public boolean mayOpenInventory(Player player, Inventory inventory) {
        return !inventoryLocked(inventory) || adminAccess.mayOpen(player, inventory);
    }

    public boolean mayUseInventory(Player player, InventoryView view) {
        return !inventoryLocked(view.getTopInventory()) || adminAccess.mayUse(player, view);
    }

    public void closeInventory(Player player, InventoryView view) { adminAccess.close(player, view); }

    public void playerQuit(Player player) {
        adminAccess.clear(player);
        pendingResync.remove(player.getUniqueId());
    }

    public boolean isAdmin(Player player) { return player.hasPermission("lockplugin.admin"); }

    /** Future territory plugins can replace this single decision with a region-specific grant. */
    public boolean mayBreak(Player player, LockRecord record) {
        return !record.locked() || record.owner().equals(player.getUniqueId()) || isAdmin(player);
    }

    public boolean save(LockRecord record) {
        try { store.save(record); return true; }
        catch (SQLException ex) {
            plugin.getLogger().severe("Cannot save lock " + record.id() + ": " + ex);
            return false;
        }
    }

    public LockRecord install(Player player, Block block, boolean publicBinding) {
        BlockGroups.Group group = BlockGroups.find(block);
        if (group == null) { tell(player, "unsupported", false); return null; }
        for (BlockPos pos : group.blocks().keySet()) {
            Block member = BlockGroups.loaded(pos);
            if (member == null || at(member) != null) { tell(player, "already", false); return null; }
        }
        LockRecord record = new LockRecord(UUID.randomUUID(), player.getUniqueId(), publicBinding,
                null, null, false, group.blocks(), group.supports());
        if (!save(record)) { tell(player, "error", false); return null; }
        reconciliation.addLast(record.id());
        log("LOCK_INSTALL", player.getName(), record, publicBinding ? "admin=true" : "");
        tell(player, "installed", true);
        sound(player, Sound.BLOCK_IRON_DOOR_CLOSE);
        return record;
    }

    public boolean bind(Player player, LockRecord record, String name) {
        LockRecord current = store.get(record.id());
        if (current == null || !current.canBind(player.getUniqueId()) || !valid(current)) return false;
        LockRecord bound = current.bind(player.getUniqueId(), name);
        if (!save(bound)) return false;
        log("KEY_BIND", player.getName(), bound, "name=" + name);
        tell(player, "bound", true);
        sound(player, Sound.BLOCK_ANVIL_USE);
        return true;
    }

    public LockRecord get(UUID id) { return store.get(id); }

    public boolean setLocked(LockRecord lock, boolean locked, String actor, String action) {
        LockRecord current = store.get(lock.id());
        if (current == null || current.binding() == null || !valid(current)) return false;
        // Restore the locked physical state before unlocking so a legacy split door
        // cannot accidentally open as a side effect of the key.
        if (current.locked() && !locked) repair(current);
        LockRecord changed = current.withLocked(locked);
        if (!save(changed)) return false;
        if (locked) {
            forcedOpen.remove(lock.id());
            repair(changed);
            for (BlockPos pos : changed.blocks().keySet()) {
                Block block = BlockGroups.loaded(pos);
                if (block != null && block.getState(false) instanceof Container container) {
                    for (HumanEntity viewer : List.copyOf(container.getInventory().getViewers())) viewer.closeInventory();
                }
            }
        } else {
            // Do not physically open an unlocked door. Normalize a legacy split state.
            forcedOpen.remove(lock.id());
            repair(changed);
        }
        pendingRepairs.add(lock.id());
        log(action, actor, changed, locked ? "locked=true" : "locked=false");
        return true;
    }

    public boolean reset(LockRecord lock, Player admin) {
        if (!save(lock.resetBinding())) return false;
        forcedOpen.remove(lock.id());
        log("KEY_RESET", admin.getName(), lock, "binding revoked; public binding enabled");
        return true;
    }

    public boolean remove(LockRecord record, String actor, String action, Location drop) {
        if (store.get(record.id()) == null) return true;
        try { store.remove(record); }
        catch (SQLException ex) { plugin.getLogger().severe("Cannot remove lock: " + ex); return false; }
        forcedOpen.remove(record.id());
        invalidLastPass.remove(record.id());
        pendingRepairs.remove(record.id());
        if (drop != null) drop.getWorld().dropItemNaturally(drop, items.lock());
        log(action, actor, record, "");
        return true;
    }

    public boolean inventoryLocked(Inventory inventory) {
        Set<BlockPos> positions = BlockGroups.inventoryPositions(inventory);
        for (BlockPos pos : positions) {
            LockRecord lock = store.at(pos);
            if (lock != null && lock.locked()) return true;
        }
        // Fallback for a wrapper exposing just one location of a physically merged chest.
        for (BlockPos pos : positions) {
            Block block = BlockGroups.loaded(pos);
            if (block == null) continue;
            Block other = BlockGroups.counterpart(block);
            LockRecord paired = other == null ? null : store.at(BlockGroups.pos(other));
            if (paired != null && paired.locked()) return true;
        }
        return false;
    }

    public void log(String action, String actor, LockRecord lock, String detail) {
        audit.log(action, actor, "lock=" + lock.id() + " binding=" + lock.binding() +
                " blocks=" + lock.blocks().keySet() + " " + detail);
    }

    public void tell(Player player, String key, boolean success) {
        player.sendActionBar(ItemFactory.text(plugin.message(key), success ? NamedTextColor.GREEN : NamedTextColor.RED));
    }
    public void sound(Player player, Sound sound) {
        if (plugin.getConfig().getBoolean("sounds", true)) player.playSound(player.getLocation(), sound, 0.55f, 1.25f);
    }
    public void wrongKey(Player player, LockRecord lock, ItemFactory.Kind kind) {
        tell(player, "wrong-key", false);
        sound(player, Sound.BLOCK_IRON_TRAPDOOR_CLOSE);
        log("WRONG_KEY", player.getName(), lock, "kind=" + kind);
    }

    public void toggled(Player player, boolean locked) {
        tell(player, locked ? "locked" : "unlocked", true);
        sound(player, locked ? Sound.BLOCK_IRON_DOOR_CLOSE : Sound.BLOCK_IRON_DOOR_OPEN);
    }

    public void deny(Player player, LockRecord lock, String reason) {
        tell(player, "denied", false);
        sound(player, Sound.BLOCK_IRON_TRAPDOOR_CLOSE);
        log("DENIED", player.getName(), lock, reason);
    }
}
