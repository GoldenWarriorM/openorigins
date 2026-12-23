package com.openorigins.client.util;

import java.util.UUID;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Recognises Origin Realms pseudo-players that must not show up in the social
 * interactions menu: emoji placeholders (names starting with ':'), the Herobrine
 * entry and the camera actor used during gestures.
 */
public final class PlayerFilterHelper {
  private static final UUID GESTURE_CAMERA = UUID.fromString("9548cddb-4615-4c12-a192-f9289e1cdf42");

  private PlayerFilterHelper() {}

  /** True when the entry should stay visible; unknown entries are kept. */
  public static boolean isRealPlayer(PlayerInfo info) {
    return info == null || isRealProfile(info.getProfile());
  }

  public static boolean isRealProfile(com.mojang.authlib.GameProfile profile) {
    if (profile == null) {
      return true;
    }
    if (GESTURE_CAMERA.equals(profile.id())) {
      return false;
    }
    return isRealName(profile.name());
  }

  public static boolean isRealName(String name) {
    return name != null && !name.startsWith(":") && !name.equals("Herobrine");
  }
}
