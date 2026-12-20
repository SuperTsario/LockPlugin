package ru.stfg.lockplugin.command;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.Openable;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.stfg.lockplugin.LockPlugin;
import ru.stfg.lockplugin.gameplay.*;
import ru.stfg.lockplugin.item.ItemFactory;
import ru.stfg.lockplugin.model.LockRecord;
import ru.stfg.lockplugin.storage.AuditLog;

import java.util.*;

public final class AdminCommand implements CommandExecutor, TabCompleter {
    private static final List<String> SUBCOMMANDS = List.of("give", "open", "key", "lock", "unlock", "block", "logs");
    private final LockPlugin plugin;
    private final LockService locks;
    private final ItemFactory items;
    private final AuditLog audit;

    public AdminCommand(LockPlugin plugin, LockService locks, ItemFactory items, AuditLog audit) {
        this.plugin = plugin; this.locks = locks; this.items = items; this.audit = audit;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("lockplugin.admin")) return true;
        if (args.length == 0) { help(sender); return true; }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("logs")) {
            if (args.length != 2) { send(sender, "/lockplugin logs <1–1000>", false); return true; }
            try {
                int count = Integer.parseInt(args[1]);
                if (count < 1 || count > 1000) throw new NumberFormatException();
                List<String> lines = audit.tail(count);
                send(sender, "Последние строки журнала: " + lines.size(), true);
                for (String line : lines) sender.sendMessage(ItemFactory.text(line, NamedTextColor.GRAY));
                audit.log("ADMIN_LOGS", sender.getName(), "count=" + count);
            } catch (NumberFormatException ex) { send(sender, "Укажите число от 1 до 1000", false); }
            return true;
        }
        if (!(sender instanceof Player player)) { send(sender, "Эта команда доступна только игроку", false); return true; }

        if (sub.equals("give") && args.length == 2) {
            ItemStack item = switch (args[1].toLowerCase(Locale.ROOT)) {
                case "masterkey" -> items.master();
                case "lock" -> items.lock();
                case "key" -> items.blank();
                default -> null;
            };
            if (item == null) { help(sender); return true; }
            RecipeListener.give(player, item);
            audit.log("ADMIN_GIVE", player.getName(), "item=" + args[1]);
            send(sender, "Предмет выдан", true); return true;
        }

        if ((sub.equals("key") || sub.equals("lock")) ? args.length != 2 : args.length != 1) {
            help(sender); return true;
        }
        if (!SUBCOMMANDS.contains(sub) || sub.equals("give")) { help(sender); return true; }
        Block block = player.getTargetBlockExact(Math.max(1, Math.min(32, plugin.getConfig().getInt("admin-reach", 6))));
        if (block == null) { send(sender, "Наведите прицел на блок", false); return true; }
        LockRecord lock = locks.at(block);

        if (sub.equals("open")) {
            if (BlockGroups.kind(block) == null) { send(sender, "Неподдерживаемый блок", false); return true; }
            if (block.getBlockData() instanceof Openable) BlockGroups.setOpen(block, true);
            else if (block.getState(false) instanceof Container container) player.openInventory(container.getInventory());
            else { send(sender, "Этот блок нельзя открыть", false); return true; }
            if (lock != null) locks.log("ADMIN_OPEN", player.getName(), lock, "physical=true");
            else audit.log("ADMIN_OPEN", player.getName(), "block=" + block.getLocation());
            send(sender, "Блок открыт (состояние замка не изменено)", true); return true;
        }
        if (sub.equals("lock") && args[1].equalsIgnoreCase("set")) {
            locks.install(player, block, true); return true;
        }
        if (lock == null) { send(sender, plugin.message("missing"), false); return true; }
        boolean ok;
        switch (sub) {
            case "key" -> {
                switch (args[1].toLowerCase(Locale.ROOT)) {
                    case "get" -> {
                        if (lock.binding() == null) { send(sender, plugin.message("unbound"), false); return true; }
                        RecipeListener.give(player, items.key(lock.key(), false));
                        locks.log("ADMIN_KEY_GET", player.getName(), lock, "original issued");
                        send(sender, "Оригинал ключа выдан", true); return true;
                    }
                    case "remove" -> ok = locks.reset(lock, player);
                    default -> { help(sender); return true; }
                }
            }
            case "lock" -> {
                if (!args[1].equalsIgnoreCase("remove")) { help(sender); return true; }
                ok = locks.remove(lock, player.getName(), "ADMIN_LOCK_REMOVE", null);
            }
            case "unlock", "block" -> {
                if (lock.binding() == null) { send(sender, plugin.message("unbound"), false); return true; }
                ok = locks.setLocked(lock, sub.equals("block"), player.getName(), "ADMIN_" + sub.toUpperCase(Locale.ROOT));
            }
            default -> { help(sender); return true; }
        }
        send(sender, ok ? "Операция выполнена" : plugin.message("error"), ok);
        return true;
    }

    private void send(CommandSender sender, String message, boolean ok) {
        sender.sendMessage(ItemFactory.text(message, ok ? NamedTextColor.GREEN : NamedTextColor.RED));
    }

    private void help(CommandSender sender) {
        sender.sendMessage(ItemFactory.text("LockPlugin | STFG Team", NamedTextColor.GOLD));
        for (String line : List.of("give <masterkey|lock|key>", "open", "key <get|remove>", "lock <set|remove>", "unlock", "block", "logs <1–1000>")) {
            sender.sendMessage(ItemFactory.text("/lockplugin " + line, NamedTextColor.GRAY));
        }
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("lockplugin.admin")) return List.of();
        List<String> options = switch (args.length) {
            case 1 -> SUBCOMMANDS;
            case 2 -> switch (args[0].toLowerCase(Locale.ROOT)) {
                case "give" -> List.of("masterkey", "lock", "key");
                case "key" -> List.of("get", "remove");
                case "lock" -> List.of("set", "remove");
                case "logs" -> List.of("10", "25", "100");
                default -> List.of();
            };
            default -> List.of();
        };
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.startsWith(prefix)).toList();
    }
}
