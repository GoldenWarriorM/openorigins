package com.openorigins.client.util;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;

/** Cutscene detection shared by the FOV and mouse-lock mixins. */
public final class CutsceneUtil {
  private CutsceneUtil() {}

  /**
   * The server plays cutscenes by putting a carved pumpkin on the player's head
   * (and briefly switching them to spectator), so both cases count as a cutscene.
   */
  public static boolean isActive() {
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.CUTSCENE_ENHANCEMENTS)) {
      return false;
    }
    if (!ConnectionUtil.isConnected()) {
      return false;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return false;
    }
    return mc.player.isSpectator()
        || mc.player.getItemBySlot(EquipmentSlot.HEAD).getItem() == Items.CARVED_PUMPKIN;
  }
}
