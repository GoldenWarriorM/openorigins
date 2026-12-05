package com.openorigins.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.openorigins.client.util.CutsceneUtil;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Locks FOV to 70 during cutscenes (spectator mode or pumpkin camera) for fine tuning. */
@Mixin(Camera.class)
public abstract class CutsceneFovMixin {
  @ModifyReturnValue(method = "getFov", at = @At("RETURN"), require = 0)
  private float openorigins$cutsceneFov(float original) {
    return CutsceneUtil.isActive() ? 70.0F : original;
  }
}
