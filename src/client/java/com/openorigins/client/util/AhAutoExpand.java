package com.openorigins.client.util;

import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Auto-expands the auction house view. The server's /ah menu (and its expanded
 * variant) is a plain chest; the "Expand View" button is clicked for the
 * player once the menu contents arrive, so a native-style wide list shows up
 * without the extra manual click.
 *
 * Also logs the /ah menu shape and the server's /ah subcommands: that is the
 * data needed to ask the server for the expanded menu directly, without a
 * visible click, if such a request exists.
 */
public final class AhAutoExpand {
  private AhAutoExpand() {}

  private static final Logger LOG = LoggerFactory.getLogger("openorigins");

  /** A second click in the same window is only retried after this pause. */
  private static final long RETRY_MS = 3000L;
  private static final int MAX_CLICKS_PER_WINDOW = 2;

  private static int lastWindowId = -1;
  private static int clicksInWindow;
  private static long lastClickMs;
  private static String lastDumpKey;
  private static boolean commandsLogged;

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
      boolean auction = false;
      int expandSlot = -1;
      int compactSlot = -1;
      StringBuilder names = new StringBuilder();
      for (int i = 0; i < menu.slots.size(); i++) {
        if (!menu.slots.get(i).hasItem()) {
          continue;
        }
        ItemStack stack = menu.slots.get(i).getItem();
        String name = stack.getHoverName().getString();
        String norm = MenuLore.actionText(name).replace('-', ' ');
        if (names.length() < 120) {
          names.append(i).append(':').append(name).append(" | ");
        }
        if (norm.contains("expand view") || norm.contains("expanded view")) {
          expandSlot = i;
        }
        if (norm.contains("compact view") || norm.contains("collapse view")) {
          compactSlot = i;
        }
        if (norm.contains("auction")) {
          auction = true;
        }
      }
      String title = screen.getTitle() == null ? "?" : screen.getTitle().getString();
      String lowerTitle = title.toLowerCase(Locale.ROOT);
      boolean looksAuction = auction || lowerTitle.contains("auction")
          || expandSlot >= 0 || compactSlot >= 0;
      if (!looksAuction) {
        return;
      }
      String dumpKey = menu.containerId + "|" + (compactSlot >= 0 ? "wide" : "narrow")
          + "|" + names;
      if (!dumpKey.equals(lastDumpKey)) {
        lastDumpKey = dumpKey;
        logMenu(screen, menu, title, expandSlot, compactSlot);
      }
      logAhCommands();
      if (menu.containerId != lastWindowId) {
        lastWindowId = menu.containerId;
        clicksInWindow = 0;
        lastClickMs = 0;
      }
      if (!OpenOriginsConfig.getInstance().isAhAutoExpand()) {
        return;
      }
      if (expandSlot < 0) {
        if (compactSlot >= 0) {
          LOG.info("[ah-expand] expanded view is active (slot {} '{}')", compactSlot,
              menu.slots.get(compactSlot).getItem().getHoverName().getString());
        }
        return;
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
        LOG.info("[ah-expand] click skipped: the cursor holds an item");
        return;
      }
      if (mc.player.containerMenu != menu) {
        LOG.info("[ah-expand] click skipped: menu is not the player's container");
        return;
      }
      String button = menu.slots.get(expandSlot).getItem().getHoverName().getString();
      lastClickMs = now;
      clicksInWindow++;
      mc.gameMode.handleContainerInput(menu.containerId, expandSlot, 0, ContainerInput.PICKUP,
          mc.player);
      LOG.info("[ah-expand] clicked '{}' at slot {} in window {}", button, expandSlot,
          menu.containerId);
    } catch (Throwable t) {
      LOG.warn("[ah-expand] failed: {}", t.toString());
    }
  }

  private static void logMenu(AbstractContainerScreen<?> screen, AbstractContainerMenu menu,
      String title, int expandSlot, int compactSlot) {
    LOG.info("[ah-expand] menu '{}' window={} size={} expandSlot={} compactSlot={}",
        title, menu.containerId, menu.slots.size(), expandSlot, compactSlot);
    int logged = 0;
    for (int i = 0; i < menu.slots.size() && logged < 60; i++) {
      if (!menu.slots.get(i).hasItem()) {
        continue;
      }
      ItemStack stack = menu.slots.get(i).getItem();
      StringBuilder lore = new StringBuilder();
      ItemLore lines = stack.get(DataComponents.LORE);
      if (lines != null) {
        for (Component line : lines.lines()) {
          if (lore.length() > 0) {
            lore.append(" // ");
          }
          lore.append(line.getString());
          if (lore.length() > 300) {
            break;
          }
        }
      }
      LOG.info("[ah-expand]   slot {} {} x{} '{}' lore: {}", i, stack.getItem(), stack.getCount(),
          stack.getHoverName().getString(), lore);
      logged++;
    }
  }

  /** Dumps the server's /ah subcommands once: a direct wide-view request, if any. */
  private static void logAhCommands() {
    if (commandsLogged) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null || mc.player.connection == null) {
      return;
    }
    commandsLogged = true;
    try {
      var ah = mc.player.connection.getCommands().getRoot().getChild("ah");
      if (ah == null) {
        LOG.info("[ah-expand] no /ah command node on this server");
        return;
      }
      StringBuilder sb = new StringBuilder();
      for (var child : ah.getChildren()) {
        if (sb.length() > 0) {
          sb.append(", ");
        }
        sb.append(child.getName());
      }
      LOG.info("[ah-expand] /ah subcommands: [{}]", sb);
    } catch (Throwable t) {
      LOG.info("[ah-expand] /ah command tree unreadable: {}", t.toString());
    }
  }
}
