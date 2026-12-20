package ru.stfg.lockplugin.item;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import ru.stfg.lockplugin.model.*;
import ru.stfg.lockplugin.storage.LockStore;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ItemFactory {
    public enum Kind {
        LOCK(Material.PLAYER_HEAD), KEY(Material.TRIAL_KEY), COPY(Material.TRIAL_KEY),
        RING(Material.OMINOUS_TRIAL_KEY), MASTER(Material.TRIAL_KEY);
        final Material material;
        Kind(Material material) { this.material = material; }
    }

    // Public decorative head reference; the actual texture is delivered by Minecraft's skin service.
    private static final String DEFAULT_TEXTURE = "https://textures.minecraft.net/texture/8199b5ee320e7997d91bb5f8665f3d32ae4920e03c6b3d9b7eeca697119997";
    private final NamespacedKey kindTag, refTag, nameTag, ringTag;
    private final LockStore store;
    private final JavaPlugin plugin;
    private final ItemStack lockTemplate;

    public ItemFactory(JavaPlugin plugin, LockStore store) {
        this.plugin = plugin;
        this.store = store;
        kindTag = new NamespacedKey(plugin, "kind");
        refTag = new NamespacedKey(plugin, "binding");
        nameTag = new NamespacedKey(plugin, "key_name");
        ringTag = new NamespacedKey(plugin, "ring");
        lockTemplate = basic(Kind.LOCK);
        SkullMeta meta = (SkullMeta) lockTemplate.getItemMeta();
        String url = plugin.getConfig().getString("lock-head-texture", "");
        if (url == null || !url.matches("https?://textures\\.minecraft\\.net/texture/[0-9a-fA-F]{32,64}")) url = DEFAULT_TEXTURE;
        PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)));
        String value = Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"}}}").getBytes(StandardCharsets.UTF_8));
        profile.setProperty(new ProfileProperty("textures", value));
        meta.setPlayerProfile(profile);
        lockTemplate.setItemMeta(meta);
    }

    public static Component text(String value, NamedTextColor color) {
        return Component.text(value, color).decoration(TextDecoration.ITALIC, false);
    }

    public Kind kind(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        String tag = item.getItemMeta().getPersistentDataContainer().get(kindTag, PersistentDataType.STRING);
        if (tag == null) return null;
        try {
            Kind kind = Kind.valueOf(tag);
            return item.getType() == kind.material ? kind : null;
        } catch (IllegalArgumentException ex) { return null; }
    }

    public ItemStack lock() { return lockTemplate.clone(); }
    public ItemStack blank() { return basic(Kind.KEY); }
    public ItemStack master() { return basic(Kind.MASTER); }

    private ItemStack basic(Kind kind) {
        ItemStack result = new ItemStack(kind.material);
        ItemMeta meta = result.getItemMeta();
        meta.getPersistentDataContainer().set(kindTag, PersistentDataType.STRING, kind.name());
        meta.displayName(text(switch (kind) {
            case LOCK -> "Замок";
            case KEY, COPY -> "Ключ";
            case RING -> "Связка ключей";
            case MASTER -> "Мастер ключ";
        }, kind == Kind.MASTER ? NamedTextColor.DARK_PURPLE : NamedTextColor.WHITE));
        // Non-stackable keys make each crafting/anvil transaction unambiguous.
        if (kind != Kind.LOCK) meta.setMaxStackSize(1);
        if (kind == Kind.MASTER) meta.setEnchantmentGlintOverride(true);
        result.setItemMeta(meta);
        return result;
    }

    public ItemStack key(KeyRef ref, boolean copy) {
        ItemStack item = basic(copy ? Kind.COPY : Kind.KEY);
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(refTag, PersistentDataType.STRING, ref.binding().toString());
        data.set(nameTag, PersistentDataType.STRING, ref.name());
        item.setItemMeta(meta);
        return refresh(item);
    }

    public KeyRef ref(ItemStack item) {
        Kind kind = kind(item);
        if (kind != Kind.KEY && kind != Kind.COPY) return null;
        PersistentDataContainer data = item.getItemMeta().getPersistentDataContainer();
        String id = data.get(refTag, PersistentDataType.STRING);
        String name = data.get(nameTag, PersistentDataType.STRING);
        if (id == null || name == null) return null;
        try { return new KeyRef(UUID.fromString(id), name); }
        catch (IllegalArgumentException ex) { return null; }
    }

    public boolean reusable(ItemStack item) {
        if (kind(item) != Kind.KEY) return false;
        KeyRef ref = ref(item);
        return ref == null || !store.active(ref.binding());
    }

    public boolean liveOriginal(ItemStack item) {
        KeyRef ref = ref(item);
        return kind(item) == Kind.KEY && ref != null && store.active(ref.binding());
    }

    public ItemStack ring(List<KeyRef> keys) {
        List<KeyRef> checked = KeyRing.combine(List.of(), keys);
        ItemStack item = basic(Kind.RING);
        ItemMeta meta = item.getItemMeta();
        String encoded = String.join("\n", checked.stream().map(key -> key.binding() + ":" +
                Base64.getEncoder().encodeToString(key.name().getBytes(StandardCharsets.UTF_8))).toList());
        meta.getPersistentDataContainer().set(ringTag, PersistentDataType.STRING, encoded);
        item.setItemMeta(meta);
        return refresh(item);
    }

    public List<KeyRef> ringKeys(ItemStack item) {
        if (kind(item) != Kind.RING) return List.of();
        String encoded = item.getItemMeta().getPersistentDataContainer().get(ringTag, PersistentDataType.STRING);
        if (encoded == null || encoded.length() > 8192) return List.of();
        try {
            List<KeyRef> refs = new ArrayList<>();
            for (String line : encoded.split("\n")) {
                String[] parts = line.split(":", 2);
                refs.add(new KeyRef(UUID.fromString(parts[0]),
                        new String(Base64.getDecoder().decode(parts[1]), StandardCharsets.UTF_8)));
            }
            return KeyRing.combine(List.of(), refs);
        } catch (RuntimeException ex) { return List.of(); }
    }

    public boolean opens(ItemStack item, LockRecord lock) {
        Kind kind = kind(item);
        if (kind == null || lock.binding() == null) return false;
        return switch (kind) {
            case MASTER -> true;
            case KEY, COPY -> lock.accepts(ref(item));
            case RING -> ringKeys(item).stream().anyMatch(lock::accepts);
            case LOCK -> false;
        };
    }

    public static String keyName(String name) { return "Ключ \"" + name + "\""; }

    /** Refreshes presentation without changing item identity or its binding. */
    public ItemStack refresh(ItemStack item) {
        Kind kind = kind(item);
        if (kind == null || kind == Kind.LOCK || kind == Kind.MASTER) return item;
        ItemMeta meta = item.getItemMeta();
        if (kind == Kind.RING) {
            List<KeyRef> keys = ringKeys(item);
            List<Component> lore = new ArrayList<>();
            for (KeyRef key : keys) lore.add(text(keyName(key.name()),
                    store.active(key.binding()) ? NamedTextColor.GRAY : NamedTextColor.RED));
            lore.add(text(keys.size() + "/9", NamedTextColor.DARK_GRAY));
            meta.lore(lore);
        } else {
            KeyRef key = ref(item);
            if (key == null) return item;
            boolean stale = !store.active(key.binding());
            meta.displayName(text(keyName(key.name()), stale ? NamedTextColor.RED : NamedTextColor.WHITE));
            List<Component> lore = new ArrayList<>();
            if (kind == Kind.COPY) lore.add(text(pluginMessage("copy", "Копия"), NamedTextColor.GRAY));
            if (stale) lore.add(text(pluginMessage("stale", "Ключ устарел"), NamedTextColor.GRAY));
            meta.lore(lore.isEmpty() ? null : lore);
        }
        if (meta.equals(item.getItemMeta())) return item;
        ItemStack updated = item.clone();
        updated.setItemMeta(meta);
        return updated;
    }

    private String pluginMessage(String key, String fallback) {
        return plugin instanceof ru.stfg.lockplugin.LockPlugin lp ? lp.message(key) : fallback;
    }
}
