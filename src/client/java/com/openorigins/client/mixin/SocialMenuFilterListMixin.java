package com.openorigins.client.mixin;

import com.mojang.authlib.GameProfile;
import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import com.openorigins.client.util.PlayerFilterHelper;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.screens.social.SocialInteractionsPlayerList;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.ChatLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keeps recently seen pseudo-players out of the social interactions menu. */
@Mixin(SocialInteractionsPlayerList.class)
public abstract class SocialMenuFilterListMixin {
  @Redirect(
      method = "countAllPlayersExceptMe",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getOnlinePlayerIds()Ljava/util/Collection;"),
      require = 0)
  private Collection<UUID> openorigins$filterCountIds(ClientPacketListener listener) {
    Collection<UUID> ids = listener.getOnlinePlayerIds();
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.SOCIAL_MENU_FILTER)
        || !ConnectionUtil.isConnected()) {
      return ids;
    }
    return ids.stream()
        .filter(id -> PlayerFilterHelper.isRealPlayer(listener.getPlayerInfo(id)))
        .toList();
  }

  @Redirect(
      method = "countAllPlayersExceptMe",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getSeenPlayers()Ljava/util/Map;"),
      require = 0)
  private Map<UUID, PlayerInfo> openorigins$filterCountSeen(ClientPacketListener listener) {
    Map<UUID, PlayerInfo> seen = listener.getSeenPlayers();
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.SOCIAL_MENU_FILTER)
        || !ConnectionUtil.isConnected()) {
      return seen;
    }
    Map<UUID, PlayerInfo> filtered = new LinkedHashMap<>();
    seen.forEach((id, info) -> {
      if (PlayerFilterHelper.isRealPlayer(info)) {
        filtered.put(id, info);
      }
    });
    return filtered;
  }

  @Redirect(
      method = "addSeenPlayers",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;getSeenPlayers()Ljava/util/Map;"),
      require = 0)
  private Map<UUID, PlayerInfo> openorigins$filterSeenPlayers(ClientPacketListener listener) {
    Map<UUID, PlayerInfo> seen = listener.getSeenPlayers();
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.SOCIAL_MENU_FILTER)
        || !ConnectionUtil.isConnected()) {
      return seen;
    }
    Map<UUID, PlayerInfo> filtered = new LinkedHashMap<>();
    seen.forEach((id, info) -> {
      if (PlayerFilterHelper.isRealPlayer(info)) {
        filtered.put(id, info);
      }
    });
    return filtered;
  }

  @Redirect(
      method = "updatePlayersFromChatLog",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/gui/screens/social/SocialInteractionsPlayerList;collectProfilesFromChatLog(Lnet/minecraft/client/multiplayer/chat/ChatLog;)Ljava/util/Map;"),
      require = 0)
  private Map<UUID, GameProfile> openorigins$filterChatLogPlayers(ChatLog chatLog) {
    return openorigins$filterProfiles(
        SocialInteractionsPlayerList.collectProfilesFromChatLog(chatLog));
  }

  @Redirect(
      method = "countAllPlayersExceptMe",
      at = @At(
          value = "INVOKE",
          target = "Lnet/minecraft/client/gui/screens/social/SocialInteractionsPlayerList;collectProfilesFromChatLog(Lnet/minecraft/client/multiplayer/chat/ChatLog;)Ljava/util/Map;"),
      require = 0)
  private Map<UUID, GameProfile> openorigins$filterChatLogCount(ChatLog chatLog) {
    return openorigins$filterProfiles(
        SocialInteractionsPlayerList.collectProfilesFromChatLog(chatLog));
  }

  private static Map<UUID, GameProfile> openorigins$filterProfiles(
      Map<UUID, GameProfile> profiles) {
    if (!OpenOriginsConfig.getInstance().isEnabled(OriginFeature.SOCIAL_MENU_FILTER)
        || !ConnectionUtil.isConnected()) {
      return profiles;
    }
    Map<UUID, GameProfile> filtered = new LinkedHashMap<>();
    profiles.forEach((id, profile) -> {
      if (PlayerFilterHelper.isRealProfile(profile)) {
        filtered.put(id, profile);
      }
    });
    return filtered;
  }
}
