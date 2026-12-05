package com.openorigins.client.mixin;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import com.openorigins.client.util.PlayerFilterHelper;
import java.util.Collection;
import java.util.UUID;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops emoji entries and NPC pseudo-players from the social interactions menu. */
@Mixin(SocialInteractionsScreen.class)
public abstract class SocialMenuFilterScreenMixin {
  private static boolean openorigins$active() {
    return OpenOriginsConfig.getInstance().isEnabled(OriginFeature.SOCIAL_MENU_FILTER)
        && ConnectionUtil.isConnected();
  }

  @Redirect(
      method = "updateServerLabel",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getOnlinePlayers()Ljava/util/Collection;"),
      require = 0)
  private Collection<PlayerInfo> openorigins$filterOnlinePlayers(ClientPacketListener listener) {
    Collection<PlayerInfo> all = listener.getOnlinePlayers();
    if (!openorigins$active()) {
      return all;
    }
    return all.stream().filter(PlayerFilterHelper::isRealPlayer).toList();
  }

  @Redirect(
      method = "showPage",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getOnlinePlayerIds()Ljava/util/Collection;",
          ordinal = 0),
      require = 0)
  private Collection<UUID> openorigins$filterIdsFirst(ClientPacketListener listener) {
    return openorigins$filterIds(listener);
  }

  @Redirect(
      method = "showPage",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getOnlinePlayerIds()Ljava/util/Collection;",
          ordinal = 1),
      require = 0)
  private Collection<UUID> openorigins$filterIdsSecond(ClientPacketListener listener) {
    return openorigins$filterIds(listener);
  }

  private static Collection<UUID> openorigins$filterIds(ClientPacketListener listener) {
    Collection<UUID> ids = listener.getOnlinePlayerIds();
    if (!openorigins$active()) {
      return ids;
    }
    return ids.stream()
        .filter(id -> PlayerFilterHelper.isRealPlayer(listener.getPlayerInfo(id)))
        .toList();
  }

  @Inject(method = "onAddPlayer", at = @At("HEAD"), cancellable = true, require = 0)
  private void openorigins$filterAddPlayer(PlayerInfo info, CallbackInfo ci) {
    if (openorigins$active() && !PlayerFilterHelper.isRealPlayer(info)) {
      ci.cancel();
    }
  }
}
