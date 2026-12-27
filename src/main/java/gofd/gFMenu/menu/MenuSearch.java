package gofd.gFMenu.menu;

import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Searches loaded menu items by name, lore, material, source key, and click actions. */
public final class MenuSearch {

    private MenuSearch() {
    }

    public record Match(String menuName, int slot, LayoutMenuItem item) {
    }

    public static List<Match> search(Map<String, LayoutMenuData> menus, String keyword) {
        String needle = normalize(keyword);
        if (needle.isEmpty() || menus == null || menus.isEmpty()) {
            return List.of();
        }
        List<Match> matches = new ArrayList<>();
        for (LayoutMenuData menu : menus.values()) {
            for (LayoutMenuItem item : menu.getItems().values()) {
                if (matches(item, needle)) {
                    matches.add(new Match(menu.getName(), item.getSlot(), item));
                }
            }
        }
        return List.copyOf(matches);
    }

    public static boolean matches(LayoutMenuItem item, String keyword) {
        String needle = normalize(keyword);
        if (needle.isEmpty()) {
            return false;
        }
        if (contains(item.getName(), needle) || contains(item.getMaterial(), needle)
                || contains(item.getSourceKey(), needle)) {
            return true;
        }
        for (String line : item.getLore()) {
            if (contains(line, needle)) {
                return true;
            }
        }
        for (List<String> actions : item.getActions().values()) {
            for (String action : actions) {
                if (contains(action, needle)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static String displayName(LayoutMenuItem item) {
        String name = item.getName();
        if (name == null || name.isBlank()) {
            return item.getMaterial();
        }
        return LayoutMenuItem.colorize(name);
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return ChatColor.stripColor(LayoutMenuItem.colorize(value)).toLowerCase(Locale.ROOT).trim();
    }

    private static boolean contains(String value, String needle) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        return ChatColor.stripColor(LayoutMenuItem.colorize(value)).toLowerCase(Locale.ROOT).contains(needle);
    }
}
