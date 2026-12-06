package com.openorigins.client.util;

import java.util.List;

/**
 * Everything the radial transport menu can show. The catalog is fixed on
 * purpose: the editor only picks which actions are placed and at what angle,
 * so a saved layout can never point at something the client cannot run.
 */
public final class RadialActions {
  private RadialActions() {}

  /**
   * @param isTeleport true when the command only moves the player; false when
   *                   it makes the server open a chest UI
   * @param id         stable key used by the saved layout
   * @param tile       one tile of a sprite sheet ({x, y, w, h}) or null for the
   *                   whole texture
   * @param overlay    small badge drawn in the corner of the icon, or null
   */
  public record Action(String id, String labelKey, String command, boolean isTeleport,
      String packPath, int yOff, int rgb, int[] tile, String overlayPath) {
    public Action(String id, String labelKey, String command, boolean isTeleport,
        String packPath, int yOff, int rgb) {
      this(id, labelKey, command, isTeleport, packPath, yOff, rgb, null, null);
    }
  }

  /** Deterministic order: the editor lists these top to bottom. */
  private static final List<Action> ALL = List.of(
      new Action("auction", "menu.openorigins.teleport.auction", "ah", false,
          "textures/custom_ui/dialogue/auctioneer.png", 0, 0xFFC61A),
      new Action("realm", "menu.openorigins.teleport.realm_menu", "realm", false,
          "textures/custom_ui/transport_menu/button_homes.png", 16, 0x5FB2FF, null,
          "textures/custom_ui/transport_realms_menu/button_settings.png"),
      new Action("badges", "menu.openorigins.teleport.badges", "badges", false,
          "textures/custom/ui/badge_icons/challenges/badges_3.png", 0, 0xE0A63C,
          new int[] {0, 0, 16, 16}, null),
      new Action("wardrobe", "menu.openorigins.teleport.wardrobe", "wardrobe", false,
          "textures/custom/ui/badge_icons/challenges/cosmetics_3.png", 0, 0x5AD3C4,
          new int[] {0, 0, 16, 16}, null),
      new Action("realm_tp", "menu.openorigins.teleport.realm", "realm tp", true,
          "textures/custom_ui/transport_menu/button_homes.png", 16, 0xA972FF),
      new Action("spawn", "menu.openorigins.teleport.spawn", "spawn", true,
          "textures/custom_ui/transport_menu/button_origin_isles.png", 16, 0xFF4A3F));

  public static List<Action> all() {
    return ALL;
  }

  public static Action byId(String id) {
    for (Action action : ALL) {
      if (action.id().equals(id)) {
        return action;
      }
    }
    return null;
  }
}
