package com.openorigins.client.gesture;

/** Carries the detected gesture part on the item display render state. */
public interface GestureRenderStateExt {
  GestureRenderHelper.GestureData openorigins$getGesture();

  void openorigins$setGesture(GestureRenderHelper.GestureData data);
}
