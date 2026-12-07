package com.openorigins.client.util;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Player-made radial buttons and icon overrides, stored in
 * {@code config/openorigins_radial_custom.json}:
 *
 * <pre>
 * { "icons": { "spawn": "isles.png" },
 *   "buttons": [ { "id": "custom_1", "label": "Shop", "command": "shop",
 *                  "teleport": false, "icon": "shop.png" } ] }
 * </pre>
 *
 * <p>{@code icons} replaces the picture of a built-in button; a missing entry
 * means "the pack's own icon", which is what Reset restores.
 */
public final class RadialCustom {
  private RadialCustom() {}

  /**
   * @param icon     PNG from the player's icon folder, or null
   * @param packIcon picture from the loaded packs (badges, menus...), or null
   */
  public record Button(String id, String label, String command, boolean teleport, String icon,
      String packIcon) {}

  private static List<Button> buttons;
  private static Map<String, String> icons;

  public static synchronized List<Button> buttons() {
    ensureLoaded();
    return List.copyOf(buttons);
  }

  public static synchronized Button find(String id) {
    for (Button b : buttons()) {
      if (b.id().equals(id)) {
        return b;
      }
    }
    return null;
  }

  public static synchronized void add(Button button) {
    ensureLoaded();
    buttons.removeIf(b -> b.id().equals(button.id()));
    buttons.add(button);
    write();
  }

  public static synchronized void update(Button button) {
    add(button);
  }

  public static synchronized void remove(String id) {
    ensureLoaded();
    buttons.removeIf(b -> b.id().equals(id));
    icons.remove(id);
    write();
  }

  public static synchronized String nextId() {
    ensureLoaded();
    int n = 1;
    while (find("custom_" + n) != null) {
      n++;
    }
    return "custom_" + n;
  }

  /** User icon file for a button, or null when it uses the pack's picture. */
  public static synchronized String iconOf(String id) {
    ensureLoaded();
    return icons.get(id);
  }

  /**
   * Sets the override of a built-in button: a file name, or a {@code pack:}
   * value for one of the server pack's own pictures. Null restores the pack's
   * icon for that button.
   */
  public static synchronized void setIcon(String id, String value) {
    ensureLoaded();
    if (value == null || value.isBlank()) {
      icons.remove(id);
    } else {
      icons.put(id, value);
    }
    write();
  }

  private static void ensureLoaded() {
    if (buttons != null) {
      return;
    }
    buttons = new ArrayList<>();
    icons = new LinkedHashMap<>();
    Path path = file();
    if (!Files.isRegularFile(path)) {
      return;
    }
    try {
      String text = Files.readString(path, StandardCharsets.UTF_8);
      JsonObject root = JsonParser.parseString(text).getAsJsonObject();
      if (root.has("icons") && root.get("icons").isJsonObject()) {
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("icons").entrySet()) {
          if (e.getValue().isJsonPrimitive()) {
            icons.put(e.getKey(), e.getValue().getAsString());
          }
        }
      }
      JsonArray array = root.has("buttons") ? root.getAsJsonArray("buttons") : new JsonArray();
      for (JsonElement element : array) {
        JsonObject row = element.getAsJsonObject();
        String id = row.has("id") ? row.get("id").getAsString() : null;
        String command = row.has("command") ? row.get("command").getAsString() : null;
        if (id == null || id.isBlank() || command == null || command.isBlank()) {
          continue;
        }
        String label = row.has("label") ? row.get("label").getAsString() : id;
        boolean teleport = row.has("teleport") && row.get("teleport").getAsBoolean();
        String icon = row.has("icon") ? row.get("icon").getAsString() : null;
        String packIcon = row.has("packIcon") ? row.get("packIcon").getAsString() : null;
        buttons.add(new Button(id, label, command, teleport, icon, packIcon));
      }
    } catch (Throwable t) {
      DebugLog.warn("[radial] custom buttons unreadable, starting empty", t);
      buttons.clear();
      icons.clear();
    }
  }

  private static void write() {
    try {
      JsonObject root = new JsonObject();
      JsonObject iconObj = new JsonObject();
      for (Map.Entry<String, String> e : icons.entrySet()) {
        iconObj.addProperty(e.getKey(), e.getValue());
      }
      root.add("icons", iconObj);
      JsonArray array = new JsonArray();
      for (Button b : buttons) {
        JsonObject row = new JsonObject();
        row.addProperty("id", b.id());
        row.addProperty("label", b.label());
        row.addProperty("command", b.command());
        row.addProperty("teleport", b.teleport());
        if (b.icon() != null && !b.icon().isBlank()) {
          row.addProperty("icon", b.icon());
        }
        if (b.packIcon() != null && !b.packIcon().isBlank()) {
          row.addProperty("packIcon", b.packIcon());
        }
        array.add(row);
      }
      root.add("buttons", array);
      Path path = file();
      Files.createDirectories(path.getParent());
      Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(root),
          StandardCharsets.UTF_8);
    } catch (Throwable t) {
      DebugLog.warn("[radial] custom buttons save failed", t);
    }
  }

  private static Path file() {
    return FabricLoader.getInstance().getConfigDir().resolve("openorigins_radial_custom.json");
  }
}
