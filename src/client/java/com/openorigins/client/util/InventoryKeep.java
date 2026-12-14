package com.openorigins.client.util;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * The server clears the player's inventory while it draws the homes and
 * worlds menus, so those slots render empty. The client applies that clear,
 * which also blanks the hotbar, the hands and the HUD.
 *
 * While one of our own fetches runs, the clear is ignored: the local inventory
 * stays as the player knows it for the HUD and the hands. The server's menu
 * keeps its own (empty) slots, so the inventory rows of that screen stay empty
 * as the server wants. The full content arrives again when the window closes
 * and is applied then.
 */
public final class InventoryKeep {
  private InventoryKeep() {}

  /** Arm state is the only signal: the clear only comes for our own fetch. */
  private static boolean active() {
    return BackgroundMenu.isArmed();
  }

  /** True when a whole-inventory packet would wipe the local inventory. */
  public static boolean keepContent(List<ItemStack> incoming) {
    if (!active() || incoming == null) {
      return false;
    }
    // Slots 9..45 are armor, main inventory and hotbar in this packet.
    for (int i = 9; i < incoming.size() && i <= 45; i++) {
      if (!incoming.get(i).isEmpty()) {
        return false;
      }
    }
    return hasLocalItems();
  }

  /** True when one slot packet would blank a slot that still holds an item. */
  public static boolean keepSlot(int slot, ItemStack incoming) {
    if (!active() || (incoming != null && !incoming.isEmpty())) {
      return false;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return false;
    }
    int local = toInventoryIndex(slot);
    if (local < 0) {
      return false;
    }
    ItemStack current = mc.player.getInventory().getItem(local);
    return current != null && !current.isEmpty();
  }

  /** Player inventory index for a container-0 slot, -1 when it has no item. */
  private static int toInventoryIndex(int slot) {
    if (slot >= 9 && slot <= 35) {
      return slot; // main inventory
    }
    if (slot >= 36 && slot <= 44) {
      return slot - 36; // hotbar
    }
    if (slot >= 5 && slot <= 8) {
      return 36 + (8 - slot); // armor
    }
    if (slot == 45) {
      return 40; // offhand
    }
    return -1;
  }

  private static boolean hasLocalItems() {
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return false;
    }
    for (int i = 0; i <= 40; i++) {
      ItemStack stack = mc.player.getInventory().getItem(i);
      if (stack != null && !stack.isEmpty()) {
        return true;
      }
    }
    return false;
  }
}
