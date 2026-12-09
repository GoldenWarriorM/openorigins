package com.openorigins.client.util;

import com.openorigins.client.OpenOriginsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/**
 * Auto-expands the auction house view. The server's /ah menu is a plain chest
 * with a "Expand View" button; it is clicked once the menu contents arrive, so
 * the wide list shows up without the manual click.
 *
 * The server has no expanded-view command (/ah exposes only find and player)
 * and always sends the narrow menu first, so a direct request is not possible.
 */
public final class AhAutoExpand {
  private AhAutoExpand() {}

  /** A second click in the same window is only retried after this pause. */
  private static final long RETRY_MS = 3000L;
  private static final int MAX_CLICKS_PER_WINDOW = 2;

  private static int lastWindowId = -1;
  private static int clicksInWindow;
  private static long lastClickMs;

  /** Called on every container content update while a server screen is open. */
  public static void onContainer(AbstractContainerScreen<?> screen) {
    if (screen == null) {
      return;
    }
    AbstractContainerMenu menu = screen.getMenu();
    if (menu == null || menu.containerId == 0) {
      return;
    }
    try {
      int expandSlot = -1;
      for (int i = 0; i < menu.slots.size(); i++) {
        if (!menu.slots.get(i).hasItem()) {
          continue;
        }
        ItemStack stack = menu.slots.get(i).getItem();
        String norm = MenuLore.actionText(stack.getHoverName().getString()).replace('-', ' ');
        if (norm.contains("expand view") || norm.contains("expanded view")) {
          expandSlot = i;
          break;
        }
      }
      if (expandSlot < 0) {
        return;
      }
      if (!OpenOriginsConfig.getInstance().isAhAutoExpand()) {
        return;
      }
      if (menu.containerId != lastWindowId) {
        lastWindowId = menu.containerId;
        clicksInWindow = 0;
        lastClickMs = 0;
      }
      if (clicksInWindow >= MAX_CLICKS_PER_WINDOW) {
        return;
      }
      long now = System.currentTimeMillis();
      if (now - lastClickMs < RETRY_MS) {
        return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.player == null || mc.gameMode == null) {
        return;
      }
      if (!menu.getCarried().isEmpty()) {
        DebugLog.info("[ah-expand] click skipped: the cursor holds an item");
        return;
      }
      if (mc.player.containerMenu != menu) {
        DebugLog.info("[ah-expand] click skipped: menu is not the player's container");
        return;
      }
      lastClickMs = now;
      clicksInWindow++;
      mc.gameMode.handleContainerInput(menu.containerId, expandSlot, 0, ContainerInput.PICKUP,
          mc.player);
      DebugLog.info("[ah-expand] clicked Expand View at slot {} in window {}", expandSlot,
          menu.containerId);
    } catch (Throwable t) {
      DebugLog.warn("[ah-expand] failed: {}", t.toString());
    }
  }
}
