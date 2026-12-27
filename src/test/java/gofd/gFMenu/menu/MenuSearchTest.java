package gofd.gFMenu.menu;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MenuSearchTest {

    @Test
    void findsItemsByNameLoreMaterialAndActions() {
        LayoutMenuData menu = new LayoutMenuData("shop");
        LayoutMenuItem item = new LayoutMenuItem();
        item.setSlot(4);
        item.setMaterial("DIAMOND");
        item.setName("&bDiamond Shop");
        menu.addItem('A', item);

        Map<String, LayoutMenuData> menus = Map.of("shop", menu);
        assertEquals(1, MenuSearch.search(menus, "diamond").size());
        assertEquals(1, MenuSearch.search(menus, "shop").size());

        item.setLore(List.of("&7cheap"));
        assertEquals(1, MenuSearch.search(menus, "cheap").size());

        item.setActions("left", List.of("command: warp shop"));
        assertEquals(1, MenuSearch.search(menus, "warp").size());
        assertEquals(0, MenuSearch.search(menus, "missing").size());
    }
}
