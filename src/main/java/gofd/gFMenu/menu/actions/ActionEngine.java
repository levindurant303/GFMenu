package gofd.gFMenu.menu.actions;

import gofd.gFMenu.GFMenu;
import gofd.gFMenu.checkin.CheckinManager;
import gofd.gFMenu.menu.LayoutMenuItem;
import gofd.gFMenu.menu.MenuManager;
import gofd.gFMenu.menu.actions.actions.BookInputSession;
import gofd.gFMenu.menu.actions.actions.CatcherSession;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.ClickType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Executes menu actions and owns short-lived text-input sessions. */
public final class ActionEngine {

    private final GFMenu plugin;
    private final MenuManager menuManager;
    private final Map<UUID, CatcherSession> activeCatchers = new ConcurrentHashMap<>();
    private final Map<UUID, BookInputSession> activeBookInputs = new ConcurrentHashMap<>();

    public ActionEngine(GFMenu plugin, MenuManager menuManager) {
        this.plugin = plugin;
        this.menuManager = menuManager;
    }

    public boolean hasActiveCatcher(Player player) {
        CatcherSession session = activeCatchers.get(player.getUniqueId());
        return session != null && session.isActive();
    }

    public void startCatcherSession(Player player, String catcherId, List<String> startActions,
                                    List<String> endActions, List<String> cancelActions) {
        cancelCatcherSession(player, false);
        CatcherSession session = new CatcherSession(player, catcherId, startActions, endActions, cancelActions, this);
        activeCatchers.put(player.getUniqueId(), session);
        session.start();
    }

    public void startCatcherSession(Player player, String config) {
        String body = config.substring("catcher:".length()).trim();
        String[] parts = body.split(java.util.regex.Pattern.quote("|"));
        String catcherId = parts.length == 0 || parts[0].isBlank() ? "default" : parts[0].trim();
        List<String> start = new ArrayList<>();
        List<String> end = new ArrayList<>();
        List<String> cancel = new ArrayList<>();
        for (int index = 1; index < parts.length; index++) {
            String part = parts[index].trim();
            if (part.regionMatches(true, 0, "start=", 0, 6)) {
                start.add(part.substring(6).trim());
            } else if (part.regionMatches(true, 0, "end=", 0, 4)) {
                end.add(part.substring(4).trim());
            } else if (part.regionMatches(true, 0, "cancel=", 0, 7)) {
                cancel.add(part.substring(7).trim());
            }
        }
        startCatcherSession(player, catcherId, start, end, cancel);
    }

    public void endCatcherSession(Player player, String input) {
        CatcherSession session = activeCatchers.remove(player.getUniqueId());
        if (session != null) {
            session.handleInput(input);
        }
    }

    public void cancelCatcherSession(Player player) {
        cancelCatcherSession(player, true);
    }

    private void cancelCatcherSession(Player player, boolean notify) {
        CatcherSession session = activeCatchers.remove(player.getUniqueId());
        if (session != null) {
            session.cancel(notify);
        }
    }

    /**
     * Supported form: book:id|prompt=Write a message|end=console: say %book_input%
     * Repeat end= or cancel= to configure multiple actions.
     */
    public void startBookInput(Player player, String config) {
        String body = config.substring("book:".length()).trim();
        String[] parts = body.split(java.util.regex.Pattern.quote("|"));
        String inputId = parts.length == 0 || parts[0].isBlank() ? "book" : parts[0].trim();
        String prompt = plugin.getLanguageManager().getMessage("book_input_default_prompt");
        List<String> endActions = new ArrayList<>();
        List<String> cancelActions = new ArrayList<>();
        for (int index = 1; index < parts.length; index++) {
            String part = parts[index].trim();
            if (part.regionMatches(true, 0, "prompt=", 0, 7)) {
                prompt = part.substring(7).trim();
            } else if (part.regionMatches(true, 0, "end=", 0, 4)) {
                endActions.add(part.substring(4).trim());
            } else if (part.regionMatches(true, 0, "cancel=", 0, 7)) {
                cancelActions.add(part.substring(7).trim());
            }
        }
        cancelBookInput(player, false);
        BookInputSession session = new BookInputSession(player, inputId, prompt, endActions, cancelActions, this);
        activeBookInputs.put(player.getUniqueId(), session);
        session.openBook();
    }

    public boolean hasActiveBookInput(Player player) {
        BookInputSession session = activeBookInputs.get(player.getUniqueId());
        return session != null && session.isActive();
    }

    public void finishBookInput(Player player, List<String> pages) {
        BookInputSession session = activeBookInputs.remove(player.getUniqueId());
        if (session != null) {
            session.handleInput(String.join("\n", pages == null ? List.of() : pages));
        }
    }

    public void cancelBookInput(Player player) {
        cancelBookInput(player, true);
    }

    private void cancelBookInput(Player player, boolean notify) {
        BookInputSession session = activeBookInputs.remove(player.getUniqueId());
        if (session != null) {
            session.cancel(notify);
        }
    }

    public void cancelInputSessions(Player player) {
        cancelCatcherSession(player, false);
        cancelBookInput(player, false);
    }

    public void cleanupTimeoutSessions() {
        activeCatchers.entrySet().removeIf(entry -> {
            CatcherSession session = entry.getValue();
            if (!session.isTimedOut()) {
                return false;
            }
            session.timeout();
            return true;
        });
        activeBookInputs.entrySet().removeIf(entry -> {
            BookInputSession session = entry.getValue();
            if (!session.isTimedOut()) {
                return false;
            }
            session.timeout();
            return true;
        });
    }

    public void executeActions(Player player, List<String> actions) {
        if (actions == null) {
            return;
        }
        for (String action : actions) {
            executeSingleAction(player, action);
        }
    }

    public void executeSingleAction(Player player, String action) {
        if (action == null || action.isBlank()) {
            return;
        }
        String trimmed = normalizeActionAliases(replacePlayerPlaceholders(player, action.trim()));
        String lower = trimmed.toLowerCase(Locale.ROOT);
        String dispatchKey = dispatchPrefix(lower);
        try {
            switch (dispatchKey) {
                case "close" -> player.closeInventory();
                case "command" -> player.performCommand(stripLeadingSlash(trimmed.substring(8).trim()));
                case "console", "op" -> {
                    int prefixLength = "console".length();
                    if (dispatchKey.equals("op")) {
                        prefixLength = 2;
                    }
                    ConsoleCommandSender console = Bukkit.getConsoleSender();
                    Bukkit.dispatchCommand(console, stripLeadingSlash(trimmed.substring(prefixLength + 1).trim()));
                }
                case "tell", "message" -> {
                    int separator = trimmed.indexOf(':');
                    player.sendMessage(LayoutMenuItem.colorize(trimmed.substring(separator + 1).trim()));
                }
                case "broadcast" -> {
                    int separator = trimmed.indexOf(':');
                    Bukkit.broadcastMessage(LayoutMenuItem.colorize(trimmed.substring(separator + 1).trim()));
                }
                case "chat" -> player.chat(trimmed.substring(5).trim());
                case "menu", "open" -> menuManager.openMenu(player, trimmed.substring(5).trim());
                case "sound" -> playSound(player, trimmed.substring(6).trim());
                case "catcher" -> {
                    player.closeInventory();
                    startCatcherSession(player, trimmed);
                }
                case "book" -> {
                    player.closeInventory();
                    startBookInput(player, trimmed);
                }
                case "checkin" -> plugin.getCheckinManager().checkIn(player);
                default -> plugin.getLogger().warning("Unknown menu action: " + action);
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Failed to execute menu action '" + action + "': " + exception.getMessage());
        }
    }

    /**
     * Extracts the action type prefix from a lower-cased action string.
     * Returns the keyword without the colon so callers can use a tight switch,
     * which the JIT can compile into a tableswitch or lookupswitch with
     * O(1)-ish branching instead of a long if-else chain.
     */
    private static String dispatchPrefix(String lower) {
        if (lower.equals("close")) {
            return "close";
        }
        int colon = lower.indexOf(':');
        if (colon <= 0) {
            return "";
        }
        return lower.substring(0, colon);
    }

    public void handleItemClick(InventoryClickEvent event, Map<String, List<String>> actions) {
        Player player = (Player) event.getWhoClicked();
        executeActions(player, actionsForClick(event.getClick(), actions));
    }

    static List<String> actionsForClick(ClickType click, Map<String, List<String>> actions) {
        List<String> candidates = switch (click) {
            case LEFT -> List.of("left");
            case RIGHT -> List.of("right");
            case SHIFT_LEFT -> List.of("shift_left", "shift-left", "left_shift", "left");
            case SHIFT_RIGHT -> List.of("shift_right", "shift-right", "right_shift", "right");
            case MIDDLE -> List.of("middle", "middle_click");
            case DROP -> List.of("drop", "drop_key");
            case CONTROL_DROP -> List.of("control_drop", "control-drop", "ctrl_drop");
            case DOUBLE_CLICK -> List.of("double", "double_click", "doubleclick");
            case SWAP_OFFHAND -> List.of("swap_offhand", "swap-offhand", "offhand");
            case NUMBER_KEY -> List.of("number_key", "number-key", "hotbar");
            default -> List.of();
        };
        for (String candidate : candidates) {
            for (Map.Entry<String, List<String>> entry : actions.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(candidate) && !entry.getValue().isEmpty()) {
                    return entry.getValue();
                }
            }
        }
        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            String baseType = click == ClickType.SHIFT_LEFT ? "left" : "right";
            List<String> baseActions = actions.get(baseType);
            if (baseActions != null && !baseActions.isEmpty()) {
                return baseActions;
            }
        }
        return actions.getOrDefault("all", List.of());
    }

    public void handleItemClick(InventoryClickEvent event, int ignoredSlot, Map<String, List<String>> actions) {
        handleItemClick(event, actions);
    }

    public GFMenu getPlugin() {
        return plugin;
    }

    private String replacePlayerPlaceholders(Player player, String value) {
        if (value.indexOf('%') < 0) {
            return value;
        }
        String result = value.replace("%player%", player.getName())
                .replace("%player_name%", player.getName())
                .replace("%player_displayname%", player.getDisplayName())
                .replace("%uuid%", player.getUniqueId().toString())
                .replace("%player_uuid%", player.getUniqueId().toString())
                .replace("%world%", player.getWorld().getName())
                .replace("%server%", Bukkit.getServer().getName())
                .replace("%online%", Integer.toString(Bukkit.getOnlinePlayers().size()));
        if (result.indexOf("checkin_") >= 0) {
            CheckinManager checkin = plugin.getCheckinManager();
            if (checkin != null) {
                UUID id = player.getUniqueId();
                result = result.replace("%checkin_streak%", Integer.toString(checkin.getStreak(id)))
                        .replace("%checkin_total%", Integer.toString(checkin.getTotal(id)))
                        .replace("%checkin_can%", Boolean.toString(checkin.canCheckIn(id)));
            }
        }
        return result;
    }

    /** Chinese aliases keep book-authored actions readable without changing the YAML action model. */
    public static String normalizeActionAliases(String action) {
        String bracketAction = normalizeBracketAction(action);
        if (bracketAction != null) {
            return bracketAction;
        }
        if (action.equals("\u5173\u95ed")) {
            return "close";
        }
        String result = action;
        // Single pass over the alias table; plain null-checks avoid the Optional
        // allocations the previous orElse-chain produced per action execution.
        result = replaceActionPrefix(result, "\u63a7\u5236\u53f0\u547d\u4ee4:", "console:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u63a7\u5236\u53f0:", "console:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u73a9\u5bb6\u547d\u4ee4:", "command:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u547d\u4ee4:", "command:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u6d88\u606f:", "message:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u63d0\u793a:", "message:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u804a\u5929:", "chat:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u6253\u5f00\u83dc\u5355:", "menu:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u83dc\u5355:", "menu:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u58f0\u97f3:", "sound:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u804a\u5929\u8f93\u5165:", "catcher:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u4e66\u672c:", "book:");
        if (result != action) {
            return result;
        }
        result = replaceActionPrefix(result, "\u7b7e\u5230:", "checkin:");
        return result == action ? action : result;
    }

    private static String normalizeBracketAction(String action) {
        String trimmed = action.trim();
        if (!trimmed.startsWith("[")) {
            return null;
        }
        int end = trimmed.indexOf(']');
        if (end < 2) {
            return null;
        }
        String type = trimmed.substring(1, end).trim().toLowerCase(Locale.ROOT);
        String value = trimmed.substring(end + 1).trim();
        return switch (type) {
            case "player" -> "command: " + value;
            case "console", "op" -> "console: " + value;
            case "message" -> "message: " + value;
            case "tell" -> "tell: " + value;
            case "broadcast" -> "broadcast: " + value;
            case "chat" -> "chat: " + value;
            case "open", "menu" -> "menu: " + value;
            case "sound" -> "sound: " + value;
            case "close" -> "close";
            default -> null;
        };
    }

    /** Returns {@code replacement + rest} when {@code action} starts with the (Chinese) prefix, otherwise {@code action}. */
    private static String replaceActionPrefix(String action, String prefix, String replacement) {
        return action.startsWith(prefix)
                ? replacement + action.substring(prefix.length()).trim()
                : action;
    }

    private static String stripLeadingSlash(String command) {
        return command.startsWith("/") ? command.substring(1) : command;
    }

    private static void playSound(Player player, String soundData) {
        String[] parts = soundData.split("-", -1);
        if (parts.length == 0 || parts[0].isBlank()) {
            return;
        }
        String soundName = parts[0].trim();
        int namespaceSeparator = soundName.indexOf(':');
        if (namespaceSeparator >= 0) {
            soundName = soundName.substring(namespaceSeparator + 1);
        }
        Sound sound = Sound.valueOf(soundName.toUpperCase(Locale.ROOT));
        float volume = parts.length > 1 ? Float.parseFloat(parts[1].trim()) : 1.0F;
        float pitch = parts.length > 2 ? Float.parseFloat(parts[2].trim()) : 1.0F;
        player.playSound(player.getLocation(), sound, volume, pitch);
    }
}
