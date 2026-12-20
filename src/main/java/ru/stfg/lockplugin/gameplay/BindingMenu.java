package ru.stfg.lockplugin.gameplay;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.*;

import java.util.*;

public final class BindingMenu implements Listener {
    private record Session(UUID lock, BlockPos target, int slot, ItemStack original, AnvilView view) {}
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final LockPlugin plugin;
    private final ItemFactory items;
    private final LockService locks;

    public BindingMenu(LockPlugin plugin, ItemFactory items, LockService locks) {
        this.plugin = plugin; this.items = items; this.locks = locks;
    }

    public void open(Player player, LockRecord lock, BlockPos target) {
        UUID id = player.getUniqueId();
        if (sessions.containsKey(id)) return;
        int slot = player.getInventory().getHeldItemSlot();
        ItemStack original = player.getInventory().getItem(slot);
        if (!items.reusable(original) || original.getAmount() != 1) return;
        AnvilView view = MenuType.ANVIL.create(player, ItemFactory.text(plugin.message("menu"), NamedTextColor.WHITE));
        view.open();
        // Another plugin may refuse to open the virtual anvil. There is no session
        // and no fake input item unless the intended view actually opened.
        if (!view.getTopInventory().equals(player.getOpenInventory().getTopInventory())) return;
        sessions.put(id, new Session(lock.id(), target, slot, original.clone(), view));
        ItemStack prompt = new ItemStack(Material.PAPER);
        ItemMeta meta = prompt.getItemMeta();
        meta.displayName(ItemFactory.text("Название", NamedTextColor.WHITE));
        prompt.setItemMeta(meta);
        view.getTopInventory().setItem(0, prompt);
    }

    private Session session(InventoryView view) {
        Session session = sessions.get(view.getPlayer().getUniqueId());
        return session != null && session.view().getTopInventory().equals(view.getTopInventory()) ? session : null;
    }

    private static String name(AnvilView view) {
        String text = view.getRenameText();
        return text == null ? "" : text.strip();
    }

    public static boolean validName(String text) {
        return !text.isBlank() && text.codePointCount(0, text.length()) <= 40
                && text.codePoints().noneMatch(cp -> Character.isISOControl(cp) || cp == '§');
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void prepare(PrepareAnvilEvent event) {
        if (session(event.getView()) == null) return;
        String name = name(event.getView());
        event.getView().setRepairCost(0);
        event.getView().setRepairItemCountCost(0);
        ItemStack preview = new ItemStack(Material.TRIAL_KEY);
        ItemMeta meta = preview.getItemMeta();
        meta.displayName(ItemFactory.text(ItemFactory.keyName(name), NamedTextColor.WHITE));
        preview.setItemMeta(meta);
        event.setResult(validName(name) ? preview : null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(InventoryClickEvent event) {
        Session session = session(event.getView());
        if (session == null) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() != 2
                || (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT)) return;
        String name = name(session.view());
        if (!validName(name)) { locks.tell(player, "invalid-name", false); return; }
        // Revalidate the actual inventory slot, block, owner and reach at commit time.
        ItemStack current = player.getInventory().getItem(session.slot());
        LockRecord lock = locks.get(session.lock());
        BlockPos target = session.target();
        var block = BlockGroups.loaded(target);
        if (!items.reusable(current) || current.getAmount() != 1
                || !Objects.equals(items.ref(session.original()), items.ref(current))
                || lock == null || block == null
                || !player.getWorld().getUID().equals(target.world())
                || player.getLocation().distanceSquared(block.getLocation().add(.5, .5, .5)) > 36
                || !locks.bind(player, lock, name)) {
            locks.tell(player, "invalid-session", false); return;
        }
        player.getInventory().setItem(session.slot(), items.key(locks.get(lock.id()).key(), false));
        clear(player.getUniqueId(), session);
        Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drag(InventoryDragEvent event) {
        if (session(event.getView()) != null) event.setCancelled(true);
    }

    @EventHandler
    public void close(InventoryCloseEvent event) {
        Session session = session(event.getView());
        if (session != null) clear(event.getPlayer().getUniqueId(), session);
    }

    public boolean active(InventoryView view) { return session(view) != null; }

    private void clear(UUID player, Session session) {
        session.view().getTopInventory().clear();
        sessions.remove(player);
    }

    public void closeAll() {
        for (UUID id : List.copyOf(sessions.keySet())) {
            Session session = sessions.get(id);
            clear(id, session);
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.closeInventory();
        }
    }
}
