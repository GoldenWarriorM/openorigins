package com.openorigins.client.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * The server pack's pictures offered for radial buttons.
 *
 * <p>Badges come first: they are a few hundred small square icons, which is
 * exactly what a round button needs. Everything else is a hand-picked set of
 * folders whose art also reads well at button size.
 *
 * <p>The list is read from the loaded packs at runtime; the bundled
 * {@code radial_pack_icons.txt} holds the same paths for the packs whose
 * listing API this client cannot call (26.3 replaced the predicate argument),
 * so the grid is never empty just because the version differs. Only paths are
 * bundled — every pixel is read from the player's own packs.
 */
public final class RadialPackIcons {
  private RadialPackIcons() {}

  /** Override value marking a pack picture instead of a file in the icon folder. */
  public static final String PACK_PREFIX = "pack:";

  public static boolean isPack(String value) {
    return value != null && value.startsWith(PACK_PREFIX);
  }

  /** The pack path inside an override value, or null for user files. */
  public static String packPath(String value) {
    return isPack(value) ? value.substring(PACK_PREFIX.length()) : null;
  }

  public static String packValue(String path) {
    return PACK_PREFIX + path;
  }

  /** Badge pictures, then the other pack folders worth offering. */
  private static final String[] BADGE_DIRS = {
      "textures/custom/ui/badge_icons/challenges",
      "textures/custom/ui/badge_icons/discovery",
      "textures/custom/ui/badge_icons/progress",
      "textures/custom/ui/badge_icons",
  };

  /** Screen furniture: buttons, navigation, portraits, panels. */
  private static final String[] MENU_DIRS = {
      "textures/custom_ui/transport_menu",
      "textures/custom_ui/transport_realms_menu",
      "textures/custom_ui/menus/navigation",
      "textures/custom_ui/dialogue",
      "textures/custom_ui/crates",
      "textures/custom_ui/badges",
      "textures/custom/ui/homes",
      "textures/custom/ui/badges",
  };

  /** Item and decoration art: reads as a small object on a button. */
  private static final String[] ITEM_DIRS = {
      "textures/custom/misc_items",
      "textures/custom/decorations",
  };

  /** One titled block of the picker. */
  public record Section(String titleKey, List<String> paths) {}

  /** The bundled fallback, loaded once. */
  private static List<String> bundledBadges;
  private static List<String> bundledMenus;
  private static List<String> bundledItems;

  /** Ordering matters: the first section is the one the user asked for. */
  public static List<Section> sections() {
    List<String> badges = collect(BADGE_DIRS);
    List<String> menus = collect(MENU_DIRS);
    List<String> items = collect(ITEM_DIRS);
    if (badges.isEmpty() && menus.isEmpty() && items.isEmpty()) {
      loadBundled();
      badges = bundledBadges;
      menus = bundledMenus;
      items = bundledItems;
    }
    // A picture listed in two blocks belongs to the earlier one only.
    menus = new ArrayList<>(menus);
    menus.removeAll(badges);
    items = new ArrayList<>(items);
    items.removeAll(badges);
    items.removeAll(menus);
    List<Section> out = new ArrayList<>(3);
    if (!badges.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_badges", badges));
    }
    if (!menus.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_menus", List.copyOf(menus)));
    }
    if (!items.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_items", List.copyOf(items)));
    }
    return out;
  }

  private static List<String> collect(String[] dirs) {
    java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
    for (String dir : dirs) {
      for (String path : ServerPackIcons.list(dir)) {
        seen.add(path);
      }
    }
    return List.copyOf(seen);
  }

  /** Reads {@code /radial_pack_icons.txt}: "badges N", "menus N", "items N". */
  private static synchronized void loadBundled() {
    if (bundledBadges != null) {
      return;
    }
    List<String> badges = new ArrayList<>();
    List<String> menus = new ArrayList<>();
    List<String> items = new ArrayList<>();
    try (InputStream in = RadialPackIcons.class.getResourceAsStream("/radial_pack_icons.txt")) {
      if (in != null) {
        String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        List<String> target = null;
        for (String raw : text.split("\n")) {
          String line = raw.strip();
          if (line.isEmpty() || line.startsWith("#")) {
            continue;
          }
          if (line.startsWith("badges ")) {
            target = badges;
            continue;
          }
          if (line.startsWith("menus ")) {
            target = menus;
            continue;
          }
          if (line.startsWith("items ")) {
            target = items;
            continue;
          }
          if (target != null) {
            target.add(line);
          }
        }
      }
    } catch (Throwable t) {
      DebugLog.warn("[radial] bundled pack icon list unreadable", t);
    }
    bundledBadges = List.copyOf(badges);
    bundledMenus = List.copyOf(menus);
    bundledItems = List.copyOf(items);
    DebugLog.info("[radial] bundled pack icons: {} badges, {} menus, {} items",
        badges.size(), menus.size(), items.size());
  }

  /**
   * Loads one pack picture for a button. Badge PNGs are 32x32 sheets of four
   * 16x16 states (completed, completed bare, alternate, empty); only the
   * completed one in the top-left corner is a usable icon.
   */
  public static java.util.Optional<ServerPackIcons.LoadedIcon> icon(String packPath) {
    if (packPath == null || packPath.isBlank()) {
      return java.util.Optional.empty();
    }
    if (isBadgeSheet(packPath)) {
      return ServerPackIcons.get(packPath, 0, 0, 16, 16);
    }
    return ServerPackIcons.get(packPath);
  }

  public static boolean isBadgeSheet(String packPath) {
    return packPath != null && packPath.contains("/badge_icons/");
  }

  /**
   * Draws a pack picture centred in a square box, keeping its own shape: the
   * pack mixes 16x16 items with tall thin strips and wide panels, and
   * stretching them all into the square read as "squashed".
   */
  public static void drawFitted(
      net.minecraft.client.gui.GuiGraphicsExtractor graphics, String packPath, int x, int y,
      int box) {
    java.util.Optional<ServerPackIcons.LoadedIcon> loaded = icon(packPath);
    if (loaded.isEmpty()) {
      return;
    }
    ServerPackIcons.LoadedIcon li = loaded.get();
    float aspect = li.width() / (float) Math.max(1, li.height());
    int dw = box;
    int dh = box;
    if (aspect >= 1.0F) {
      dh = Math.max(1, Math.round(box / aspect));
    } else {
      dw = Math.max(1, Math.round(box * aspect));
    }
    VersionCompat.blitFull(graphics, li.textureId(), x + (box - dw) / 2,
        y + (box - dh) / 2, 0.0F, 0.0F, dw, dh, li.width(), li.height(), li.width(),
        li.height());
  }

  /**
   * Pictures the player marked useless in the picker. Marking never touches the
   * pack and never hides anything for good: the cell keeps its place in the grid
   * with a red cross, so a second right-click undoes the mark. The list survives
   * restarts in {@code config/openorigins_radial_marked_icons.json}.
   */
  private static final LinkedHashSet<String> MARKED = new LinkedHashSet<>();
  private static boolean markedLoaded;

  public static synchronized boolean isMarked(String path) {
    ensureMarked();
    return path != null && MARKED.contains(path);
  }

  public static synchronized int markedCount() {
    ensureMarked();
    return MARKED.size();
  }

  public static synchronized List<String> markedPaths() {
    ensureMarked();
    return List.copyOf(MARKED);
  }

  /** Marks a picture, or clears the mark. Returns true when it is marked now. */
  public static synchronized boolean toggleMarked(String path) {
    ensureMarked();
    if (path == null || path.isBlank()) {
      return false;
    }
    boolean marked;
    if (MARKED.remove(path)) {
      marked = false;
    } else {
      MARKED.add(path);
      marked = true;
    }
    writeMarked();
    return marked;
  }

  private static Path markedFile() {
    return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
        .resolve("openorigins_radial_marked_icons.json");
  }

  /** Older builds kept the same paths under a "hidden" file name. */
  private static Path legacyFile() {
    return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
        .resolve("openorigins_radial_hidden_icons.json");
  }

  private static void ensureMarked() {
    if (markedLoaded) {
      return;
    }
    markedLoaded = true;
    Path path = markedFile();
    if (!Files.isRegularFile(path)) {
      path = legacyFile();
    }
    if (!Files.isRegularFile(path)) {
      return;
    }
    try {
      JsonElement root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
      if (!root.isJsonArray()) {
        return;
      }
      for (JsonElement element : root.getAsJsonArray()) {
        if (element.isJsonPrimitive()) {
          MARKED.add(element.getAsString());
        }
      }
      DebugLog.info("[radial] {} marked pack icons", MARKED.size());
    } catch (Throwable t) {
      DebugLog.warn("[radial] marked pack icon list unreadable, starting empty", t);
      MARKED.clear();
    }
  }

  private static void writeMarked() {
    try {
      JsonArray array = new JsonArray();
      for (String path : MARKED) {
        array.add(path);
      }
      Path path = markedFile();
      Files.createDirectories(path.getParent());
      Files.writeString(path, array.toString(), StandardCharsets.UTF_8);
    } catch (Throwable t) {
      DebugLog.warn("[radial] marked pack icon list save failed", t);
    }
  }

  /** Readable row label: file name without extension, underscores to spaces. */
  public static String label(String path) {
    if (path == null) {
      return "";
    }
    String name = path.substring(path.lastIndexOf('/') + 1);
    if (name.toLowerCase(Locale.ROOT).endsWith(".png")) {
      name = name.substring(0, name.length() - 4);
    }
    String category = "";
    int cut = path.lastIndexOf("/badge_icons/");
    if (cut >= 0) {
      String rest = path.substring(cut + "/badge_icons/".length());
      int slash = rest.indexOf('/');
      if (slash > 0) {
        category = rest.substring(0, slash);
      }
    }
    String text = name.replace('_', ' ');
    return category.isEmpty() ? text : text + " (" + category + ")";
  }
}
