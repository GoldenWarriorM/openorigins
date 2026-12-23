package com.openorigins.client.mixin;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import com.openorigins.client.util.HelmetCosmeticTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the vanilla helmet tooltip while the slot shows the cosmetic. */
@Mixin(SlotWidget.class)
public abstract class HelmetCosmeticTooltipMixin {
  @Shadow
  public abstract Slot slot();

  @Inject(method = "extractTooltipForNextRenderPass", at = @At("HEAD"), cancellable = true,
      require = 0)
  private void openorigins$hideWipedTooltip(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    Slot slot = this.slot();
    if (slot == null || slot.index != 5) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return;
    }
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.HELMET_COSMETIC_SLOT)
        || !ConnectionUtil.isConnected() || !(mc.gui.screen() instanceof InventoryScreen)) {
      return;
    }
    ItemStack worn = slot.getItem();
    if (worn.isEmpty()) {
      return;
    }
    HelmetCosmeticTracker.resolvePending();
    HelmetCosmeticTracker.offerReal(worn);
    String id = BuiltInRegistries.ITEM.getKey(worn.getItem()).toString();
    if (HelmetCosmeticTracker.isCosmetic(worn) || id.equals("minecraft:firework_star")) {
      ci.cancel();
    }
  }
}
