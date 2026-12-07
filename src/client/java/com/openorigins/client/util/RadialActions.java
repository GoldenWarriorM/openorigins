package com.openorigins.client.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Everything the radial transport menu can show. Built-in buttons are fixed;
 * the player adds custom ones (any square PNG, any command) and may replace the
 * picture of a built-in one, which Reset restores.
 */
public final class RadialActions {
  private RadialActions() {}

  /**
   * @param labelKey   translation key for a built-in button, null for a custom one
   * @param label      the player's own name, null for a built-in button
   * @param isTeleport true when the command only moves the player; false when
   *                   it makes the server open a chest UI
   * @param iconFile   PNG from {@link UserIcons#folder()} replacing the picture,
   *                   or null for the pack's own texture
   * @param tile       one tile of a sprite sheet ({x, y, w, h}) or null for the
   *                   whole texture
   * @param overlay    small badge drawn in the corner of the icon, or null
   */
  public record Action(String id, String labelKey, String label, String command,
      boolean isTeleport, String packPath, String iconFile, int yOff, int rgb, int[] tile,
      String overlayPath, boolean custom) {

    /** Name shown under the icon and in the catalog. */
    public Component title() {
      if (this.labelKey != null) {
        return Component.translatable(this.labelKey);
      }
      return Component.literal(this.label != null && !this.label.isBlank() ? this.label : this.id);
    }

    public boolean hasUserIcon() {
      return this.iconFile != null && !this.iconFile.isBlank();
    }
  }

  /** Deterministic order: the editor lists these top to bottom. */
  private static final List<Action> BUILT_IN = List.of(
      new Action("auction", "menu.openorigins.teleport.auction", null, "ah", false,
          "textures/custom_ui/dialogue/auctioneer.png", null, 0, 0xFFC61A, null, null, false),
      new Action("realm", "menu.openorigins.teleport.realm_menu", null, "realm", false,
          "textures/custom_ui/transport_menu/button_homes.png", null, 16, 0x5FB2FF, null,
          "textures/custom_ui/transport_realms_menu/button_settings.png", false),
      new Action("badges", "menu.openorigins.teleport.badges", null, "badges", false,
          "textures/custom/ui/badge_icons/challenges/badges_3.png", null, 0, 0xE0A63C,
          new int[] {0, 0, 16, 16}, null, false),
      new Action("wardrobe", "menu.openorigins.teleport.wardrobe", null, "wardrobe", false,
          "textures/custom/ui/badge_icons/challenges/cosmetics_3.png", null, 0, 0x5AD3C4,
          new int[] {0, 0, 16, 16}, null, false),
      new Action("realm_tp", "menu.openorigins.teleport.realm", null, "realm tp", true,
          "textures/custom_ui/transport_menu/button_homes.png", null, 16, 0xA972FF, null, null,
          false),
      new Action("spawn", "menu.openorigins.teleport.spawn", null, "spawn", true,
          "textures/custom_ui/transport_menu/button_origin_isles.png", null, 16, 0xFF4A3F, null,
          null, false));

  /** Built-in buttons plus the player's own, each with its current icon. */
  public static List<Action> all() {
    List<Action> out = new ArrayList<>(BUILT_IN.size() + 4);
    for (Action base : BUILT_IN) {
      String icon = RadialCustom.iconOf(base.id());
      if (icon == null) {
        out.add(base);
        continue;
      }
      // An override is either one of the pack's own pictures ("pack:...") or a
      // file from the player's icon folder.
      String pack = RadialPackIcons.packPath(icon);
      out.add(new Action(base.id(), base.labelKey(), base.label(), base.command(),
          base.isTeleport(), pack != null ? pack : base.packPath(), pack != null ? null : icon,
          base.yOff(), base.rgb(), base.tile(), base.overlayPath(), false));
    }
    for (RadialCustom.Button custom : RadialCustom.buttons()) {
      out.add(new Action(custom.id(), null, custom.label(), custom.command(), custom.teleport(),
          custom.packIcon(), custom.icon(), 0, colorOf(custom.id()), null, null, true));
    }
    return out;
  }

  /** Only the built-in catalog, for "is this id mine" questions. */
  public static List<Action> builtIn() {
    return BUILT_IN;
  }

  /** The pack's own definition of a built-in button, ignoring icon overrides. */
  public static Action builtInById(String id) {
    for (Action action : BUILT_IN) {
      if (action.id().equals(id)) {
        return action;
      }
    }
    return null;
  }

  public static Action byId(String id) {
    for (Action action : all()) {
      if (action.id().equals(id)) {
        return action;
      }
    }
    return null;
  }

  /** Stable colour per custom id, so its sector is the same on every run. */
  private static int colorOf(String id) {
    int hash = 0;
    for (int i = 0; i < id.length(); i++) {
      hash = hash * 31 + id.charAt(i);
    }
    return hsv(Math.abs(hash % 360) / 360.0F, 0.55F, 1.0F);
  }

  private static int hsv(float h, float s, float v) {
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
}
