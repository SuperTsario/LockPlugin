package ru.stfg.lockplugin.gameplay;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.*;
import ru.stfg.lockplugin.storage.*;

import java.util.*;

public final class RecipeListener implements Listener {
    private final LockPlugin plugin;
    private final ItemFactory items;
    private final LockStore store;
    private final BindingMenu menu;
    private final AuditLog audit;
    private final Set<NamespacedKey> registered = new HashSet<>();
    private final Set<NamespacedKey> dynamic = new HashSet<>();

    public RecipeListener(LockPlugin plugin, ItemFactory items, LockStore store, BindingMenu menu, AuditLog audit) {
        this.plugin = plugin; this.items = items; this.store = store; this.menu = menu; this.audit = audit;
    }

    public void register() {
        ShapedRecipe lock = new ShapedRecipe(id("lock"), items.lock());
        lock.shape("CTC", "   ", "CLC");
        lock.setIngredient('C', Material.COPPER_INGOT);
        lock.setIngredient('T', Material.TRIPWIRE_HOOK);
        lock.setIngredient('L', Material.LEVER);
        add(lock);
        ShapedRecipe key = new ShapedRecipe(id("key"), items.blank());
        key.shape("CCC", " B ", " B ");
        key.setIngredient('C', Material.COPPER_INGOT);
        key.setIngredient('B', Material.COPPER_BARS);
        add(key);

        KeyRef dummy = new KeyRef(new UUID(0, 1), "Пример");
        ItemStack exampleCopy = items.key(dummy, true);
        ItemStack exampleRing = items.ring(List.of(dummy, new KeyRef(new UUID(0, 2), "Пример 2")));
        RecipeChoice copyChoice = RecipeChoice.predicateChoice(s -> items.kind(s) == ItemFactory.Kind.COPY, exampleCopy);
        RecipeChoice ringChoice = RecipeChoice.predicateChoice(s -> items.kind(s) == ItemFactory.Kind.RING, exampleRing);

        for (int n = 2; n <= 9; n++) {
            ShapelessRecipe recipe = new ShapelessRecipe(id("ring_" + n), exampleRing);
            for (int i = 0; i < n; i++) recipe.addIngredient(copyChoice);
            addDynamic(recipe);
        }
        for (int n = 1; n <= 7; n++) {
            ShapelessRecipe recipe = new ShapelessRecipe(id("ring_add_" + n), exampleRing);
            recipe.addIngredient(ringChoice);
            for (int i = 0; i < n; i++) recipe.addIngredient(copyChoice);
            addDynamic(recipe);
        }
        ShapelessRecipe split = new ShapelessRecipe(id("ring_split"), splitIcon());
        split.addIngredient(ringChoice); addDynamic(split);

        // PredicateChoice matches the plugin marker, not display names or vanilla trial keys.
        RecipeChoice keySmelt = RecipeChoice.predicateChoice(this::smeltableKey, items.blank());
        RecipeChoice ringSmelt = RecipeChoice.predicateChoice(s -> items.kind(s) == ItemFactory.Kind.RING, exampleRing);
        add(new FurnaceRecipe(id("smelt_key"), new ItemStack(Material.COPPER_NUGGET), keySmelt, 0f, 200));
        add(new BlastingRecipe(id("blast_key"), new ItemStack(Material.COPPER_NUGGET), keySmelt, 0f, 100));
        add(new FurnaceRecipe(id("smelt_ring"), new ItemStack(Material.COPPER_INGOT), ringSmelt, 0f, 200));
        add(new BlastingRecipe(id("blast_ring"), new ItemStack(Material.COPPER_INGOT), ringSmelt, 0f, 100));
    }

    public void unregister() { for (NamespacedKey key : registered) Bukkit.removeRecipe(key); }
    private NamespacedKey id(String name) { return new NamespacedKey(plugin, name); }
    private void add(Recipe recipe) {
        NamespacedKey key = ((Keyed) recipe).getKey();
        if (!Bukkit.addRecipe(recipe)) throw new IllegalStateException("Failed to register " + key);
        registered.add(key);
    }
    private void addDynamic(ShapelessRecipe recipe) { add(recipe); dynamic.add(recipe.getKey()); }
    private boolean dynamic(Recipe recipe) { return recipe instanceof Keyed keyed && dynamic.contains(keyed.getKey()); }
    private boolean ours(Recipe recipe) { return recipe instanceof Keyed keyed && registered.contains(keyed.getKey()); }

    private boolean smeltableKey(ItemStack item) {
        return items.kind(item) == ItemFactory.Kind.KEY || items.kind(item) == ItemFactory.Kind.COPY;
    }

    private ItemStack splitIcon() {
        ItemStack paper = new ItemStack(Material.PAPER);
        ItemMeta meta = paper.getItemMeta();
        meta.displayName(ItemFactory.text("Разобрать связку", NamedTextColor.WHITE));
        meta.lore(List.of(ItemFactory.text("Нажмите, чтобы вернуть все копии", NamedTextColor.GRAY)));
        paper.setItemMeta(meta);
        return paper;
    }

    private record RingOperation(ItemStack result, List<KeyRef> split) {}

    private RingOperation ringOperation(CraftingInventory inventory) {
        ItemStack[] matrix = inventory.getMatrix();
        if (matrix.length != 9) return null; // Only the crafting table, not the player's 2x2 grid.
        List<KeyRef> existing = null;
        List<KeyRef> additions = new ArrayList<>();
        for (ItemStack stack : matrix) {
            if (stack == null || stack.getType().isAir()) continue;
            if (stack.getAmount() != 1) return null;
            if (items.kind(stack) == ItemFactory.Kind.COPY) {
                KeyRef ref = items.ref(stack);
                if (ref == null || !store.active(ref.binding())) return null;
                additions.add(ref);
            } else if (items.kind(stack) == ItemFactory.Kind.RING && existing == null) {
                existing = items.ringKeys(stack);
                if (existing.isEmpty()) return null;
            } else return null;
        }
        if (existing != null && additions.isEmpty()) return new RingOperation(splitIcon(), existing);
        try {
            return new RingOperation(items.ring(KeyRing.combine(existing == null ? List.of() : existing, additions)), List.of());
        } catch (IllegalArgumentException e) { return null; }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void prepare(PrepareItemCraftEvent event) {
        CraftingInventory inv = event.getInventory();
        if (dynamic(event.getRecipe())) {
            RingOperation op = ringOperation(inv);
            inv.setResult(op == null ? null : op.result());
        } else if (Arrays.stream(inv.getMatrix()).anyMatch(stack -> items.kind(stack) != null)) {
            // No vanilla recipe may transform plugin items into something else.
            inv.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void craft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!dynamic(event.getRecipe())) {
            if (Arrays.stream(event.getInventory().getMatrix()).anyMatch(stack -> items.kind(stack) != null)) event.setCancelled(true);
            else if (ours(event.getRecipe())) audit.log("CRAFT", player.getName(), ((Keyed) event.getRecipe()).getKey().toString());
            return;
        }
        event.setCancelled(true);
        RingOperation operation = ringOperation(event.getInventory());
        if (operation == null || !supportedClick(event)) return;
        boolean split = !operation.split().isEmpty();
        if (!split && !event.isShiftClick() && !empty(event.getCursor())) return;
        if (split && !empty(event.getCursor())) return;

        // All input stacks are individually non-stackable. One click = one transaction.
        ItemStack[] matrix = event.getInventory().getMatrix();
        Arrays.fill(matrix, null);
        event.getInventory().setMatrix(matrix);
        event.getInventory().setResult(null);
        if (split) {
            for (KeyRef key : operation.split()) give(player, items.key(key, true));
            audit.log("RING_SPLIT", player.getName(), "bindings=" + operation.split());
        } else {
            output(player, event, operation.result());
            audit.log("RING_CRAFT", player.getName(), "bindings=" + items.ringKeys(operation.result()));
        }
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void crafter(CrafterCraftEvent event) {
        if (dynamic(event.getRecipe())) {
            event.setCancelled(true); // Dynamic outputs require a player transaction, never a static preview.
        } else if (ours(event.getRecipe())) {
            audit.log("AUTO_CRAFT", "crafter", event.getBlock().getLocation() + " recipe=" + ((Keyed) event.getRecipe()).getKey());
        }
    }

    private boolean canCopy(ItemStack original, ItemStack copper) {
        return items.liveOriginal(original) && original.getAmount() == 1 && copper != null
                && copper.getType() == Material.COPPER_INGOT && items.kind(copper) == null && copper.getAmount() >= 1;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void prepareAnvil(PrepareAnvilEvent event) {
        if (menu.active(event.getView())) return;
        AnvilInventory inv = event.getInventory();
        ItemStack original = inv.getItem(0), copper = inv.getItem(1);
        if (items.kind(original) == null && items.kind(copper) == null) return;
        if (!canCopy(original, copper)) { event.setResult(null); return; }
        event.getView().setRepairCost(0);
        event.getView().setRepairItemCountCost(1);
        event.setResult(items.key(items.ref(original), true));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void anvilClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory() instanceof AnvilInventory inv)
                || menu.active(event.getView()) || event.getRawSlot() != 2
                || !(event.getWhoClicked() instanceof Player player)) return;
        ItemStack original = inv.getItem(0), copper = inv.getItem(1);
        if (items.kind(original) == null && items.kind(copper) == null) return;
        event.setCancelled(true);
        if (!canCopy(original, copper) || !supportedClick(event)
                || (!event.isShiftClick() && !empty(event.getCursor()))) return;
        KeyRef key = items.ref(original);
        ItemStack next = copper.clone();
        next.setAmount(copper.getAmount() - 1);
        inv.setItem(1, next.getAmount() == 0 ? null : next);
        inv.setItem(2, next.getAmount() > 0 ? items.key(key, true) : null);
        output(player, event, items.key(key, true));
        audit.log("KEY_COPY", player.getName(), "binding=" + key.binding() + " name=" + key.name());
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void cook(BlockCookEvent event) {
        if (!ours(event.getRecipe())) {
            if (items.kind(event.getSource()) != null) event.setCancelled(true);
            return;
        }
        if (!smeltableKey(event.getSource()) && items.kind(event.getSource()) != ItemFactory.Kind.RING) {
            event.setCancelled(true); return;
        }
        audit.log("SMELT", "furnace", "location=" + event.getBlock().getLocation() + " kind=" + items.kind(event.getSource())
                + " key=" + items.ref(event.getSource()) + " ring=" + items.ringKeys(event.getSource()));
    }

    private static boolean supportedClick(InventoryClickEvent event) {
        return switch (event.getClick()) {
            case LEFT, RIGHT, SHIFT_LEFT, SHIFT_RIGHT -> true;
            default -> false;
        };
    }
    private static boolean empty(ItemStack item) { return item == null || item.getType().isAir(); }
    private static void output(Player player, InventoryClickEvent event, ItemStack item) {
        if (event.isShiftClick()) give(player, item);
        else player.setItemOnCursor(item);
    }
    public static void give(Player player, ItemStack item) {
        for (ItemStack leftover : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }
}
