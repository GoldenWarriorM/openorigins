package com.openorigins.client.mixin;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chat tab-completion fixes on 26.2/26.3, where the suggestions still live on
 * ClientSuggestionProvider. 26.4 uses ClientSuggestionContext (AutoCompletionMixin).
 */
@Mixin(targets = "net.minecraft.client.multiplayer.ClientSuggestionProvider")
public abstract class AutoCompletionLegacyMixin {
  @Inject(method = "getOnlinePlayerNames", at = @At("RETURN"), cancellable = true, require = 0)
  private void openorigins$filterNames(CallbackInfoReturnable<Collection<String>> cir) {
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.AUTO_COMPLETION_ENHANCEMENTS)
        || !ConnectionUtil.isConnected()) {
      return;
    }
    Collection<String> names = cir.getReturnValue();
    if (names == null || names.isEmpty()) {
      return;
    }
    if (!(Minecraft.getInstance().gui.screen() instanceof ChatScreen chat)) {
      return;
    }
    String text = ((ChatScreenAccessor) chat).openorigins$input().getValue();
    String[] parts = text.split(" ");
    String word = parts.length > 0 ? parts[parts.length - 1] : "";
    if (!text.endsWith(" ")) {
      if (word.startsWith("@")) {
        cir.setReturnValue(
            names.stream().filter(s -> !s.startsWith(":")).map(s -> "@" + s).toList());
        return;
      }
      if (word.startsWith(":")) {
        cir.setReturnValue(names.stream().filter(s -> s.startsWith(":")).toList());
        return;
      }
    }
    cir.setReturnValue(names.stream().filter(s -> !s.startsWith(":")).toList());
  }
}
