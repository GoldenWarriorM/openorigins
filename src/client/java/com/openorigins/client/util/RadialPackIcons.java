package com.openorigins.client.util;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * The server pack's pictures offered for radial buttons.
 *
 * <p>Badges come first: they are a few hundred small square icons, which is
 * exactly what a round button needs. Everything else is a hand-picked set of
 * folders whose art also reads well at button size. The paths are looked up in
 * the packs at runtime and only the visible pixels are used, so nothing from
 * the server pack is redistributed with the mod.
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

  /** Ordering matters: the first section is the one the user asked for. */
  public static List<Section> sections() {
    List<String> badges = collect(BADGE_DIRS);
    List<String> extras = collect(EXTRA_DIRS);
    // A picture listed in both places belongs to the badge block only.
    extras.removeAll(badges);
    List<Section> out = new ArrayList<>(2);
    if (!badges.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_badges", badges));
    }
    if (!extras.isEmpty()) {
      out.add(new Section("menu.openorigins.icon_picker.pack_more", extras));
    }
    return out;
  }

  private static List<String> collect(String[] dirs) {
    LinkedHashSet<String> seen = new LinkedHashSet<>();
    for (String dir : dirs) {
      for (String path : ServerPackIcons.list(dir)) {
        seen.add(path);
      }
    }
    return List.copyOf(seen);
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
