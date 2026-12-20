package ru.stfg.lockplugin;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import ru.stfg.lockplugin.command.AdminCommand;
import ru.stfg.lockplugin.gameplay.*;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.storage.*;

import java.io.File;
import java.nio.file.Files;
import java.util.Objects;
import java.util.logging.Level;

public final class LockPlugin extends JavaPlugin {
    private LockStore store;
    private AuditLog audit;
    private RecipeListener recipes;
    private BindingMenu menu;
    private YamlConfiguration messages;

    @Override public void onEnable() {
        try {
            saveDefaultConfig();
            File messageFile = new File(getDataFolder(), "messages.yml");
            if (!messageFile.exists()) saveResource("messages.yml", false);
            messages = YamlConfiguration.loadConfiguration(messageFile);
            try (var reader = new java.io.InputStreamReader(
                    Objects.requireNonNull(getResource("messages.yml")), java.nio.charset.StandardCharsets.UTF_8)) {
                messages.setDefaults(YamlConfiguration.loadConfiguration(reader));
            }
            Files.createDirectories(getDataFolder().toPath());
            Class.forName("org.sqlite.JDBC");
            store = new LockStore(getDataFolder().toPath().resolve("locks.db"));
            audit = new AuditLog(getDataFolder().toPath().resolve("logs"), getLogger());
            ItemFactory items = new ItemFactory(this, store);
            LockService service = new LockService(this, store, items, audit);
            menu = new BindingMenu(this, items, service);
            recipes = new RecipeListener(this, items, store, menu, audit);
            RefreshListener refresh = new RefreshListener(items);
            // The binding menu must get its own anvil preview before the general anvil handler.
            var manager = getServer().getPluginManager();
            manager.registerEvents(menu, this);
            manager.registerEvents(recipes, this);
            manager.registerEvents(new ProtectionListener(this, store, items, service, menu), this);
            manager.registerEvents(refresh, this);
            recipes.register();

            AdminCommand admin = new AdminCommand(this, service, items, audit);
            var command = Objects.requireNonNull(getCommand("lockplugin"));
            command.setExecutor(admin);
            command.setTabCompleter(admin);
            int reconcile = Math.max(1, getConfig().getInt("reconcile-period-ticks", 20));
            int update = Math.max(1, getConfig().getInt("refresh-period-ticks", 40));
            Bukkit.getScheduler().runTaskTimer(this, service::reconcile, reconcile, reconcile);
            Bukkit.getScheduler().runTaskTimer(this, service::flushRepairs, 1, 1);
            Bukkit.getScheduler().runTaskTimer(this, refresh::online, update, update);
            getLogger().info("LockPlugin enabled — " + store.all().size() + " installed locks.");
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "Unable to initialize LockPlugin; protection is not active.", ex);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    public String message(String key) { return messages == null ? key : messages.getString(key, key); }

    @Override public void onDisable() {
        Bukkit.getScheduler().cancelTasks(this);
        if (menu != null) menu.closeAll();
        if (recipes != null) recipes.unregister();
        if (audit != null) audit.close();
        if (store != null) {
            try { store.close(); }
            catch (Exception ex) { getLogger().log(Level.SEVERE, "Cannot close database", ex); }
        }
    }
}
