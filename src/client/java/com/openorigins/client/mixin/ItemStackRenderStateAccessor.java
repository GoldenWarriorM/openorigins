package com.openorigins.client.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState.LayerRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
public interface ItemStackRenderStateAccessor {
  @Accessor("layers")
  LayerRenderState[] openorigins$getLayers();

  @Accessor("activeLayerCount")
  int openorigins$getActiveLayerCount();

  @Accessor("displayContext")
  ItemDisplayContext openorigins$getDisplayContext();
}
