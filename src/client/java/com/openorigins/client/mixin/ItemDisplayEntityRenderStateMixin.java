package com.openorigins.client.mixin;

import com.openorigins.client.gesture.GestureRenderHelper;
import com.openorigins.client.gesture.GestureRenderStateExt;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemDisplayEntityRenderState.class)
public abstract class ItemDisplayEntityRenderStateMixin implements GestureRenderStateExt {
  @Unique
  @Nullable
  private GestureRenderHelper.GestureData openoriginsGesture;

  @Override
  public GestureRenderHelper.GestureData openorigins$getGesture() {
    return this.openoriginsGesture;
  }

  @Override
  public void openorigins$setGesture(GestureRenderHelper.GestureData data) {
    this.openoriginsGesture = data;
  }
}
