package com.openorigins.client.util;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

  private static final String[] EXTRA_DIRS = {
      "textures/custom_ui/transport_menu",
      "textures/custom_ui/transport_realms_menu",
      "textures/custom_ui/menus/navigation",
      "textures/custom_ui/dialogue",
      "textures/custom_ui/crates",
      "textures/custom_ui/badges",
      "textures/custom/ui/homes",
      "textures/custom/ui/badges",
      "textures/custom/misc_items",
      "textures/custom/decorations",
  };

  /** One titled block of the picker. */
  public record Section(String titleKey, List<String> paths) {}

  /** The bundled fallback, loaded once. */
  private static List<String> bundledBadges;
  private static List<String> bundledExtras;

  /** Ordering matters: the first section is the one the user asked for. */
  public static List<Section> sections() {
    List<String> badges = collect(BADGE_DIRS);
    List<String> extras = collect(EXTRA_DIRS);
    if (badges.isEmpty() && extras.isEmpty()) {
      loadBundled();
      badges = bundledBadges == null ? List.of() : bundledBadges;
      extras = bundledExtras == null ? List.of() : bundledExtras;
    }
    // A picture listed in both places belongs to the badge block only.
    extras = new ArrayList<>(extras);
    extras.removeAll(badges);
    List<Section> out = new ArrayList<>(2);
    if (!badges.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_badges", badges));
    }
    if (!extras.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_more", List.copyOf(extras)));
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

  /** Reads {@code /radial_pack_icons.txt}: "badges N" and "more N" blocks. */
  private static synchronized void loadBundled() {
    if (bundledBadges != null) {
      return;
    }
    List<String> badges = new ArrayList<>();
    List<String> extras = new ArrayList<>();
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
          if (line.startsWith("more ")) {
            target = extras;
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
    bundledExtras = List.copyOf(extras);
    DebugLog.info("[radial] bundled pack icons: {} badges, {} others", badges.size(),
        extras.size());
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
