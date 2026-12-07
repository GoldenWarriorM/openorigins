package com.openorigins.client.util;

import net.minecraft.world.item.ItemStack;

/**
 * Shared lore-scan primitive: iterates menu slots with content outside the
 * player inventory. Five capture paths (homes, worlds, badger, cosmetics,
 * price database) re-implemented this skip logic; menu lore-format changes
 * used to need five edits.
 */
public final class MenuLore {
  private MenuLore() {}

  /**
   * True for a menu action line, e.g. "Left-Click to Teleport" or the newer
   * "🕊 - Right-Click to Delete". The server switched the capitalisation and
   * put a glyph in front, so the match ignores case, leading symbols and the
   * hyphen/space between them.
   */
  public static boolean isClickHint(String line) {
    if (line == null) {
      return false;
    }
    String s = actionText(line);
    if (s.isEmpty()) {
      return false;
    }
    return s.startsWith("left-click") || s.startsWith("left click")
        || s.startsWith("right-click") || s.startsWith("right click")
        || s.startsWith("shift-click") || s.startsWith("shift click")
        || s.startsWith("middle-click") || s.startsWith("middle click")
        || s.contains("click to teleport") || s.contains("click to delete");
  }

  /** Strips leading pack glyphs/punctuation and lowercases a lore line. */
  public static String actionText(String line) {
    if (line == null) {
      return "";
    }
    String s = line.strip();
    int i = 0;
    while (i < s.length() && !Character.isLetterOrDigit(s.charAt(i))) {
      i++;
    }
    return s.substring(i).toLowerCase(java.util.Locale.ROOT).strip();
  }

  /** Calls back for every inventory-external slot that currently holds an
   *  item; index is the menu slot index (top slot list order). */
  public static void forEachTop(net.minecraft.world.inventory.AbstractContainerMenu menu,
      java.util.function.BiConsumer<Integer, ItemStack> visitor) {
    if (menu == null) {
      return;
    }
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    Object playerInv = (mc != null && mc.player != null) ? mc.player.getInventory() : null;
    for (int i = 0; i < menu.slots.size(); i++) {
      net.minecraft.world.inventory.Slot slot = menu.slots.get(i);
      if (!slot.hasItem()) {
        continue;
      }
      if (playerInv != null && slot.container == playerInv) {
        continue;
      }
      visitor.accept(i, slot.getItem());
    }
  }
}
