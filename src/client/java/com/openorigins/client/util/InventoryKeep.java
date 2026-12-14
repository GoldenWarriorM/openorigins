package com.openorigins.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * The server empties the player's inventory while it draws the homes and
 * worlds menus, because the menu writes straight into the real inventory.
 * That blanks the hotbar, the hands and the HUD for the player.
 *
 * A copy taken when the fetch starts is written back after every menu packet,
 * so the HUD and the hands keep their items. The menu's own slots stay as the
 * server sent them, and the true inventory comes back when the window closes.
 */
public final class InventoryKeep {
  private InventoryKeep() {}

  /** Inventory as it was when the fetch started, index 0..40. */
  private static ItemStack[] saved;

  /** Copies the inventory before the server's menu can empty it. */
  public static synchronized void snapshot() {
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      saved = null;
      return;
    }
    saved = new ItemStack[41];
    for (int i = 0; i < saved.length; i++) {
      ItemStack stack = mc.player.getInventory().getItem(i);
      saved[i] = stack == null ? ItemStack.EMPTY : stack.copy();
    }
  }

  /** Puts back the items the menu emptied; slots the packet filled stay as sent. */
  public static synchronized void restore() {
    ItemStack[] kept = saved;
    Minecraft mc = Minecraft.getInstance();
    if (kept == null || mc == null || mc.player == null) {
      return;
    }
    for (int i = 0; i < kept.length; i++) {
      ItemStack current = mc.player.getInventory().getItem(i);
      if ((current == null || current.isEmpty()) && !kept[i].isEmpty()) {
        mc.player.getInventory().setItem(i, kept[i].copy());
      }
    }
  }
}
