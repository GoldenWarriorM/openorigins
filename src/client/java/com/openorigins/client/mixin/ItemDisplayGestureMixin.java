package com.openorigins.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import com.openorigins.client.gesture.GestureRenderHelper;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.DisplayRenderer.ItemDisplayRenderer;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.world.entity.Display.ItemDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws Origin Realms gestures as native skinned body parts instead of head items. */
@Mixin(ItemDisplayRenderer.class)
public abstract class ItemDisplayGestureMixin {
  private static boolean openorigins$active() {
    return OpenOriginsConfig.getInstance().isEnabled(OriginFeature.GESTURE_COMPATIBILITY)
        && ConnectionUtil.isConnected();
  }

  @Inject(
      method = "extractRenderState(Lnet/minecraft/world/entity/Display$ItemDisplay;Lnet/minecraft/client/renderer/entity/state/ItemDisplayEntityRenderState;F)V",
      at = @At("TAIL"),
      require = 0)
  private void openorigins$extractGesture(ItemDisplay display, ItemDisplayEntityRenderState state,
      float partialTick, CallbackInfo ci) {
    if (openorigins$active()) {
      GestureRenderHelper.extract(display, state);
    }
  }

  @Inject(method = "submitInner", at = @At("HEAD"), cancellable = true, require = 0)
  private void openorigins$submitGesture(ItemDisplayEntityRenderState state, PoseStack poseStack,
      SubmitNodeCollector collector, int packedLight, float interpolationProgress, CallbackInfo ci) {
    if (openorigins$active() && !GestureRenderHelper.submit(state, poseStack, collector, packedLight)) {
      ci.cancel();
    }
  }
}
