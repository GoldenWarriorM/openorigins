package com.openorigins.client.mixin;

import com.openorigins.client.util.CutsceneUtil;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freezes mouse look during cutscenes (spectator mode or pumpkin camera). */
@Mixin(MouseHandler.class)
public abstract class CutsceneMouseMixin {
  @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"), cancellable = true, require = 0)
  private void openorigins$freezeMouse(CallbackInfo ci) {
    if (CutsceneUtil.isActive()) {
      ci.cancel();
    }
  }
}
