package com.openorigins.client.mixin;

import com.openorigins.client.util.DebugLog;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla answers a keep alive only when the render system is not frozen, and keeps the
 * answer waiting otherwise. Applying a large server resource pack freezes the client for
 * 20+ seconds, so the server sees no packet from us and kicks the player with "Timed out".
 * A keep alive is valid in both the configuration and the play phase, so answer it at once.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class KeepAliveFreezeMixin {
  @Shadow public abstract void send(Packet<?> packet);

  @Inject(method = "handleKeepAlive", at = @At("HEAD"), cancellable = true)
  private void openorigins$answerKeepAliveNow(ClientboundKeepAlivePacket packet, CallbackInfo ci) {
    this.send(new ServerboundKeepAlivePacket(packet.getId()));
    DebugLog.info("[OpenOrigins] keep alive answered while loading");
    ci.cancel();
  }
}
