package gofd.gFMenu.commands;

import gofd.gFMenu.GFMenu;
import gofd.gFMenu.menu.LayoutMenuItem;
import gofd.gFMenu.menu.MenuSearch;
import gofd.gFMenu.menu.MenuManager;
import gofd.gFMenu.menu.editor.MenuEditor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MenuCommand implements CommandExecutor, TabCompleter {

    private static final int MAX_SEARCH_RESULTS = 20;

    private final GFMenu plugin;
    private final MenuManager menuManager;
    private final MenuEditor menuEditor;

    public MenuCommand(GFMenu plugin, MenuManager menuManager, MenuEditor menuEditor) {
        this.plugin = plugin;
        this.menuManager = menuManager;
        this.menuEditor = menuEditor;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> reload(sender);
            case "open" -> open(sender, args);
            case "close" -> close(sender);
            case "list" -> list(sender);
            case "info" -> info(sender, args);
            case "debug" -> debug(sender);
            case "config" -> config(sender, args);
            case "lang" -> language(sender, args);
            case "checkin" -> checkin(sender, args);
            case "update" -> update(sender, args);
            case "backup" -> backup(sender, args);
            case "validate" -> validate(sender, args);
            case "search" -> search(sender, args);
            case "stats" -> stats(sender);
            case "edit" -> edit(sender, args);
            default -> {
                if (sender instanceof Player player) {
                    menuManager.openMenu(player, join(args, 0));
                } else {
                    sendKey(sender, "player_only_open");
                }
            }
        }
        return true;
    }

    private void reload(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (menuManager.isReloadInFlight()) {
            sendKey(sender, "reload_busy");
            return;
        }
        boolean scheduled = plugin.reloadPlugin(() -> sendKey(sender, "reload_success"));
        sendKey(sender, scheduled ? "reload_started" : "reload_failed");
    }

    private void open(CommandSender sender, String[] args) {
        if (!sender.hasPermission("gfmenu.open")) {
            sendKey(sender, "command.open_no_permission");
            return;
        }
        if (args.length < 2) {
            sendKey(sender, "command.open_usage");
            return;
        }
        ResolvedMenuArgument resolved = resolveMenuArgument(args, 1);
        if (resolved == null) {
            sendKey(sender, "menu_not_found");
            return;
        }
        Player target;
        if (resolved.endIndex() < args.length) {
            if (!sender.hasPermission("gfmenu.admin")) {
                sendKey(sender, "command.admin_no_permission");
                return;
            }
            if (args.length - resolved.endIndex() != 1) {
                sendKey(sender, "command.open_usage");
                return;
            }
            target = plugin.getServer().getPlayerExact(args[resolved.endIndex()]);
            if (target == null) {
                sendKey(sender, "command.player_not_found", args[resolved.endIndex()]);
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sendKey(sender, "command.open_target_required");
            return;
        }
        menuManager.openMenu(target, resolved.menuName());
    }

    private void close(CommandSender sender) {
        if (sender instanceof Player player) {
            player.closeInventory();
        } else {
            sendKey(sender, "player_only");
        }
    }

    private void checkin(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sendKey(sender, "player_only");
            return;
        }
        if (!player.hasPermission("gfmenu.checkin")) {
            sendKey(sender, "command.checkin_no_permission");
            return;
        }
        if (args.length == 1 || (args.length == 2 && args[1].equalsIgnoreCase("claim"))) {
            plugin.getCheckinManager().checkIn(player);
            return;
        }
        if (args.length == 2 && args[1].equalsIgnoreCase("status")) {
            var manager = plugin.getCheckinManager();
            var playerId = player.getUniqueId();
            sendKey(sender, "command.checkin_status_header");
            sendKey(sender, manager.canCheckIn(playerId)
                    ? "command.checkin_status_available" : "command.checkin_status_claimed");
            var lastCheckin = manager.getLastCheckin(playerId);
            sendKey(sender, "command.checkin_status_stats", manager.getStreak(playerId),
                    manager.getTotal(playerId), lastCheckin == null ? "-" : lastCheckin);
            return;
        }
        sendKey(sender, "command.checkin_usage");
    }

    private void update(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length != 1) {
            sendKey(sender, "command.update_usage");
            return;
        }
        plugin.checkForUpdates(sender);
    }

    private void backup(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length != 1) {
            sendKey(sender, "command.backup_usage");
            return;
        }
        boolean scheduled = menuManager.createMenuBackup((file, error) -> {
            if (error != null) {
                sendKey(sender, "command.backup_failed", error.getMessage());
            } else {
                sendKey(sender, "command.backup_complete", file.getName());
            }
        });
        sendKey(sender, scheduled ? "command.backup_started" : "command.backup_busy");
    }

    private void validate(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length > 2) {
            sendKey(sender, "command.validate_usage");
            return;
        }
        List<String> menuNames;
        if (args.length == 2) {
            if (menuManager.getMenu(args[1]) == null) {
                sendKey(sender, "menu_not_found");
                return;
            }
            menuNames = List.of(menuManager.getMenu(args[1]).getName());
        } else {
            menuNames = new ArrayList<>(menuManager.getAllMenuData().keySet());
        }
        if (menuNames.isEmpty()) {
            sendKey(sender, "command.no_menus");
            return;
        }
        for (String menuName : menuNames) {
            List<String> issues = menuManager.validateMenu(menuName);
            if (issues.isEmpty()) {
                sendKey(sender, "command.validate_ok", menuName);
                continue;
            }
            sendKey(sender, "command.validate_header", menuName, issues.size());
            for (String issue : issues) {
                sendKey(sender, "command.validate_issue", issue);
            }
        }
    }

    private void info(CommandSender sender, String[] args) {
        if (!sender.hasPermission("gfmenu.info") && !sender.hasPermission("gfmenu.admin")) {
            sendKey(sender, "command.admin_no_permission");
            return;
        }
        if (args.length < 2) {
            sendKey(sender, "command.info_usage");
            return;
        }
        ResolvedMenuArgument resolved = resolveMenuArgument(args, 1);
        if (resolved == null || resolved.endIndex() != args.length) {
            sendKey(sender, "menu_not_found");
            return;
        }
        var menu = menuManager.getMenu(resolved.menuName());
        sendKey(sender, "command.info_header", menu.getName());
        sendKey(sender, "command.info_details", menuManager.getMenuFormat(menu.getName()),
                menu.getInventorySize(), menu.getItemCount(), menu.getPermission() == null ? "none" : menu.getPermission());
        sendKey(sender, "command.info_commands", menu.getCommands().isEmpty() ? "none" : String.join(", ", menu.getCommands()));
    }

    private void list(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (menuManager.getAllMenuData().isEmpty()) {
            sendKey(sender, "command.no_menus");
            return;
        }
        sendKey(sender, "command.loaded_menus", menuManager.getLoadedMenuCount(),
                String.join("&7, &f", menuManager.getAllMenuData().keySet()));
    }

    private void search(CommandSender sender, String[] args) {
        if (!sender.hasPermission("gfmenu.info") && !sender.hasPermission("gfmenu.admin")) {
            sendKey(sender, "command.admin_no_permission");
            return;
        }
        if (args.length < 2) {
            sendKey(sender, "command.search_usage");
            return;
        }
        String keyword = join(args, 1);
        List<MenuSearch.Match> matches = MenuSearch.search(menuManager.getAllMenuData(), keyword);
        if (matches.isEmpty()) {
            sendKey(sender, "command.search_none", keyword);
            return;
        }
        sendKey(sender, "command.search_header", keyword, matches.size());
        int limit = Math.min(matches.size(), MAX_SEARCH_RESULTS);
        for (int index = 0; index < limit; index++) {
            MenuSearch.Match match = matches.get(index);
            sendKey(sender, "command.search_result", match.menuName(), match.slot(),
                    MenuSearch.displayName(match.item()));
        }
        if (matches.size() > limit) {
            sendKey(sender, "command.search_more", matches.size() - limit);
        }
    }

    private void stats(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        var menus = menuManager.getAllMenuData();
        int items = 0;
        int slots = 0;
        int actions = 0;
        for (var menu : menus.values()) {
            items += menu.getItemCount();
            for (LayoutMenuItem item : menu.getItems().values()) {
                slots += menu.getPositionsForIcon(item.getIconChar()).size();
                for (List<String> group : item.getActions().values()) {
                    actions += group.size();
                }
            }
        }
        sendKey(sender, "command.stats_header");
        sendKey(sender, "command.stats_menus", menus.size());
        sendKey(sender, "command.stats_items", items);
        sendKey(sender, "command.stats_slots", slots);
        sendKey(sender, "command.stats_actions", actions);
    }

    private void debug(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        sendKey(sender, "command.debug_menus", menuManager.getLoadedMenuCount());
        sendKey(sender, "command.debug_commands", menuManager.getCommandRegistry().getRegisteredCommandCount());
    }

    private void config(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            sendKey(sender, "command.config_usage");
            return;
        }
        if (args[1].equalsIgnoreCase("status")) {
            send(sender, menuManager.getGlobalConfigStatus());
        } else if (args[1].equalsIgnoreCase("reload")) {
            if (menuManager.isReloadInFlight()) {
                sendKey(sender, "command.config_reload_busy");
                return;
            }
            boolean scheduled = plugin.reloadPlugin(() -> sendKey(sender, "command.config_reloaded"));
            sendKey(sender, scheduled ? "command.config_reload_started" : "command.config_reload_failed");
        } else {
            sendKey(sender, "command.config_usage");
        }
    }

    private void language(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length == 1) {
            sendKey(sender, "command.lang_current", plugin.getLanguageManager().getCurrentLanguage());
            sendKey(sender, "command.lang_usage");
            return;
        }
        if (args.length != 2) {
            sendKey(sender, "command.lang_usage");
            return;
        }
        try {
            plugin.getLanguageManager().setLanguage(args[1]);
        } catch (IllegalArgumentException exception) {
            sendKey(sender, "command.lang_supported");
            return;
        }
        sendKey(sender, "command.lang_changed", plugin.getLanguageManager().getCurrentLanguage());
    }

    private void edit(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sendKey(sender, "command.edit_player_only");
            return;
        }
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            sendEditHelp(sender);
            return;
        }

        ResolvedMenuArgument resolvedMenu = resolveMenuArgument(args, 1);
        if (resolvedMenu == null) {
            sendResult(sender, menuEditor.openEditor(player, join(args, 1)));
            return;
        }

        String menuName = resolvedMenu.menuName();
        String[] editArgs = normalizeEditArguments(args, resolvedMenu);
        if (editArgs.length == 2) {
            sendResult(sender, menuEditor.openEditor(player, menuName));
            return;
        }

        String field = editArgs[2].toLowerCase(Locale.ROOT);
        switch (field) {
            case "title" -> sendResult(sender, menuEditor.setTitle(menuName, join(editArgs, 3)));
            case "permission" -> sendResult(sender, menuEditor.setPermission(menuName, join(editArgs, 3)));
            case "size" -> sendResult(sender, setSize(menuName, editArgs));
            case "item" -> sendResult(sender, setItem(menuName, editArgs));
            case "remove" -> sendResult(sender, removeItem(menuName, editArgs));
            case "lore" -> sendResult(sender, editLore(menuName, editArgs));
            case "action" -> sendResult(sender, editAction(menuName, editArgs));
            default -> sendEditHelp(sender);
        }
    }

    private MenuEditor.EditResult setSize(String menuName, String[] args) {
        if (args.length != 4) {
            return failure("command.usage_size");
        }
        try {
            return menuEditor.setSize(menuName, Integer.parseInt(args[3]));
        } catch (NumberFormatException exception) {
            return failure("command.error_size_number");
        }
    }

    private MenuEditor.EditResult setItem(String menuName, String[] args) {
        if (args.length < 5) {
            return failure("command.usage_item");
        }
        try {
            int slot = Integer.parseInt(args[3]);
            int amount = 1;
            int nameStart = 5;
            if (args.length > 5 && isInteger(args[5])) {
                amount = Integer.parseInt(args[5]);
                nameStart = 6;
            }
            return menuEditor.setItem(menuName, slot, args[4], amount, join(args, nameStart));
        } catch (NumberFormatException exception) {
            return failure("command.error_slot_amount_number");
        }
    }

    private MenuEditor.EditResult removeItem(String menuName, String[] args) {
        if (args.length != 4) {
            return failure("command.usage_remove");
        }
        try {
            return menuEditor.removeItem(menuName, Integer.parseInt(args[3]));
        } catch (NumberFormatException exception) {
            return failure("command.error_slot_number");
        }
    }

    private MenuEditor.EditResult editLore(String menuName, String[] args) {
        if (args.length < 5) {
            return failure("command.usage_lore");
        }
        try {
            return menuEditor.editLore(menuName, Integer.parseInt(args[3]), args[4], join(args, 5));
        } catch (NumberFormatException exception) {
            return failure("command.error_slot_number");
        }
    }

    private MenuEditor.EditResult editAction(String menuName, String[] args) {
        if (args.length < 6) {
            return failure("command.usage_action");
        }
        try {
            return menuEditor.editAction(menuName, Integer.parseInt(args[3]), args[4], args[5], join(args, 6));
        } catch (NumberFormatException exception) {
            return failure("command.error_slot_number");
        }
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission("gfmenu.admin")) {
            return true;
        }
        sendKey(sender, "command.admin_no_permission");
        return false;
    }

    private void sendHelp(CommandSender sender) {
        sendKey(sender, "command.help_title");
        sendKey(sender, "command.help_open");
        sendKey(sender, "command.help_other");
        sendKey(sender, "command.help_edit");
        sendKey(sender, "command.help_info");
        sendKey(sender, "command.help_language");
        sendKey(sender, "command.help_checkin");
        sendKey(sender, "command.help_update");
        sendKey(sender, "command.help_backup");
        sendKey(sender, "command.help_validate");
        sendKey(sender, "command.help_search");
        sendKey(sender, "command.help_stats");
    }

    private void sendEditHelp(CommandSender sender) {
        sendKey(sender, "command.edit_help_title");
        sendKey(sender, "command.edit_help_open");
        sendKey(sender, "command.edit_help_settings");
        sendKey(sender, "command.edit_help_item");
        sendKey(sender, "command.edit_help_lore");
        sendKey(sender, "command.edit_help_action");
    }

    private void sendResult(CommandSender sender, MenuEditor.EditResult result) {
        send(sender, result.message());
    }

    private void send(CommandSender sender, String message) {
        sender.sendMessage(LayoutMenuItem.colorize(message));
    }

    private void sendKey(CommandSender sender, String key, Object... arguments) {
        sender.sendMessage(plugin.getLanguageManager().getMessage(key, arguments));
    }

    private MenuEditor.EditResult failure(String key, Object... arguments) {
        return new MenuEditor.EditResult(false, plugin.getLanguageManager().getMessage(key, arguments));
    }

    private static boolean isInteger(String value) {
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static String join(String[] values, int start) {
        return join(values, start, values.length);
    }

    private static String join(String[] values, int start, int end) {
        if (start >= end) {
            return "";
        }
        return String.join(" ", java.util.Arrays.copyOfRange(values, start, end));
    }

    private ResolvedMenuArgument resolveMenuArgument(String[] args, int start) {
        for (int end = args.length; end > start; end--) {
            String candidate = join(args, start, end);
            var menu = menuManager.getMenu(candidate);
            if (menu != null) {
                return new ResolvedMenuArgument(menu.getName(), end);
            }
        }
        return null;
    }

    private static String[] normalizeEditArguments(String[] args, ResolvedMenuArgument menu) {
        int trailingArgumentCount = args.length - menu.endIndex();
        String[] normalized = new String[2 + trailingArgumentCount];
        normalized[0] = args[0];
        normalized[1] = menu.menuName();
        System.arraycopy(args, menu.endIndex(), normalized, 2, trailingArgumentCount);
        return normalized;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(args[0], List.of("open", "close", "info", "list", "reload", "debug",
                    "config", "lang", "checkin", "update", "backup", "validate", "search", "stats", "edit"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("checkin")) {
            return filter(args[1], List.of("claim", "status"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("lang")) {
            return filter(args[1], List.of("zh_CN", "en_US"));
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("open")
                || args[0].equalsIgnoreCase("edit") || args[0].equalsIgnoreCase("info")
                || args[0].equalsIgnoreCase("validate"))) {
            return filter(args[1], new ArrayList<>(menuManager.getAllMenuData().keySet()));
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("open")) {
            return filter(args[2], plugin.getServer().getOnlinePlayers().stream()
                    .map(Player::getName).toList());
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("edit")) {
            return filter(args[2], List.of("title", "permission", "size", "item", "remove", "lore", "action"));
        }
        return List.of();
    }

    private static List<String> filter(String input, List<String> values) {
        String lowercase = input.toLowerCase(Locale.ROOT);
        return values.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(lowercase)).toList();
    }

    private record ResolvedMenuArgument(String menuName, int endIndex) {
    }
}
