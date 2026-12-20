package ru.stfg.lockplugin.gameplay;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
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

    public LockService(LockPlugin plugin, LockStore store, ItemFactory items, AuditLog audit) {
        this.plugin = plugin; this.store = store; this.items = items; this.audit = audit;
        store.all().forEach(lock -> reconciliation.addLast(lock.id()));
    }

    public LockRecord at(Block block) {
        LockRecord record = store.at(BlockGroups.pos(block));
        // WorldEdit can bypass Bukkit block events. A stale record must never protect a new material.
        if (record != null && !valid(record)) {
            if (remove(record, "world", "RECONCILE", null)) return null;
        }
        return record;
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
            if (block != null && !entry.getValue().equals(BlockGroups.kind(block))) return false;
        }
        for (BlockPos pos : record.supports()) {
            Block block = BlockGroups.loaded(pos);
            if (block != null && !block.getBlockData().isFaceSturdy(BlockFace.UP, BlockSupport.FULL)) return false;
        }
        return true;
    }

    public void reconcile() {
        int count = Math.min(reconciliation.size(), Math.max(1, plugin.getConfig().getInt("reconcile-groups-per-pass", 100)));
        for (int i = 0; i < count; i++) {
            UUID id = reconciliation.removeFirst();
            LockRecord record = store.get(id);
            if (record == null) continue;
            if (!valid(record) && remove(record, "world", "RECONCILE", null)) continue;
            reconciliation.addLast(id);
        }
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
        if (lock.binding() == null) return false;
        LockRecord changed = lock.withLocked(locked);
        if (!save(changed)) return false;
        if (locked) {
            for (BlockPos pos : lock.blocks().keySet()) {
                Block block = BlockGroups.loaded(pos);
                if (block == null) continue;
                BlockGroups.setOpen(block, false);
                if (block.getState(false) instanceof Container container) {
                    for (HumanEntity viewer : List.copyOf(container.getInventory().getViewers())) viewer.closeInventory();
                }
            }
        }
        log(action, actor, changed, locked ? "locked=true" : "locked=false");
        return true;
    }

    public boolean reset(LockRecord lock, Player admin) {
        if (!save(lock.resetBinding())) return false;
        log("KEY_RESET", admin.getName(), lock, "binding revoked; public binding enabled");
        return true;
    }

    public boolean remove(LockRecord record, String actor, String action, Location drop) {
        if (store.get(record.id()) == null) return true;
        try { store.remove(record); }
        catch (SQLException ex) { plugin.getLogger().severe("Cannot remove lock: " + ex); return false; }
        if (drop != null) drop.getWorld().dropItemNaturally(drop, items.lock());
        log(action, actor, record, "");
        return true;
    }

    public boolean inventoryLocked(Inventory inventory) {
        for (BlockPos pos : BlockGroups.inventoryPositions(inventory)) {
            LockRecord lock = store.at(pos);
            if (lock != null && lock.locked()) return true;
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
    public void deny(Player player, LockRecord lock, String reason) {
        tell(player, "denied", false);
        sound(player, Sound.BLOCK_IRON_TRAPDOOR_CLOSE);
        log("DENIED", player.getName(), lock, reason);
    }
}
