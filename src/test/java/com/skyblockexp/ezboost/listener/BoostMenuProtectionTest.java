package com.skyblockexp.ezboost.listener;

import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.gui.AdminBoostCreationGui;
import com.skyblockexp.ezboost.gui.BoostGui;
import com.skyblockexp.ezboost.gui.BoostGuiHolder;
import com.skyblockexp.ezboost.gui.admin.AdminGuiPreview;
import java.util.Set;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class BoostMenuProtectionTest {
    private final BoostGuiListener listener = new BoostGuiListener(
            mock(BoostGui.class), mock(AdminBoostCreationGui.class), mock(BoostManager.class));

    private static InventoryView view(InventoryHolder holder, String title) {
        Inventory top = mock(Inventory.class);
        when(top.getHolder()).thenReturn(holder);
        when(top.getSize()).thenReturn(27);
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(top);
        when(view.getTitle()).thenReturn(title);
        return view;
    }

    private InventoryDragEvent drag(InventoryHolder holder, int slot) {
        InventoryDragEvent event = mock(InventoryDragEvent.class);
        InventoryView view = view(holder, "menu");
        when(event.getView()).thenReturn(view);
        when(event.getRawSlots()).thenReturn(Set.of(slot));
        listener.onInventoryDrag(event);
        return event;
    }

    @Test
    void draggingIntoABoostMenuIsCancelled() {
        verify(drag(mock(BoostGuiHolder.class), 3)).setCancelled(true);
    }

    @Test
    void draggingInOwnInventoryOrOtherMenusIsAllowed() {
        verify(drag(mock(BoostGuiHolder.class), 30), never()).setCancelled(true);
        verify(drag(mock(InventoryHolder.class), 3), never()).setCancelled(true);
    }

    @Test
    void otherInventoriesTitledPreviewAreLeftAlone() {
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        InventoryView view = view(null, "Crate Preview");
        when(event.getView()).thenReturn(view);
        listener.onInventoryClick(event);
        verify(event, never()).setCancelled(true);
    }

    @Test
    void ownPreviewStaysProtected() {
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        InventoryView view = view(new AdminGuiPreview.PreviewHolder(), "Boost Preview");
        when(event.getView()).thenReturn(view);
        listener.onInventoryClick(event);
        verify(event).setCancelled(true);
    }
}
