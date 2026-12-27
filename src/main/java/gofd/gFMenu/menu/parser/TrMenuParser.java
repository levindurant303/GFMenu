package gofd.gFMenu.menu.parser;

import gofd.gFMenu.menu.LayoutMenuData;
import gofd.gFMenu.menu.LayoutMenuItem;
import gofd.gFMenu.menu.TrMenuLayoutParser;
import gofd.gFMenu.menu.format.MenuFormat;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TrMenuParser implements MenuParser {

    private final boolean defaultCenterEnabled;

    public TrMenuParser() {
        this(false);
    }

    public TrMenuParser(boolean defaultCenterEnabled) {
        this.defaultCenterEnabled = defaultCenterEnabled;
    }

    @Override
    public MenuFormat getFormat() {
        return MenuFormat.TRMENU;
    }

    @Override
    public LayoutMenuData parse(String menuName, YamlConfiguration config) {
        LayoutMenuData menu = new LayoutMenuData(menuName);
        menu.setTitle(stringValue(find(config, "Title", "title"), "Menu"));

        List<String> layout = stringList(find(config, "layout", "Layout"));
        menu.setRawLayout(layout);
        ConfigurationSection settings = findSection(config, "Settings");
        boolean centerEnabled = boolValue(find(settings, "center"), defaultCenterEnabled);
        menu.setCenterEnabled(centerEnabled);

        ConfigurationSection icons = findSection(config, "Icons");
        Map<Character, List<Integer>> positions = new LinkedHashMap<>(
                TrMenuLayoutParser.parseLayoutPositions(layout, centerEnabled));
        if (icons != null) {
            for (String iconKey : icons.getKeys(false)) {
                if (iconKey.length() != 1) {
                    continue;
                }
                ConfigurationSection iconConfig = icons.getConfigurationSection(iconKey);
                if (iconConfig == null) {
                    continue;
                }
                List<Integer> explicitSlots = parseSlots(find(iconConfig, "slots"));
                if (explicitSlots.isEmpty()) {
                    explicitSlots = parseSlots(find(iconConfig, "slot"));
                }
                if (!explicitSlots.isEmpty()) {
                    positions.put(iconKey.charAt(0), explicitSlots);
                }
            }
        }
        menu.setLayoutPositions(positions);
        int highestSlot = positions.values().stream().flatMap(List::stream).mapToInt(Integer::intValue).max().orElse(-1);
        int layoutSize = TrMenuLayoutParser.calculateInventorySize(layout);
        int requiredSize = highestSlot < 0 ? layoutSize : Math.max(layoutSize, ((highestSlot / 9) + 1) * 9);
        menu.setMenuSize(Math.max(9, Math.min(54, requiredSize)));
        if (icons != null) {
            parseIcons(menu, icons);
        }
        ConfigurationSection bindings = findSection(config, "Bindings");
        menu.setCommands(stringList(find(bindings, "Commands")));
        menu.setPermission(stringValue(find(settings, "permission"), null));
        ConfigurationSection events = findSection(config, "Events");
        menu.setOpenEvents(stringList(find(events, "Open")));
        menu.setCloseEvents(stringList(find(events, "Close")));
        return menu;
    }

    private void parseIcons(LayoutMenuData menu, ConfigurationSection icons) {
        Map<Character, List<Integer>> slots = menu.getLayoutPositions();
        for (String iconKey : icons.getKeys(false)) {
            if (iconKey.length() != 1) {
                continue;
            }
            char iconChar = iconKey.charAt(0);
            List<Integer> iconSlots = slots.get(iconChar);
            ConfigurationSection iconConfig = icons.getConfigurationSection(iconKey);
            if (iconSlots == null || iconSlots.isEmpty() || iconConfig == null) {
                continue;
            }

            LayoutMenuItem item = parseItem(iconChar, iconSlots.get(0), iconConfig);
            menu.addItem(iconChar, item);
        }
    }

    private static List<Integer> parseSlots(Object configured) {
        Set<Integer> slots = new LinkedHashSet<>();
        collectSlots(configured, slots);
        return List.copyOf(slots);
    }

    private static void collectSlots(Object configured, Set<Integer> slots) {
        if (configured instanceof Number number) {
            addSlot(number.intValue(), slots);
            return;
        }
        if (configured instanceof String text) {
            for (String token : text.split(",")) {
                String value = token.trim();
                int separator = value.indexOf('-');
                if (separator > 0 && separator < value.length() - 1) {
                    try {
                        int start = Integer.parseInt(value.substring(0, separator).trim());
                        int end = Integer.parseInt(value.substring(separator + 1).trim());
                        int firstSlot = Math.max(0, Math.min(start, end));
                        int lastSlot = Math.min(53, Math.max(start, end));
                        for (int slot = firstSlot; slot <= lastSlot; slot++) {
                            addSlot(slot, slots);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                } else {
                    try {
                        addSlot(Integer.parseInt(value), slots);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            return;
        }
        if (configured instanceof List<?> values) {
            for (Object value : values) {
                collectSlots(value, slots);
            }
        }
    }

    private static void addSlot(int slot, Set<Integer> slots) {
        if (slot >= 0 && slot < 54) {
            slots.add(slot);
        }
    }

    private LayoutMenuItem parseItem(char iconChar, int slot, ConfigurationSection config) {
        LayoutMenuItem item = new LayoutMenuItem();
        item.setIconChar(iconChar);
        item.setSlot(slot);
        item.setSourceKey("Icons." + iconChar);

        ConfigurationSection display = findSection(config, "display");
        item.setMaterial(stringValue(firstNonNull(
                find(display, "material"), find(config, "material")), "STONE"));
        item.setName(stringValue(firstNonNull(
                find(display, "name", "display_name"), find(config, "name", "display_name")), ""));
        item.setLore(stringList(firstNonNull(
                find(display, "lore"), find(config, "lore"))));
        item.setAmount(intValue(firstNonNull(
                find(display, "amount"), find(config, "amount")), 1));
        item.setGlowing(boolValue(firstNonNull(
                find(display, "glow", "shiny"), find(config, "glow", "shiny")), false));
        item.setSkullOwner(stringValue(firstNonNull(
                find(display, "skull_owner", "skullowner"), find(config, "skull_owner", "skullowner")), null));

        Object actions = find(config, "actions");
        if (actions instanceof List<?>) {
            item.setActions("all", parseActionValues(actions));
        } else if (actions instanceof ConfigurationSection actionSection) {
            for (String type : actionSection.getKeys(false)) {
                item.setActions(type, parseActionValues(actionSection.get(type)));
            }
        }
        return item;
    }

    private List<String> parseActionValues(Object configured) {
        List<String> actions = new ArrayList<>();
        if (configured instanceof String action) {
            if (!action.isBlank()) {
                actions.add(action);
            }
        } else if (configured instanceof List<?> values) {
            for (Object value : values) {
                actions.addAll(parseActionValues(value));
            }
        } else if (configured instanceof ConfigurationSection || configured instanceof Map<?, ?>) {
            Map<String, Object> values = sectionValues(configured);
            Object catchers = valueIgnoreCase(values, "catcher");
            if (catchers != null) {
                actions.addAll(parseCatchers(catchers));
            }
            // TrMenu action groups can wrap actions in a map. Kether conditions are not
            // evaluated, so a group that declares a condition is left untouched (skipped)
            // instead of being executed unconditionally.
            if (valueIgnoreCase(values, "condition") == null) {
                Object nested = valueIgnoreCase(values, "actions");
                if (nested == null) {
                    nested = valueIgnoreCase(values, "action");
                }
                if (nested != null) {
                    actions.addAll(parseActionValues(nested));
                }
            }
        }
        return actions;
    }

    private List<String> parseCatchers(Object configured) {
        List<String> actions = new ArrayList<>();
        for (Map.Entry<String, Object> entry : sectionValues(configured).entrySet()) {
            Map<String, Object> catcher = sectionValues(entry.getValue());
            StringBuilder action = new StringBuilder("catcher:").append(entry.getKey());
            Object type = catcher.get("type");
            if (type != null && !String.valueOf(type).isBlank()) {
                action.append("|type=").append(type);
            }
            appendSegments(action, "start", parseActionValues(catcher.get("start")));
            appendSegments(action, "cancel", parseActionValues(catcher.get("cancel")));
            appendSegments(action, "end", extractEndActions(catcher.get("end")));
            actions.add(action.toString());
        }
        return actions;
    }

    private List<String> extractEndActions(Object configured) {
        List<String> direct = parseActionValues(configured);
        if (!direct.isEmpty()) {
            return direct;
        }
        List<String> actions = new ArrayList<>();
        if (configured instanceof List<?> values) {
            for (Object value : values) {
                actions.addAll(extractEndActions(value));
            }
            return actions;
        }
        Map<String, Object> values = sectionValues(configured);
        if (values.containsKey("actions")) {
            actions.addAll(parseActionValues(values.get("actions")));
        } else if (values.containsKey("action")) {
            actions.addAll(parseActionValues(values.get("action")));
        }
        return actions;
    }

    private static void appendSegments(StringBuilder action, String key, List<String> values) {
        for (String value : values) {
            action.append('|').append(key).append('=').append(value);
        }
    }

    private static Map<String, Object> sectionValues(Object configured) {
        Map<?, ?> source;
        if (configured instanceof ConfigurationSection section) {
            source = section.getValues(false);
        } else if (configured instanceof Map<?, ?> map) {
            source = map;
        } else {
            return Map.of();
        }
        Map<String, Object> values = new LinkedHashMap<>();
        source.forEach((key, value) -> values.put(String.valueOf(key), value));
        return values;
    }

    private static Object find(ConfigurationSection root, String... names) {
        if (root == null) {
            return null;
        }
        for (String name : names) {
            if (root.contains(name)) {
                return root.get(name);
            }
        }
        for (String key : root.getKeys(false)) {
            for (String name : names) {
                if (key.equalsIgnoreCase(name)) {
                    return root.get(key);
                }
            }
        }
        return null;
    }

    private static ConfigurationSection findSection(ConfigurationSection root, String... names) {
        Object value = find(root, names);
        return value instanceof ConfigurationSection section ? section : null;
    }

    private static String stringValue(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value);
        return text.isBlank() ? fallback : text;
    }

    private static List<String> stringList(Object value) {
        if (value instanceof List<?> values) {
            List<String> result = new ArrayList<>(values.size());
            for (Object item : values) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
            return result;
        }
        if (value instanceof String text && !text.isBlank()) {
            return List.of(text);
        }
        return List.of();
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static boolean boolValue(Object value, boolean fallback) {
        if (value instanceof Boolean flag) {
            return flag;
        }
        if (value instanceof String text) {
            String normalized = text.trim().toLowerCase(java.util.Locale.ROOT);
            if (normalized.equals("true") || normalized.equals("yes") || normalized.equals("on") || normalized.equals("1")) {
                return true;
            }
            if (normalized.equals("false") || normalized.equals("no") || normalized.equals("off") || normalized.equals("0")) {
                return false;
            }
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        return fallback;
    }

    private static Object firstNonNull(Object first, Object second) {
        return first != null ? first : second;
    }

    private static Object valueIgnoreCase(Map<String, Object> values, String key) {
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
