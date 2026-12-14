package com.openorigins.client.util;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;

/**
 * Silent server-menu fetch for home details: opens {@code /homes}, captures
 * lore via container packets, then returns to the requesting screen.
 */
public final class HomeFetch {
  private HomeFetch() {}

  private static boolean refetchRequested;
  private static boolean layoutFetchTried;
  private static final Set<String> TRIED =
      Collections.newSetFromMap(new ConcurrentHashMap<>());

  public static void start() {
    if (!BackgroundMenu.tryArm("homes")) {
      return;
    }
    lastFetchMs = System.currentTimeMillis();
  }

  private static volatile long lastFetchMs;

  /** Background refresh if data missing or older than a minute. */
  public static void ensureFresh() {
    if (BackgroundMenu.isArmed()) {
      return;
    }
    if (HomeInfoCache.layout().isEmpty()
        || System.currentTimeMillis() - lastFetchMs > 60000L) {
      start();
    }
  }

  /** Makes the next ensureFresh() re-fetch even if data is brand new. */
  public static void forceRefresh() {
    lastFetchMs = 0L;
  }

  /**
   * Refresh button in our menu. Works in every parse mode: the player asked
   * for it, so manual mode still fetches.
   */
  public static void refreshNow() {
    lastFetchMs = 0L;
    if (BackgroundMenu.tryArmExplicit("homes")) {
      lastFetchMs = System.currentTimeMillis();
    }
  }

  /** Our menu closed: cancel a fetch that only runs while it is open. */
  public static void onMenuClosed() {
    BackgroundMenu.cancelForClosedMenu();
  }

  public static boolean isArmed() {
    return BackgroundMenu.isArmed();
  }

  /** Next opened menu re-reads slot positions from the server once names arrive. */
  public static void requestRefetch() {
    refetchRequested = true;
  }

  /** Deferred silent refresh, executed when no screen is open. */
  private static boolean idleRefresh;

  public static void requestIdleRefresh() {
    idleRefresh = true;
  }

  public static boolean consumeIdleRefresh() {
    boolean r = idleRefresh;
    idleRefresh = false;
    return r;
  }

  public static boolean consumeRefetch() {
    boolean r = refetchRequested;
    refetchRequested = false;
    return r;
  }

  /** Called with fresh tab-complete names; pulls missing details once per home. */
  public static void autoFetch(List<String> homes) {
    if (homes == null || BackgroundMenu.isArmed()) {
      return;
    }
    boolean need = HomeInfoCache.layout().isEmpty() && !layoutFetchTried;
    for (String n : homes) {
      String k = HomeInfoCache.key(n);
      if (!HomeInfoCache.has(n) && TRIED.add(k)) {
        need = true;
      }
    }
    if (need) {
      layoutFetchTried = true;
      start();
    }
  }

  /** Called when home lore is captured; returns to the requesting menu. */
  public static void onCaptured() {
    Minecraft mc = Minecraft.getInstance();
    if (mc != null) {
      mc.execute(() -> {
        if (mc.gui.screen() instanceof com.openorigins.client.screen.HomePanelHost host) {
          host.rebuildHomeWidgets();
        }
      });
    }
  }
}
