package com.openorigins.client.util;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Packet-level capture of the server's auction screens. Every container whose
 * title belongs to the auction house is written whole: title, slot index, item
 * id, custom name, the complete lore and every component key. That is the data
 * a native replacement menu has to be built from, so nothing is inferred from
 * partial lore parsing.
 *
 * Output: {@code config/openorigins/ah_capture.json}
 */
public final class AhCapture {
  private AhCapture() {}

  private static final int MAX_SNAPSHOTS = 400;
  private static final long SAVE_COOLDOWN_MS = 1000L;

  private static final JsonArray SNAPSHOTS = new JsonArray();
  private static String lastKey;
  private static long lastSaveMs;


  private static Path file() {
    return FabricLoader.getInstance().getConfigDir()
        .resolve("openorigins").resolve("ah_capture.json");
  }

  /** True for the auction house screens: "Auction House", "My Auctions", "Auctions". */
  public static boolean isAuctionMenu(@org.jetbrains.annotations.Nullable Component title) {
    if (title == null) {
      return false;
    }
    String text = title.getString().toLowerCase(Locale.ROOT);
    return text.contains("auction") || text.contains("my auctions");
  }

  /** Whole-menu snapshot; identical repeats (lore updates, reopens) are skipped. */
  public static void capture(Component title, AbstractContainerMenu menu) {
    if (menu == null || !isAuctionMenu(title)) {
      return;
    }
    try {
      JsonObject snapshot = new JsonObject();
      String titleText = title.getString();
      snapshot.addProperty("t", System.currentTimeMillis());
      snapshot.addProperty("title", titleText);
      snapshot.addProperty("id", menu.containerId);
      snapshot.addProperty("size", menu.slots.size());
      JsonArray slots = new JsonArray();
      for (int i = 0; i < menu.slots.size(); i++) {
        var slot = menu.slots.get(i);
        if (!slot.hasItem()) {
          continue;
        }
        ItemStack stack = slot.getItem();
        JsonObject row = new JsonObject();
        row.addProperty("i", i);
        row.addProperty("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        row.addProperty("count", stack.getCount());
        row.addProperty("name", stack.getHoverName().getString());
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
          JsonArray lines = new JsonArray();
          for (Component line : lore.lines()) {
            lines.add(line.getString());
          }
          row.add("lore", lines);
        }
        JsonArray keys = new JsonArray();
        for (var type : stack.getComponents().keySet()) {
          keys.add(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).toString());
        }
        row.add("components", keys);
        var customModel = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        if (customModel != null) {
          JsonArray floats = new JsonArray();
          for (float f : customModel.floats()) {
            floats.add(f);
          }
          row.add("cmd", floats);
          JsonArray strings = new JsonArray();
          for (String s : customModel.strings()) {
            strings.add(s);
          }
          row.add("cmd_strings", strings);
        }
        slots.add(row);
      }
      snapshot.add("slots", slots);
      String key = snapshot.toString();
      if (key.equals(lastKey)) {
        return;
      }
      lastKey = key;
      SNAPSHOTS.add(snapshot);
      while (SNAPSHOTS.size() > MAX_SNAPSHOTS) {
        SNAPSHOTS.remove(0);
      }
      save(false);
      DebugLog.info("[ahcapture] '{}' {} top slots -> {}", titleText,
          slots.size(), file());
    } catch (Throwable t) {
      DebugLog.warn("[ahcapture] failed", t);
    }
  }

  private static void save(boolean force) {
    long now = System.currentTimeMillis();
    if (!force && now - lastSaveMs < SAVE_COOLDOWN_MS) {
      return;
    }
    lastSaveMs = now;
    try {
      JsonObject root = new JsonObject();
      root.add("snapshots", SNAPSHOTS);
      Path path = file();
      Files.createDirectories(path.getParent());
      Files.writeString(path,
          new GsonBuilder().setPrettyPrinting().create().toJson(root), StandardCharsets.UTF_8);
    } catch (Throwable t) {
      DebugLog.warn("[ahcapture] save failed", t);
    }
  }
}
