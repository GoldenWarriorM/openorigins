package com.openorigins.client.mixin;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import com.openorigins.client.render.BackSwagLayer;
import com.openorigins.client.server.EntityData;
import com.openorigins.client.util.BackItemHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** addLayer/extract live on LivingEntityRenderer — mixin targets it, filters to avatars inside. */
@Mixin(LivingEntityRenderer.class)
public abstract class AvatarBackItemMixin {
  @Shadow
  protected abstract boolean addLayer(RenderLayer<?, ?> layer);

  @Inject(method = "<init>", at = @At("TAIL"), require = 0)
  private void openorigins$addBackSwagLayer(CallbackInfo ci) {
    if ((Object) this instanceof AvatarRenderer avatarRenderer) {
      this.addLayer(new BackSwagLayer(avatarRenderer));
    }
  }

  @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
  private void openorigins$extractBackItem(LivingEntity entity, LivingEntityRenderState state,
      float partialTick, CallbackInfo ci) {
    // Avatars cover players and the server's mannequin NPCs. The server sends
    // back-item packets for both, so both have to draw their cosmetic.
    if (!(entity instanceof Avatar avatar) || !(state instanceof AvatarRenderState avatarState)) {
      return;
    }
    BackItemHolder holder = (BackItemHolder) avatarState;
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.BACK_SWAG_SLOT)
        || !ConnectionUtil.isConnected()) {
      holder.openorigins$setBackItem(null);
      return;
    }
    ItemStack stack = EntityData.getBackItem(avatar.getId());
    if (stack == null || stack.isEmpty()) {
      holder.openorigins$setBackItem(null);
      return;
    }
    ItemStackRenderState itemState = new ItemStackRenderState();
    Minecraft.getInstance().getItemModelResolver()
        .updateForLiving(itemState, openorigins$asCosmetic(stack), ItemDisplayContext.HEAD, avatar);
    holder.openorigins$setBackItem(itemState);
  }

  /**
   * The server sends a stand-in (spawn egg) with no components at all; the pack
   * picks the cosmetic model off the {@code PublicBukkitValues.Cosmetic} marker,
   * so the stack has to be stamped before it reaches the item model resolver.
   * Tooltip-only components are hidden as well, as the client must not show them.
   */
  private static ItemStack openorigins$asCosmetic(ItemStack stack) {
    ItemStack render = stack.copy();
    net.minecraft.nbt.CompoundTag tag = render
        .getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
            net.minecraft.world.item.component.CustomData.EMPTY)
        .copyTag();
    net.minecraft.nbt.CompoundTag values = tag.getCompoundOrEmpty("PublicBukkitValues").copy();
    values.putBoolean("Cosmetic", true);
    tag.put("PublicBukkitValues", values);
    render.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
        net.minecraft.world.item.component.CustomData.of(tag));

    net.minecraft.world.item.component.TooltipDisplay display = render.getOrDefault(
        net.minecraft.core.component.DataComponents.TOOLTIP_DISPLAY,
        net.minecraft.world.item.component.TooltipDisplay.DEFAULT)
        .withHidden(net.minecraft.core.component.DataComponents.ENCHANTMENTS, true)
        .withHidden(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, true)
        .withHidden(net.minecraft.core.component.DataComponents.UNBREAKABLE, true)
        .withHidden(net.minecraft.core.component.DataComponents.DYED_COLOR, true)
        .withHidden(net.minecraft.core.component.DataComponents.FIREWORK_EXPLOSION, true);
    render.set(net.minecraft.core.component.DataComponents.TOOLTIP_DISPLAY, display);
    return render;
  }
}
