package com.openorigins.client.mixin;

import com.openorigins.client.util.BackgroundMenu;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Records player right-clicks on blocks. The container such a click opens is
 * the user's, and a background fetch sent in the same tick races it: the server
 * answers the command and the clicked container never opens.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class BlockInteractMixin {
  @Inject(
      method = "useItemOn(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
      at = @At("HEAD"), require = 0)
  private void openorigins$noteBlockInteraction(LocalPlayer player, InteractionHand hand,
      BlockHitResult hitResult, CallbackInfoReturnable<InteractionResult> cir) {
    try {
      BackgroundMenu.noteBlockInteraction();
    } catch (Throwable ignored) {
    }
  }
}
