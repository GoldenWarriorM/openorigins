package com.openorigins.client.mixin;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.sdl.SDLKeyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 26.4 indexes the SDL key-state buffer without a bounds check: any stale or
 * foreign binding (or a not-yet-ready buffer) crashes the game on join
 * (KeyMapping.setAll). Out-of-range reads report false instead.
 */
@Mixin(com.mojang.blaze3d.platform.InputConstants.class)
public abstract class KeyStateGuardMixin {
  private static final Set<Integer> LOGGED =
      Collections.newSetFromMap(new ConcurrentHashMap<>());

  @Inject(method = "isKeyDown(I)Z", at = @At("HEAD"), cancellable = true)
  private static void openorigins$guardKeyState(int code, CallbackInfoReturnable<Boolean> cir) {
    ByteBuffer buf = SDLKeyboard.SDL_GetKeyboardState();
    if (buf == null) {
      return;
    }
    int limit = buf.limit();
    if (code < 0 || code >= limit) {
      if (LOGGED.add(code)) {
        com.openorigins.client.util.DebugLog.info("[keyguard] OOB key read: {} (limit {})",
            code, limit);
      }
      cir.setReturnValue(false);
    }
  }
}
