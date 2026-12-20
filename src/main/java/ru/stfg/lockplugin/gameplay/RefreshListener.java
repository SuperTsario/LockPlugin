package ru.stfg.lockplugin.gameplay;

import org.bukkit.Bukkit;
import org.bukkit.block.Container;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import ru.stfg.lockplugin.item.ItemFactory;

public final class RefreshListener implements Listener {
    private final ItemFactory items;
    public RefreshListener(ItemFactory items) { this.items = items; }

    public void refresh(Inventory inventory) {
        for (int i = 0; i < inventory.getSize(); i++) {
            ItemStack old = inventory.getItem(i);
            ItemStack updated = items.refresh(old);
            if (old != updated) inventory.setItem(i, updated);
        }
    }

    public void online() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            refresh(player.getInventory());
            Inventory top = player.getOpenInventory().getTopInventory();
            // Never rewrite virtual crafting/anvil previews while a transaction is open.
            if (top.getHolder(false) instanceof org.bukkit.block.BlockState
                    || top.getHolder(false) instanceof org.bukkit.block.DoubleChest
                    || top.getType() == org.bukkit.event.inventory.InventoryType.ENDER_CHEST) refresh(top);
            ItemStack cursor = player.getItemOnCursor();
            ItemStack updated = items.refresh(cursor);
            if (cursor != updated) player.setItemOnCursor(updated);
        }
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        refresh(event.getPlayer().getInventory());
        refresh(event.getPlayer().getEnderChest());
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void open(InventoryOpenEvent event) { refresh(event.getInventory()); }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent event) {
        Item entity = event.getItem();
        ItemStack old = entity.getItemStack();
        ItemStack updated = items.refresh(old);
        if (old != updated) entity.setItemStack(updated);
    }
    @EventHandler public void chunk(ChunkLoadEvent event) {
        for (var state : event.getChunk().getTileEntities(false)) {
            if (state instanceof Container container) refresh(container.getInventory());
        }
    }
}
