package com.openorigins.client.mixin;

import com.openorigins.client.util.DebugLog;
import net.fabricmc.fabric.impl.networking.AbstractChanneledNetworkAddon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fabric API reads the negotiated common packet version as soon as the server sends its
 * channel register packet. On a proxy backend switch (Origin Realms realm teleport) that
 * register packet can arrive before the version packet, and Fabric then aborts the
 * connection with "Not yet negotiated common packet version".
 * Version 1 is the only common version, so an unset negotiation is treated as version 1.
 */
@Mixin(AbstractChanneledNetworkAddon.class)
public abstract class CommonPacketVersionMixin {
  @Shadow protected int commonVersion;

  @Inject(method = "getNegotiatedVersion", at = @At("HEAD"))
  private void openorigins$assumeVersionOne(CallbackInfoReturnable<Integer> cir) {
    if (commonVersion == -1) {
      commonVersion = 1;
      DebugLog.warn("[OpenOrigins] common packet version was not negotiated, assuming 1");
    }
  }
}
