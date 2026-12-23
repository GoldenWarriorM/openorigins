package com.openorigins.client.util;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/** Calls {@code SubmitNodeCollector.submitModel} with the 26.4 argument list. */
public final class RenderCompat {
  private RenderCompat() {}

  @SuppressWarnings({"rawtypes", "unchecked"})
  public static void submitModel(SubmitNodeCollector collector, Model<?> model, Object state,
      PoseStack poseStack, RenderType renderType, int packedLight, int packedOverlay,
      int outlineColor) {
    collector.submitModel((Model) model, state, poseStack, renderType, packedLight,
        packedOverlay, outlineColor);
  }
}
