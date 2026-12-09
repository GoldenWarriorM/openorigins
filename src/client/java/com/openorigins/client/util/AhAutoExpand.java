package com.openorigins.client.util;

import com.openorigins.client.OpenOriginsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/**
 * Auto-expands the auction house view. The server sends /ah as a plain chest
 * with an "Expand View" button; the button is clicked once per menu, as soon
 * as its contents arrive, so the wide list shows up without the manual click.
 *
 * The server has no expanded-view command (/ah exposes only find and player)
 * and always sends the narrow menu first, so the click is the only way.
 */
public final class AhAutoExpand {
  private AhAutoExpand() {}

  /** The menu this helper already clicked; each /ah open is a new menu. */
  private static AbstractContainerMenu clicked;

  /** Called on every container content update while a server screen is open. */
  public static void onContainer(AbstractContainerScreen<?> screen) {
    if (screen == null || !OpenOriginsConfig.getInstance().isAhAutoExpand()) {
      return;
    }
    AbstractContainerMenu menu = screen.getMenu();
    if (menu == null || menu.containerId == 0 || menu == clicked) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null || mc.gameMode == null) {
      return;
    }
    // Only the container the player is looking at, and never with a carried
    // item: a stray click would drop it into an auction slot.
    if (mc.player.containerMenu != menu || !menu.getCarried().isEmpty()) {
      return;
    }
    try {
      int expandSlot = -1;
      boolean refresh = false;
      for (int i = 0; i < menu.slots.size(); i++) {
        ItemStack stack = menu.slots.get(i).getItem();
        if (stack.isEmpty()) {
          continue;
        }
        String name = MenuLore.actionText(stack.getHoverName().getString());
        if (name.contains("expand view")) {
          expandSlot = i;
        } else if (name.contains("refresh")) {
          refresh = true;
        }
      }
      // The Expand View plus Refresh pair belongs to the auction house only.
      if (expandSlot < 0 || !refresh) {
        return;
      }
      clicked = menu;
      // Slot-click button 0 is the left button in the container protocol on
      // both versions (same value the background teleport click sends).
      mc.gameMode.handleContainerInput(menu.containerId, expandSlot, 0, ContainerInput.PICKUP,
          mc.player);
      DebugLog.info("[ah-expand] clicked Expand View at slot {} in window {}", expandSlot,
          menu.containerId);
    } catch (Throwable t) {
      DebugLog.warn("[ah-expand] failed: {}", t.toString());
    }
  }
}
