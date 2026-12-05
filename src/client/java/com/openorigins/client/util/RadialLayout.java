package com.openorigins.client.util;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The player's radial menu: which catalog actions are placed and at what angle.
 * Stored as {@code config/openorigins_radial.json}; unknown ids are dropped on
 * load so a layout written by an older build cannot break the menu.
 */
public final class RadialLayout {
  private RadialLayout() {}

  public record Item(String id, double angle) {}

  private static final List<Item> DEFAULTS = List.of(
      new Item("auction", 180.0),
      new Item("realm", 240.0),
      new Item("badges", 300.0),
      new Item("wardrobe", 0.0),
      new Item("realm_tp", 60.0),
      new Item("spawn", 120.0));

  private static List<Item> items;

  public static synchronized List<Item> items() {
    ensureLoaded();
    return List.copyOf(items);
  }

  public static synchronized void save(List<Item> next) {
    items = new ArrayList<>(next);
    write();
  }

  public static synchronized void reset() {
    items = new ArrayList<>(DEFAULTS);
    write();
  }

  public static List<Item> defaults() {
    return List.copyOf(DEFAULTS);
  }

  private static void ensureLoaded() {
    if (items != null) {
      return;
    }
    items = new ArrayList<>();
    Path path = file();
    if (!Files.isRegularFile(path)) {
      items.addAll(DEFAULTS);
      return;
    }
    try {
      String text = Files.readString(path, StandardCharsets.UTF_8);
      JsonObject root = JsonParser.parseString(text).getAsJsonObject();
      JsonArray array = root.has("items") ? root.getAsJsonArray("items") : new JsonArray();
      for (var element : array) {
        JsonObject row = element.getAsJsonObject();
        String id = row.has("id") ? row.get("id").getAsString() : null;
        if (id == null || RadialActions.byId(id) == null) {
          continue;
        }
        double angle = row.has("angle") ? row.get("angle").getAsDouble() : 180.0;
        items.add(new Item(id, angle));
      }
    } catch (Throwable t) {
      DebugLog.warn("[radial] layout unreadable, using defaults", t);
      items.clear();
      items.addAll(DEFAULTS);
    }
  }

  private static void write() {
    try {
      JsonArray array = new JsonArray();
      for (Item item : items) {
        JsonObject row = new JsonObject();
        row.addProperty("id", item.id());
        row.addProperty("angle", item.angle());
        array.add(row);
      }
      JsonObject root = new JsonObject();
      root.add("items", array);
      Path path = file();
      Files.createDirectories(path.getParent());
      Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(root),
          StandardCharsets.UTF_8);
    } catch (Throwable t) {
      DebugLog.warn("[radial] save failed", t);
    }
  }

  private static Path file() {
    return FabricLoader.getInstance().getConfigDir().resolve("openorigins_radial.json");
  }
}
