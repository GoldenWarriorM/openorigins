package com.openorigins.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public final class OpenOriginsConfig {
  public enum HudCorner {
    TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
  }

  /** Hovered sector of the teleport menu: painted, invisible but clickable, off. */
  public enum RadialFill {
    ON, HIDDEN, OFF
  }

  /**
   * How the homes and worlds data is read from the server menus. The server
   * opens a chest for these menus and clears the player's inventory while it
   * renders, so a fetch the player did not ask for is visible now.
   */
  public enum HomeParseMode {
    /** Silent fetch at any moment (the old way, kept for comparison). */
    BACKGROUND,
    /** Only while our own menu is open; closing the menu cancels the fetch. */
    MENU_ONLY,
    /** Only when the player presses a refresh button in the teleport menu. */
    MANUAL
  }

  private static final java.util.List<String> DEFAULT_SERVERS = java.util.List.of(
      "play.originrealms.com",
      "tcpshield.originrealms.com",
      "tcpshield-iad.originrealms.com",
      "spectrum-tcpshield.originrealms.com",
      "bhs.originrealms.com");

  private static final OpenOriginsConfig INSTANCE = new OpenOriginsConfig();
  private final Map<OriginFeature, Boolean> enabled = new EnumMap<>(OriginFeature.class);
  private String discordClientId = "";
  private HudCorner badgerHudCorner = HudCorner.TOP_LEFT;
  private int badgerHudDX = 4;
  private int badgerHudDY = 4;
  private int homeCapacity = 5;
  /** Shrink home icons so the grid shape fits the window (off: scroll instead). */
  private boolean homeFitIcons = true;
  private int extrapMs = 150;
  private String extrapTypes = "";
  private String extrapItems = "";
  private boolean badgerHudVisible = true;
  private boolean badgerHudBackdrop = true;
  private float allayArmsShiftTexels = 12.0f;
  private int scanKeyType = 0;
  private int scanKeyValue = com.openorigins.client.util.VersionCompat.unboundValue();
  private boolean useHandshake = true;
  private boolean titleJoinButton = true;
  private boolean pauseConfigButton = true;
  /** Click the server's "Expand View" button in /ah for the player. */
  private boolean ahAutoExpand = false;
  private RadialFill radialFill = RadialFill.ON;
  /** Default: the old background fetch, as it was before the setting existed. */
  private HomeParseMode homeParseMode = HomeParseMode.BACKGROUND;
  /** Server command limiter window for our background fetches. Raising it is
   *  always safe; low values feel snappier but can trip the server anti-spam. */
  private int commandGapMs = 250;
  /** Client read timeout used when the server sends nothing (vanilla 30 s). */
  private int readTimeoutSeconds = 30;
  private final java.util.Set<String> servers =
      new java.util.LinkedHashSet<>(DEFAULT_SERVERS);

  private OpenOriginsConfig() {
    for (OriginFeature f : OriginFeature.values()) enabled.put(f, f.getDefaultValue());
  }

  public static OpenOriginsConfig getInstance() { return INSTANCE; }

  /** Redirects the properties file in unit tests (no FabricLoader available). */
  private static volatile Path configPathOverride;

  static void setConfigPathForTest(Path path) {
    configPathOverride = path;
  }

  public Path configPath() {
    Path override = configPathOverride;
    if (override != null) {
      return override;
    }
    return FabricLoader.getInstance().getConfigDir().resolve("openorigins.properties");
  }

  public synchronized void load() {
    Path p = configPath();
    if (!Files.exists(p)) {
      save();
      return;
    }
    Properties props = new Properties();
    /** A save during the parse would write defaults for every key that comes
     *  later in the file (the gap, handshake, buttons...), leaving the disk at
     *  defaults while memory ends up with the real values. Defer it. */
    boolean needSave = false;
    try (InputStream in = Files.newInputStream(p)) {
      props.load(in);
      for (OriginFeature f : OriginFeature.values()) {
        String v = props.getProperty("feature." + f.name().toLowerCase());
        if (v != null) enabled.put(f, Boolean.parseBoolean(v));
      }
      String clientId = props.getProperty("discord.client.id");
      if (clientId != null) {
        discordClientId = clientId.trim();
      } else {
        needSave = true;
      }
      String corner = props.getProperty("badger.hud.corner");
      if (corner != null) {
        try {
          badgerHudCorner = HudCorner.valueOf(corner.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
        }
      }
      String vis = props.getProperty("badger.hud.visible");
      if (vis != null) {
        badgerHudVisible = Boolean.parseBoolean(vis.trim());
      }
      try {
        String dx = props.getProperty("badger.hud.dx");
        if (dx != null) badgerHudDX = Math.max(0, Integer.parseInt(dx.trim()));
        String dy = props.getProperty("badger.hud.dy");
        if (dy != null) badgerHudDY = Math.max(0, Integer.parseInt(dy.trim()));
      } catch (NumberFormatException ignored) {
      }      if (vis != null) {
        badgerHudVisible = Boolean.parseBoolean(vis.trim());
      }
      String backdrop = props.getProperty("badger.hud.backdrop");
      if (backdrop != null) {
        badgerHudBackdrop = Boolean.parseBoolean(backdrop.trim());
      }
      String cap = props.getProperty("homes.capacity");
      if (cap != null) {
        try {
          int v = Integer.parseInt(cap.trim());
          if (v >= 0 && v <= com.openorigins.client.util.HomeLayout.MAX) {
            homeCapacity = v == 0 ? 0 : com.openorigins.client.util.HomeLayout.snap(v);
          }
        } catch (NumberFormatException ignored) {
        }
      }
      String fit = props.getProperty("homes.fit.icons");
      if (fit != null) {
        homeFitIcons = Boolean.parseBoolean(fit.trim());
      }
      String exms = props.getProperty("extrap.ms");
      if (exms != null) {
        try {
          int v = Integer.parseInt(exms.trim());
          if (v >= 0 && v <= 1000) {
            extrapMs = v;
          }
        } catch (NumberFormatException ignored) {
        }
      }
      String ext = props.getProperty("extrap.types");
      if (ext != null) {
        extrapTypes = ext.trim();
      }
      String eit = props.getProperty("extrap.items");
      if (eit != null) {
        extrapItems = eit.trim();
      }
      String scanKey = props.getProperty("scan.key");
      if (scanKey != null) {
        try {
          String[] parts = scanKey.trim().split(":");
          if (parts.length == 2) {
            scanKeyType = Math.max(0, Math.min(2, Integer.parseInt(parts[0])));
            scanKeyValue = Integer.parseInt(parts[1]);
          }
        } catch (NumberFormatException ignored) {
        }
      }
      String arms = props.getProperty("allay.arms.x");
      if (arms != null) {
        try {
          float v = Float.parseFloat(arms.trim());
          if (v >= -32.0f && v <= 32.0f) {
            allayArmsShiftTexels = v;
          }
        } catch (NumberFormatException ignored) {
        }
      }
      String servers = props.getProperty("servers");
      if (servers != null) {
        applyServersText(servers);
      }
      String bypass = props.getProperty("use.handshake");
      if (bypass != null) {
        useHandshake = Boolean.parseBoolean(bypass.trim());
      }
      String joinBtn = props.getProperty("ui.title.join.button");
      if (joinBtn != null) {
        titleJoinButton = Boolean.parseBoolean(joinBtn.trim());
      }
      String cfgBtn = props.getProperty("ui.pause.config.button");
      if (cfgBtn != null) {
        pauseConfigButton = Boolean.parseBoolean(cfgBtn.trim());
      }
      String ahExpand = props.getProperty("ah.auto.expand");
      if (ahExpand != null) {
        ahAutoExpand = Boolean.parseBoolean(ahExpand.trim());
      }
      String fill = props.getProperty("menu.radial.fill");
      if (fill != null) {
        try {
          radialFill = RadialFill.valueOf(fill.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
        }
      }
      String gap = props.getProperty("bgmenu.command.gap.ms");
      if (gap != null) {
        try {
          commandGapMs = Math.max(0, Math.min(5000, Integer.parseInt(gap.trim())));
        } catch (NumberFormatException ignored) {
        }
      }
      String timeout = props.getProperty("net.read.timeout.seconds");
      if (timeout != null) {
        try {
          readTimeoutSeconds = Math.max(5, Math.min(300, Integer.parseInt(timeout.trim())));
        } catch (NumberFormatException ignored) {
        }
      }
      String parseMode = props.getProperty("homes.parse.mode");
      if (parseMode != null) {
        try {
          homeParseMode = HomeParseMode.valueOf(
              parseMode.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
        }
      }
    } catch (IOException ignored) {
    }
    if (needSave) {
      save();
    }
  }

  public synchronized void save() {
    Properties props = new Properties();
    for (Map.Entry<OriginFeature, Boolean> e : enabled.entrySet()) {
      props.setProperty("feature." + e.getKey().name().toLowerCase(), Boolean.toString(e.getValue()));
    }
    props.setProperty("discord.client.id", discordClientId);
    props.setProperty("badger.hud.corner", badgerHudCorner.name());
    props.setProperty("badger.hud.dx", Integer.toString(badgerHudDX));
    props.setProperty("badger.hud.dy", Integer.toString(badgerHudDY));
    props.setProperty("badger.hud.visible", Boolean.toString(badgerHudVisible));
    props.setProperty("badger.hud.backdrop", Boolean.toString(badgerHudBackdrop));
    props.setProperty("homes.capacity", Integer.toString(homeCapacity));
    props.setProperty("homes.fit.icons", Boolean.toString(homeFitIcons));
    props.setProperty("extrap.ms", Integer.toString(extrapMs));
    props.setProperty("extrap.types", extrapTypes);
    props.setProperty("extrap.items", extrapItems);
    props.setProperty("allay.arms.x", Float.toString(allayArmsShiftTexels));
    props.setProperty("scan.key", scanKeyType + ":" + scanKeyValue);
    props.setProperty("servers", getServersText());
    props.setProperty("use.handshake", Boolean.toString(useHandshake));
    props.setProperty("ui.title.join.button", Boolean.toString(titleJoinButton));
    props.setProperty("ui.pause.config.button", Boolean.toString(pauseConfigButton));
    props.setProperty("ah.auto.expand", Boolean.toString(ahAutoExpand));
    props.setProperty("menu.radial.fill", radialFill.name());
    props.setProperty("homes.parse.mode", homeParseMode.name());
    props.setProperty("bgmenu.command.gap.ms", Integer.toString(commandGapMs));
    props.setProperty("net.read.timeout.seconds", Integer.toString(readTimeoutSeconds));
    try {
      Files.createDirectories(configPath().getParent());
      try (OutputStream out = Files.newOutputStream(configPath())) {
        props.store(out, "OpenOrigins config");
      }
    } catch (IOException ignored) {
    }
  }

  public static String normalizeServerId(String s) {
    return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT);
  }

  public synchronized java.util.Set<String> getServers() {
    return new java.util.LinkedHashSet<>(servers);
  }

  public synchronized String getServersText() {
    return String.join(",", servers);
  }

  public synchronized void setServersText(String text) {
    applyServersText(text);
    save();
    ConnectionUtil.invalidateServerCache();
  }

  /** Parses the server list without touching the file: called from load(). */
  private void applyServersText(String text) {
    servers.clear();
    if (text != null) {
      for (String part : text.split(",")) {
        String norm = normalizeServerId(part);
        if (!norm.isEmpty()) {
          servers.add(norm);
        }
      }
    }
  }

  public synchronized boolean addServer(String raw) {
    String norm = normalizeServerId(raw);
    if (norm.isEmpty() || servers.contains(norm)) {
      return false;
    }
    servers.add(norm);
    save();
    ConnectionUtil.invalidateServerCache();
    return true;
  }

  public synchronized boolean isTitleJoinButton() {
    return titleJoinButton;
  }

  public synchronized void setTitleJoinButton(boolean v) {
    titleJoinButton = v;
    save();
  }

  public synchronized boolean isPauseConfigButton() {
    return pauseConfigButton;
  }

  public synchronized void setPauseConfigButton(boolean v) {
    pauseConfigButton = v;
    save();
  }

  public synchronized boolean isAhAutoExpand() {
    return ahAutoExpand;
  }

  public synchronized void setAhAutoExpand(boolean v) {
    ahAutoExpand = v;
    save();
  }

  /** Command limiter window in ms: our fetch never follows another send sooner. */
  public synchronized int getCommandGapMs() {
    return commandGapMs;
  }

  /** Seconds the client waits for server data before "Timed out" (vanilla 30). */
  public synchronized int getReadTimeoutSeconds() {
    return readTimeoutSeconds;
  }

  public synchronized void setReadTimeoutSeconds(int v) {
    readTimeoutSeconds = Math.max(5, Math.min(300, v));
    save();
  }

  public synchronized void setCommandGapMs(int v) {
    commandGapMs = Math.max(0, Math.min(5000, v));
    save();
  }

  public synchronized RadialFill getRadialFill() {
    return radialFill;
  }

  public synchronized void setRadialFill(RadialFill v) {
    radialFill = v == null ? RadialFill.ON : v;
    save();
  }

  public synchronized HomeParseMode getHomeParseMode() {
    return homeParseMode;
  }

  public synchronized void setHomeParseMode(HomeParseMode v) {
    homeParseMode = v == null ? HomeParseMode.BACKGROUND : v;
    save();
  }

  /** Background -> while open -> manual -> background. */
  public synchronized HomeParseMode cycleHomeParseMode() {
    HomeParseMode[] values = HomeParseMode.values();
    homeParseMode = values[(homeParseMode.ordinal() + 1) % values.length];
    save();
    return homeParseMode;
  }

  /** On -> hidden -> off -> on. */
  public synchronized void cycleRadialFill() {
    RadialFill[] values = RadialFill.values();
    radialFill = values[(radialFill.ordinal() + 1) % values.length];
    save();
  }

  public synchronized boolean isUseHandshake() {
    return useHandshake;
  }

  public synchronized void setUseHandshake(boolean v) {
    useHandshake = v;
    save();
  }

  public synchronized void removeServer(String raw) {
    if (servers.remove(normalizeServerId(raw))) {
      save();
      ConnectionUtil.invalidateServerCache();
    }
  }

  public boolean isEnabled(OriginFeature f) {
    // Parked experiments stay off for everyone until re-enabled in code.
    if (f == OriginFeature.BREAK_SYNC || f == OriginFeature.AUCTION_PING) {
      // Auction Ping parked (user decision, may return later).
      return false;
    }
    return enabled.getOrDefault(f, true);
  }
  public String getDiscordClientId() { return discordClientId; }
  public HudCorner getBadgerHudCorner() { return badgerHudCorner; }
  public int getBadgerHudDX() { return badgerHudDX; }
  public int getBadgerHudDY() { return badgerHudDY; }
  public void setBadgerHudOffset(int dx, int dy) {
    badgerHudDX = Math.max(0, dx);
    badgerHudDY = Math.max(0, dy);
    save();
  }
  public boolean isBadgerHudVisible() { return badgerHudVisible; }
  public boolean isBadgerHudBackdrop() { return badgerHudBackdrop; }
  public void setBadgerHudBackdrop(boolean v) {
    badgerHudBackdrop = v;
    save();
  }
  public void toggleBadgerHudVisible() {
    badgerHudVisible = !badgerHudVisible;
    save();
  }
  public int getHomeCapacity() { return homeCapacity; }
  public boolean isHomeFitIcons() { return homeFitIcons; }
  public void setHomeFitIcons(boolean v) {
    homeFitIcons = v;
    save();
  }
  public float getAllayArmsShiftTexels() { return allayArmsShiftTexels; }
  public com.mojang.blaze3d.platform.InputConstants.Key getScanKey() {
    if (scanKeyType == 1) {
      try {
        return com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(scanKeyValue);
      } catch (Throwable t) {
        return com.mojang.blaze3d.platform.InputConstants.UNKNOWN;
      }
    }
    // type 0/2 (legacy scancode included): keyboard on both versions.
    return com.openorigins.client.util.VersionCompat.makeKey(scanKeyValue);
  }
  public void setScanKey(com.mojang.blaze3d.platform.InputConstants.Key key) {
    if (key == null) {
      scanKeyType = 0;
      scanKeyValue = com.openorigins.client.util.VersionCompat.unboundValue();
    } else if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
      scanKeyType = 1;
      scanKeyValue = key.getValue();
    } else {
      scanKeyType = 0;
      scanKeyValue = key.getValue();
    }
    save();
  }
  public void setAllayArmsShiftTexels(float v) {
    allayArmsShiftTexels = Math.max(-32.0f, Math.min(32.0f, v));
    save();
  }
  /** 0 keeps the server hint, otherwise the count snaps to a grid step. */
  public void setHomeCapacity(int v) {
    homeCapacity = v <= 0 ? 0
        : com.openorigins.client.util.HomeLayout.snap(
            Math.min(com.openorigins.client.util.HomeLayout.MAX, v));
    save();
  }

  /** True when every setting matches its default (global reset can rest). */
  public synchronized boolean isDefault() {
    for (OriginFeature f : OriginFeature.values()) {
      Boolean v = enabled.get(f);
      if (v == null || v != f.getDefaultValue()) {
        return false;
      }
    }
    return discordClientId.isEmpty()
        && badgerHudCorner == HudCorner.TOP_LEFT
        && homeCapacity == 5
        && homeFitIcons
        && extrapMs == 150
        && badgerHudVisible
        && allayArmsShiftTexels == 12.0f
        && scanKeyType == 0
        && scanKeyValue == -1
        && useHandshake
        && titleJoinButton
        && pauseConfigButton
        && ahAutoExpand
        && radialFill == RadialFill.ON
        && commandGapMs == 250
        && readTimeoutSeconds == 30
        && servers.equals(new java.util.LinkedHashSet<>(DEFAULT_SERVERS));
  }

  public void setBadgerHudCorner(HudCorner v) {
    badgerHudCorner = v;
    save();
  }

  public synchronized void resetScanKey() {
    scanKeyType = 0;
    scanKeyValue = com.openorigins.client.util.VersionCompat.unboundValue();
    save();
  }

  public synchronized boolean isScanKeyDefault() {
    return scanKeyType == 0
        && scanKeyValue == com.openorigins.client.util.VersionCompat.unboundValue();
  }
  public int getExtrapMs() { return extrapMs; }
  public void setExtrapMs(int v) {
    extrapMs = Math.max(0, Math.min(1000, v));
    save();
  }

  /** Comma-separated entity type ids to extrapolate; empty = all tracked kinds. */
  public java.util.Set<String> getExtrapTypes() {
    return parseExtrapTypes(extrapTypes);
  }

  public String getExtrapTypesRaw() {
    return extrapTypes;
  }

  /** Comma-separated item ids (resolved or vanilla) for display filtering. */
  public java.util.Set<String> getExtrapItems() {
    java.util.Set<String> out = new java.util.LinkedHashSet<>();
    if (extrapItems == null) return out;
    for (String s : extrapItems.split(",")) {
      s = s.trim().toLowerCase(java.util.Locale.ROOT);
      if (!s.isEmpty()) out.add(s);
    }
    return out;
  }

  public String getExtrapItemsRaw() {
    return extrapItems == null ? "" : extrapItems;
  }

  public static java.util.Set<String> parseExtrapTypes(String raw) {    java.util.Set<String> out = new java.util.LinkedHashSet<>();
    if (raw == null) return out;
    for (String s : raw.split(",")) {
      s = s.trim().toLowerCase(java.util.Locale.ROOT);
      if (!s.isEmpty()) out.add(s);
    }
    return out;
  }

  /** Same comma-split parse as types (extrap.items ids). */
  public static java.util.Set<String> parseExtrapItems(String raw) {
    return parseExtrapTypes(raw);
  }
  public void cycleBadgerHudCorner() {
    HudCorner[] values = HudCorner.values();
    badgerHudCorner = values[(badgerHudCorner.ordinal() + 1) % values.length];
    save();
  }
  public void setEnabled(OriginFeature f, boolean v) {
    enabled.put(f, v);
    save();
  }

  /** Restores every setting to its default. */
  public synchronized void resetAll() {
    for (OriginFeature f : OriginFeature.values()) enabled.put(f, f.getDefaultValue());
    discordClientId = "";
    badgerHudCorner = HudCorner.TOP_LEFT;
    badgerHudDX = 4;
    badgerHudDY = 4;
    homeCapacity = 5;
    homeFitIcons = true;
    extrapMs = 150;
    badgerHudVisible = true;
    badgerHudBackdrop = true;
    allayArmsShiftTexels = 12.0f;
    scanKeyType = 0;
    scanKeyValue = -1;
    servers.clear();
    servers.addAll(DEFAULT_SERVERS);
    ConnectionUtil.invalidateServerCache();
    useHandshake = true;
    titleJoinButton = true;
    pauseConfigButton = true;
    ahAutoExpand = false;
    radialFill = RadialFill.ON;
    homeParseMode = HomeParseMode.BACKGROUND;
    commandGapMs = 250;
    readTimeoutSeconds = 30;
    save();
  }
}
