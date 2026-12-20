package ru.stfg.lockplugin.gameplay;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import ru.stfg.lockplugin.model.BlockPos;

import java.util.*;

/**
 * A command grants access to one real inventory view, not a permanent OP bypass.
 * The pending grant exists only while openInventory fires its synchronous open event.
 */
public final class AdminInventoryAccess {
    private record ViewGrant(InventoryView view, Set<BlockPos> positions) {}
    private final Map<UUID, Set<BlockPos>> pending = new HashMap<>();
    private final Map<UUID, ViewGrant> views = new HashMap<>();

    public boolean open(Player player, Inventory inventory) {
        if (!player.hasPermission("lockplugin.admin")) return false;
        Set<BlockPos> positions = Set.copyOf(BlockGroups.inventoryPositions(inventory));
        if (positions.isEmpty()) return false;
        UUID id = player.getUniqueId();
        pending.put(id, positions);
        try {
            InventoryView view = player.openInventory(inventory);
            if (view == null || !positions.equals(BlockGroups.inventoryPositions(view.getTopInventory()))) return false;
            views.put(id, new ViewGrant(view, positions));
            return true;
        } finally {
            pending.remove(id);
        }
    }

    public boolean mayOpen(Player player, Inventory inventory) {
        Set<BlockPos> positions = pending.get(player.getUniqueId());
        return player.hasPermission("lockplugin.admin") && positions != null
                && positions.equals(BlockGroups.inventoryPositions(inventory));
    }

    public boolean mayUse(Player player, InventoryView view) {
        ViewGrant grant = views.get(player.getUniqueId());
        return player.hasPermission("lockplugin.admin") && grant != null
                && grant.view().equals(view)
                && grant.positions().equals(BlockGroups.inventoryPositions(view.getTopInventory()));
    }

    public void close(Player player, InventoryView view) {
        UUID id = player.getUniqueId();
        ViewGrant grant = views.get(id);
        if (grant != null && grant.view().equals(view)) views.remove(id);
    }

    public void clear(Player player) {
        pending.remove(player.getUniqueId());
        views.remove(player.getUniqueId());
    }
}
