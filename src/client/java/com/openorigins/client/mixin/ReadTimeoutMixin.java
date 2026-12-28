package com.openorigins.client.mixin;

import com.openorigins.client.OpenOriginsConfig;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Vanilla drops a client connection when the server sends nothing for 30 seconds
 * ("Timed out"). Origin Realms moves the player between backend servers behind its
 * proxy, and a slow switch can stay quiet longer than that. Use the configured wait.
 */
@Mixin(Connection.class)
public abstract class ReadTimeoutMixin {
  @ModifyConstant(method = {"connect", "fromChannel"}, constant = @Constant(intValue = 30))
  private static int openorigins$readTimeoutSeconds(int seconds) {
    return OpenOriginsConfig.getInstance().getReadTimeoutSeconds();
  }
}
