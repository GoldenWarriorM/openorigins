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
 *                  "teleport": false, "icon": "shop.png", "color": "#5FB2FF" } ] }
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
   * @param color    fill RGB ({@code 0xRRGGBB}), or null for the automatic id colour
   */
  public record Button(String id, String label, String command, boolean teleport, String icon,
      String packIcon, Integer color) {
    public Button(String id, String label, String command, boolean teleport, String icon,
        String packIcon) {
      this(id, label, command, teleport, icon, packIcon, null);
    }
  }

  /** Parses {@code #RRGGBB}, {@code RRGGBB} or {@code #RGB}; null when invalid. */
  public static Integer parseColor(String raw) {
    if (raw == null) {
      return null;
    }
    String s = raw.trim();
    if (s.startsWith("#")) {
      s = s.substring(1);
    }
    if (s.length() == 3) {
      s = "" + s.charAt(0) + s.charAt(0) + s.charAt(1) + s.charAt(1)
          + s.charAt(2) + s.charAt(2);
    }
    if (s.length() != 6) {
      return null;
    }
    for (int i = 0; i < s.length(); i++) {
      if (Character.digit(s.charAt(i), 16) < 0) {
        return null;
      }
    }
    return Integer.parseInt(s, 16) & 0xFFFFFF;
  }

  /** Formats an RGB value as {@code #RRGGBB}. */
  public static String formatColor(int rgb) {
    return String.format("#%06X", rgb & 0xFFFFFF);
  }

  /** Stable colour per custom id, used when no explicit fill colour is set. */
  public static int autoColor(String id) {
    String safe = id == null ? "" : id;
    int hash = 0;
    for (int i = 0; i < safe.length(); i++) {
      hash = hash * 31 + safe.charAt(i);
    }
    return autoHsv(Math.abs(hash % 360) / 360.0F, 0.55F, 1.0F);
  }

  /** Converts hue/saturation/value (0..1) to an opaque RGB value. */
  public static int hsvToRgb(float h, float s, float v) {
    float hue = h % 1.0F;
    if (hue < 0.0F) {
      hue += 1.0F;
    }
    float sat = Math.max(0.0F, Math.min(1.0F, s));
    float val = Math.max(0.0F, Math.min(1.0F, v));
    float sector = hue * 6.0F;
    int i = (int) sector % 6;
    float f = sector - (int) sector;
    int p = Math.round(val * (1 - sat) * 255);
    int q = Math.round(val * (1 - f * sat) * 255);
    int t = Math.round(val * (1 - (1 - f) * sat) * 255);
    int full = Math.round(val * 255);
    return switch (i) {
      case 0 -> (full << 16) | (t << 8) | p;
      case 1 -> (q << 16) | (full << 8) | p;
      case 2 -> (p << 16) | (full << 8) | t;
      case 3 -> (p << 16) | (q << 8) | full;
      case 4 -> (t << 16) | (p << 8) | full;
      default -> (full << 16) | (p << 8) | q;
    };
  }

  /** Converts an RGB value to {hue, saturation, value}, each in 0..1. */
  public static float[] rgbToHsv(int rgb) {
    float r = ((rgb >> 16) & 0xFF) / 255.0F;
    float g = ((rgb >> 8) & 0xFF) / 255.0F;
    float b = (rgb & 0xFF) / 255.0F;
    float max = Math.max(r, Math.max(g, b));
    float min = Math.min(r, Math.min(g, b));
    float delta = max - min;
    float hue = 0.0F;
    if (delta > 1.0e-6F) {
      if (max == r) {
        hue = ((g - b) / delta) % 6.0F;
      } else if (max == g) {
        hue = (b - r) / delta + 2.0F;
      } else {
        hue = (r - g) / delta + 4.0F;
      }
      hue /= 6.0F;
      if (hue < 0.0F) {
        hue += 1.0F;
      }
    }
    float sat = max <= 1.0e-6F ? 0.0F : delta / max;
    return new float[] {hue, sat, max};
  }

  private static int autoHsv(float h, float s, float v) {
    float sector = h * 6.0F;
    int i = (int) sector % 6;
    float f = sector - (int) sector;
    int p = (int) (v * (1 - s) * 255);
    int q = (int) (v * (1 - f * s) * 255);
    int t = (int) (v * (1 - (1 - f) * s) * 255);
    int full = (int) (v * 255);
    return switch (i) {
      case 0 -> (full << 16) | (t << 8) | p;
      case 1 -> (q << 16) | (full << 8) | p;
      case 2 -> (p << 16) | (full << 8) | t;
      case 3 -> (p << 16) | (q << 8) | full;
      case 4 -> (t << 16) | (p << 8) | full;
      default -> (full << 16) | (p << 8) | q;
    };
  }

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
        Integer color = null;
        if (row.has("color") && row.get("color").isJsonPrimitive()) {
          JsonElement value = row.get("color");
          color = value.getAsJsonPrimitive().isNumber()
              ? value.getAsInt() & 0xFFFFFF : parseColor(value.getAsString());
        }
        buttons.add(new Button(id, label, command, teleport, icon, packIcon, color));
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
        if (b.color() != null) {
          row.addProperty("color", formatColor(b.color()));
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
