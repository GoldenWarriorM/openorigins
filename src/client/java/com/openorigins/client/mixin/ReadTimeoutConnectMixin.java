package com.openorigins.client.mixin;

import com.openorigins.client.OpenOriginsConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * The client connection puts its read timeout inside the anonymous channel
 * initializer of Connection.connect, not in Connection itself. Patch that copy
 * so a slow server switch does not end with "Timed out" after 30 seconds.
 */
@Mixin(targets = "net.minecraft.network.Connection$1")
public abstract class ReadTimeoutConnectMixin {
  @ModifyConstant(method = "initChannel", constant = @Constant(intValue = 30))
  private int openorigins$readTimeoutSeconds(int seconds) {
    return OpenOriginsConfig.getInstance().getReadTimeoutSeconds();
  }
}
