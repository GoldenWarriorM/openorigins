package com.openorigins.client.util;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Method;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Calls {@code SubmitNodeCollector.submitModel}. 26.2 requires a trailing
 * {@code CrumblingOverlay} argument, 26.3+ dropped it, so the overload is picked
 * at runtime instead of being linked at compile time.
 */
public final class RenderCompat {
  private static Method submitModel;
  private static Class<?> resolvedFor;

  private RenderCompat() {}

  @SuppressWarnings({"rawtypes", "unchecked"})
  public static void submitModel(SubmitNodeCollector collector, Model<?> model, Object state,
      PoseStack poseStack, RenderType renderType, int packedLight, int packedOverlay, int outlineColor) {
    Method method = resolve(collector.getClass());
    Object[] args;
    if (method.getParameterCount() == 7) {
      args = new Object[] {model, state, poseStack, renderType, packedLight, packedOverlay, outlineColor};
    } else {
      args = new Object[] {model, state, poseStack, renderType, packedLight, packedOverlay, outlineColor, null};
    }
    try {
      method.invoke(collector, args);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("submitModel failed", e);
    }
  }

  private static synchronized Method resolve(Class<?> impl) {
    if (submitModel != null && resolvedFor == impl) {
      return submitModel;
    }
    for (Method method : impl.getMethods()) {
      if (!method.getName().equals("submitModel")) {
        continue;
      }
      Class<?>[] params = method.getParameterTypes();
      if (params.length != 7 && params.length != 8) {
        continue;
      }
      if (params[0] != Model.class || params[1] != Object.class
          || params[2] != PoseStack.class || params[3] != RenderType.class) {
        continue;
      }
      submitModel = method;
      resolvedFor = impl;
      return method;
    }
    throw new IllegalStateException("no submitModel overload on " + impl.getName());
  }
}
