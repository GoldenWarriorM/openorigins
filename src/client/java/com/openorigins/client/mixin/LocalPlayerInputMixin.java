package com.openorigins.client.mixin;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Lets the player keep walking with WASD while the server holds them for a gesture. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerInputMixin {
  @Shadow
  protected abstract boolean isControlledCamera();

  @Redirect(
      method = "applyInput",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isControlledCamera()Z"),
      require = 0)
  private boolean openorigins$allowGestureWalk(LocalPlayer self) {
    boolean current = this.isControlledCamera();
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.GESTURE_COMPATIBILITY)
        || !ConnectionUtil.isConnected()) {
      return current;
    }
    return current || self.isPassenger();
  }
}
