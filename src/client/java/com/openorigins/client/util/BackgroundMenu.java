package com.openorigins.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Opens server menus invisibly: the container is created and fed by packets
 * without ever showing a screen, then closed again. Caches fill silently.
 */
public final class BackgroundMenu {
  private BackgroundMenu() {}

  private static final Logger LOG = LoggerFactory.getLogger("openorigins");

  /** All menu state and decisions live here, free of game objects. */
  private static final MenuState state = new MenuState();

  private static AbstractContainerMenu menu;
  private static int contentPackets;
  private static long lastOwnSendMs;
  private static long lastTryArmLogMs;
  private static long lastMismatchLogMs;
  /** The server rate-limits chat commands: never follow the user's own send
   *  inside this window, or the answer is "you are speaking too fast". */
  private static final long USER_QUIET_MS = MenuState.USER_QUIET_MS;
  private static String lastSwallowedTitle = "?";
  private static String lastTopSig;
  private static volatile long lastEmptyFinishMs;
  private static volatile String pendingTeleport;

  private static volatile boolean expectOwnSend;

  /** Menu-opening command from our own UI waiting for the fetch to finish. */
  private static volatile String queuedMenuCommand;
  private static long queuedUntilMs;
  private static long lastFinishMs;
  private static final long QUEUE_TIMEOUT_MS = 10000L;
  /** Player's own command (from our UI) held while a fetch is in flight. */
  private static String queuedUserCommand;
  private static long queuedUserUntilMs;
  private static final long USER_QUEUE_TIMEOUT_MS = 15000L;
  /** The server needs a moment to accept our close before the next open. */
  private static final long CLOSE_SETTLE_MS = 250L;
  /** Back-to-back commands get "you're speaking too fast" from the server.
   *  The window lives in the config (bgmenu.command.gap.ms, default 250) so it
   *  can be tuned without a rebuild. */
  private static final int SAFE_COMMAND_GAP_MS = 250;
  /** Breathing room after a server window the player saw has closed. */
  private static final long SHOWN_SETTLE_MS = 500L;
  /** Server refused a command as too fast: every send waits this long. */
  private static final long RATE_LIMIT_BACKOFF_MS = 2000L;

  private static long lastCommandSentMs;
  /** Server window on screen right now, -1 when none is open. */
  private static int shownWindowId = -1;
  private static long shownWindowClosedMs;
  private static long rateLimitedUntil;

  /** Our own command send, marked so manual input is never confused. */
  public static long lastOwnSendMsForProbe() {
    return lastOwnSendMs;
  }

  /** Consumed by the packet hook to attribute the next chat command. */
  public static boolean consumeOwnSend() {
    boolean own = expectOwnSend;
    expectOwnSend = false;
    if (own) {
      lastOwnSendMs = System.currentTimeMillis();
    }
    return own;
  }

  public static void sendCommand(String command) {
    try {
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      if (mc != null && mc.player != null) {
        expectOwnSend = true;
        sendNow(mc, command);
        OutboxStats.record("cmd /" + command, 30000L);
      }
    } catch (Throwable ignored) {
      expectOwnSend = false;
    }
  }

  /**
   * Sends a menu-opening command from our hotkeys, but only once no server
   * chest is in flight: a second /navigator while the previous answer is still
   * open makes two windows overlap, and an answer then lands in the wrong one.
   * Teleports never come here — making them wait would be worse than the bug.
   *
   * @return true when the command went out now, false when it was queued.
   */
  public static synchronized boolean requestMenuCommand(String command) {
    if (command == null || command.isBlank()) {
      return false;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return false;
    }
    long now = System.currentTimeMillis();
    if (!state.isArmed() && canSendCommand() && now - lastFinishMs >= CLOSE_SETTLE_MS) {
      sendNow(mc, command);
      OutboxStats.record("key /" + command);
      return true;
    }
    queuedMenuCommand = command;
    queuedUntilMs = now + QUEUE_TIMEOUT_MS;
    com.openorigins.client.util.DebugLog.info(
        "[bgmenu] menu command '{}' queued: a fetch is in flight", command);
    return false;
  }

  /** Sends a queued menu command once the previous chest is really gone. */
  private static void flushQueuedMenuCommand(long now) {
    String command = queuedMenuCommand;
    if (command == null) {
      return;
    }
    if (now > queuedUntilMs) {
      queuedMenuCommand = null;
      com.openorigins.client.util.DebugLog.info("[bgmenu] queued '{}' expired", command);
      return;
    }
    if (state.isArmed() || now - lastFinishMs < CLOSE_SETTLE_MS) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null || !canSendCommand()) {
      return;
    }
    queuedMenuCommand = null;
    sendNow(mc, command);
    OutboxStats.record("key /" + command);
    com.openorigins.client.util.DebugLog.info("[bgmenu] queued '{}' sent", command);
  }

  /** Command the background fetch is working on, or null when idle. */
  public static synchronized String inFlightCommand() {
    return state.inFlightCommand();
  }

  /** True while a command the player asked for is waiting its turn. */
  public static synchronized boolean hasQueuedUserCommand() {
    return queuedUserCommand != null;
  }

  /**
   * Sends a command the player asked for from our own UI, or holds it while a
   * background fetch is in flight. Our fetch command and the player's command
   * must never reach the server inside one limiter window: the server answers
   * the later one with "you're speaking too fast" (2026-11-07: our /homes and
   * the player's /balloon landed in the same second).
   *
   * @return true when it went out now, false when it waits for the fetch.
   */
  public static synchronized boolean sendOrQueueUserCommand(String command) {
    if (command == null || command.isBlank()) {
      return false;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return false;
    }
    if (!state.isArmed() && canSendCommand()) {
      mc.player.connection.sendCommand(command);
      OutboxStats.record("user /" + command);
      lastCommandSentMs = System.currentTimeMillis();
      return true;
    }
    queuedUserCommand = command;
    queuedUserUntilMs = System.currentTimeMillis() + USER_QUEUE_TIMEOUT_MS;
    com.openorigins.client.util.DebugLog.info(
        "[bgmenu] user '{}' queued behind '{}'", command, state.inFlightCommand());
    return false;
  }

  /** Sends the held player command once the fetch is gone and the gap is clear. */
  private static void flushQueuedUserCommand(long now) {
    String command = queuedUserCommand;
    if (command == null) {
      return;
    }
    if (now > queuedUserUntilMs) {
      queuedUserCommand = null;
      com.openorigins.client.util.DebugLog.info("[bgmenu] queued user '{}' expired", command);
      return;
    }
    if (state.isArmed() || now - lastFinishMs < CLOSE_SETTLE_MS) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null || !canSendCommand()) {
      return;
    }
    queuedUserCommand = null;
    mc.player.connection.sendCommand(command);
    OutboxStats.record("user /" + command);
    lastCommandSentMs = System.currentTimeMillis();
    com.openorigins.client.util.DebugLog.info("[bgmenu] queued user '{}' sent", command);
  }

  /** A chat command not sent by us (user typed it): back off. */
  public static void noteForeignCommand() {
    noteForeignCommand(null);
  }

  /**
   * Same, with the command text so menu answers can be told apart. A command
   * that opens a menu of its own ends our fetch (that answer must stay
   * visible); a plain command (home teleport, spawn...) does not, so the
   * answer already in flight is still swallowed instead of popping over the
   * player as a chest menu.
   */
  public static synchronized void noteForeignCommand(String command) {
    String normalized = command == null ? null : command.strip().toLowerCase(java.util.Locale.ROOT);
    state.noteForeignCommand(normalized, System.currentTimeMillis());
    if (!isNonMenuCommand(normalized)) {
      finishIfArmed();
    }
  }

  /** Menu-opening commands end a fetch: that answer must stay visible. */
  static boolean isNonMenuCommand(String command) {
    return MenuState.isNonMenuCommand(command);
  }

  private static volatile String deadZoneLocation;
  private static volatile long deadZoneUntil;
  private static volatile long lastSuppressedErrorMs;
  private static final long DEAD_ZONE_MS = 300000;

  /**
   * The server answered a recent send of ours with vanilla "unknown command"
   * (boss rooms, intermission, server finder...). Kills the fetch and marks
   * the location command-dead for a while, so we stop spamming failing
   * commands there.
   */
  public static synchronized void noteCommandError() {
    noteCommandError(DEAD_ZONE_MS);
  }

  public static synchronized void noteCommandError(long cooldownMs) {
    lastSuppressedErrorMs = System.currentTimeMillis();
    String inFlight = state.inFlightCommand();
    if (inFlight != null) {
      com.openorigins.client.util.DebugLog.info("[bgmenu] command failed in this area, disarming '{}'",
          inFlight);
      disarm();
    }
    try {
      String loc = com.openorigins.client.server.OriginStateTracker.INSTANCE.getLocation();
      deadZoneLocation = loc;
      deadZoneUntil = System.currentTimeMillis() + cooldownMs;
      com.openorigins.client.util.DebugLog.info("[bgmenu] dead zone '{}' for {}s", loc,
          cooldownMs / 1000);
    } catch (Throwable ignored) {
    }
  }

  /** True right after we suppressed a command error (its context line follows). */
  public static boolean isAfterSuppressedError() {
    return System.currentTimeMillis() - lastSuppressedErrorMs < 1500;
  }

  /** True when a vanilla command error right now is attributable to our send. */
  public static boolean isServerErrorOurs() {
    long now = System.currentTimeMillis();
    return now - lastOwnSendMs < 3000 && now - state.lastForeignCmdMs() > 3000;
  }

  public static boolean isInDeadZone() {
    return inDeadZone();
  }

  private static boolean inDeadZone() {
    try {
      if (System.currentTimeMillis() > deadZoneUntil || deadZoneLocation == null) {
        return false;
      }
      String loc = com.openorigins.client.server.OriginStateTracker.INSTANCE.getLocation();
      return deadZoneLocation.equals(loc);
    } catch (Throwable t) {
      return false;
    }
  }

  /**
   * The user touched a real container (a shown server window or a click in
   * one). Background fetches must never compete with that: disarm in flight,
   * and hold off new fetches for a cooldown. The server recycles window ids
   * (1-2-3), so any overlap risks clicks landing in the wrong window and
   * mass rollbacks on close.
   */
  /**
   * Any GUI on screen means the user is busy with the server: a fetch started
   * now answers into their window and the swallow closes it
   * (2026-11-08: /streaks armed inside a custom block menu, its answer took
   * the block's window id, closed it and the streaks menu popped in its place).
   */
  private static boolean screenOpen() {
    try {
      Minecraft mc = Minecraft.getInstance();
      return mc != null && mc.gui != null && mc.gui.screen() != null;
    } catch (Throwable t) {
      return false;
    }
  }

  public static synchronized void noteManualContainer() {
    String inFlight = state.inFlightCommand();
    state.noteManualContainer(System.currentTimeMillis());
    if (inFlight != null) {
      com.openorigins.client.util.DebugLog.info("[bgmenu] manual container activity, disarming '{}'",
          inFlight);
      disarm();
    }
  }

  /**
   * The user right-clicked something — an NPC or a block. Both can open a
   * server menu of their own, and a fetch sent in the same tick races it:
   * 2026-11-24 the join-time /navigator worlds went out as the player
   * right-clicked a chest, so the server answered the command into window 2
   * and the chest itself never opened. Never swallow the first open inside
   * the guard window either (2026-10-20: a pending /streaks fetch was armed in
   * the same tick as the Badger NPC click, swallowed the task menu, closed its
   * window id, and the real streaks answer then showed up in its place).
   */
  public static synchronized void noteInteraction(String what) {
    String inFlight = state.inFlightCommand();
    state.noteInteraction(what, System.currentTimeMillis());
    if (inFlight != null) {
      com.openorigins.client.util.DebugLog.info(
          "[bgmenu] interact {} while armed '{}' (its response stays background)",
          what, inFlight);
    }
  }

  /** A quest completed: the user is done touching containers, drop the cooldown. */
  public static synchronized void clearManualCooldown() {
    state.clearManualCooldown();
  }

  /** True while the given menu is our captured background menu (not the user's). */
  public static synchronized boolean isBackground(AbstractContainerMenu m) {
    return state.isCaptured() && m != null && m == menu;
  }

  private static com.openorigins.client.OpenOriginsConfig.HomeParseMode parseMode() {
    try {
      return com.openorigins.client.OpenOriginsConfig.getInstance().getHomeParseMode();
    } catch (Throwable t) {
      return com.openorigins.client.OpenOriginsConfig.HomeParseMode.MENU_ONLY;
    }
  }

  /** Our own teleport menu is on screen right now. */
  public static boolean isOwnMenuOpen() {
    try {
      Minecraft mc = Minecraft.getInstance();
      return mc != null && mc.gui != null
          && mc.gui.screen() instanceof com.openorigins.client.screen.HomePanelHost;
    } catch (Throwable t) {
      return false;
    }
  }

  /** @return false if a fetch is already in flight or the moment is unsafe. */
  public static synchronized boolean tryArm(String command) {
    return tryArm(command, false);
  }

  /**
   * A refresh or teleport the player asked for. Allowed in every parse mode,
   * including manual, where nothing else may start a fetch.
   */
  public static synchronized boolean tryArmExplicit(String command) {
    return tryArm(command, true);
  }

  /**
   * Only the homes and worlds menus make the server open a chest and clear the
   * inventory. Every other fetch (streaks, badges...) is safe in the
   * background, so the parse setting never touches it.
   */
  private static boolean parseGated(String command) {
    return "homes".equals(command) || "navigator worlds".equals(command);
  }

  /**
   * Mode gate. BACKGROUND keeps the old rule (never with a screen open);
   * MENU_ONLY and MANUAL only allow a fetch while our own menu is open, so the
   * player watches the chest the server opens for it.
   */
  private static synchronized boolean tryArm(String command, boolean explicit) {
    long now = System.currentTimeMillis();
    com.openorigins.client.OpenOriginsConfig.HomeParseMode mode = parseMode();
    boolean gated = parseGated(command);
    // An explicit request (refresh button, world click) skips the rule: the
    // player asked for it and the answer is what they are waiting on.
    boolean screenBlocked = !explicit && (gated
        ? (mode == com.openorigins.client.OpenOriginsConfig.HomeParseMode.BACKGROUND
            ? screenOpen() : !isOwnMenuOpen())
        : screenOpen());
    String refusal = state.armRefusal(now, com.openorigins.client.ConnectionUtil.isConnected(),
        screenBlocked, inDeadZone());
    if (refusal == null && gated
        && mode == com.openorigins.client.OpenOriginsConfig.HomeParseMode.MANUAL && !explicit) {
      refusal = "manual mode";
    }
    if (refusal != null) {
      if (!state.isArmed() && now - lastTryArmLogMs > 15000) {
        lastTryArmLogMs = now;
        com.openorigins.client.util.DebugLog.info("[bgmenu] tryArm '{}' refused: {}", command,
            refusal);
      }
      return false;
    }
    state.arm(command, now);
    // Keep a copy of the inventory: the server sends empty stacks for the
    // player-inventory slots of its menu, which blanks the hotbar and hands.
    com.openorigins.client.util.InventoryKeep.snapshot();
    menu = null;
    contentPackets = 0;
    lastTopSig = null;
    lastSwallowedTitle = "?";
    lastOwnSendMs = 0;
    return true;
  }

  public static synchronized boolean isArmed() {
    return state.isArmed();
  }

  public static long lastEmptyFinishMs() {
    return lastEmptyFinishMs;
  }

  /** Public disarm for connection teardown. */
  public static synchronized void disarmNow() {
    state.reset();
    menu = null;
    queuedMenuCommand = null;
    queuedUntilMs = 0;
    queuedUserCommand = null;
    queuedUserUntilMs = 0;
    shownWindowId = -1;
    rateLimitedUntil = 0;
    lastCommandSentMs = 0;
  }

  /** A server window the player can see opened: commands wait for its close. */
  public static synchronized void noteShownWindow(int containerId) {
    shownWindowId = containerId;
  }

  /**
   * The server takes a command, opens a chest for its answer and only then
   * accepts the next one; a command fired over that chest is answered with
   * "you're speaking too fast" (2026-11-07: 'streaks' right over the Badger
   * menu). Everything we send goes through this one gate.
   */
  private static boolean canSendCommand() {
    long now = System.currentTimeMillis();
    if (now < rateLimitedUntil) {
      return false;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) {
      return false;
    }
    if (openContainerScreenShown(mc) || shownWindowOpen(mc)) {
      return false;
    }
    if (now - shownWindowClosedMs < SHOWN_SETTLE_MS) {
      return false;
    }
    return now - lastCommandSentMs >= commandGapMs();
  }

  /** Configured limiter window, with the safe value when config is unavailable. */
  private static long commandGapMs() {
    try {
      return com.openorigins.client.OpenOriginsConfig.getInstance().getCommandGapMs();
    } catch (Throwable t) {
      return SAFE_COMMAND_GAP_MS;
    }
  }

  /** True while the server window the player saw is still open. */
  private static synchronized boolean shownWindowOpen(Minecraft mc) {
    if (shownWindowId < 0) {
      return false;
    }
    boolean open = false;
    try {
      open = mc != null && mc.gui != null
          && mc.gui.screen()
              instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs
          && cs.getMenu() != null && cs.getMenu().containerId == shownWindowId;
    } catch (Throwable ignored) {
    }
    if (!open) {
      shownWindowId = -1;
      shownWindowClosedMs = System.currentTimeMillis();
    }
    return open;
  }

  private static void sendNow(Minecraft mc, String command) {
    mc.player.connection.sendCommand(command);
    lastCommandSentMs = System.currentTimeMillis();
    state.noteSent(lastCommandSentMs);
  }

  /**
   * The server refused a command as too fast. That is a limiter, not a broken
   * area: back every send off for a moment and keep the location usable.
   */
  public static synchronized void noteRateLimited() {
    rateLimitedUntil = System.currentTimeMillis() + RATE_LIMIT_BACKOFF_MS;
    if (state.isArmed()) {
      disarm();
    }
    com.openorigins.client.util.DebugLog.info(
        "[bgmenu] server rate limit hit, backing off {}ms", RATE_LIMIT_BACKOFF_MS);
  }

  /**
   * Server closed a window on its own (menu timeout). If it was ours, drop the
   * stale handle WITHOUT sending close back: the id will be recycled (the
   * server reuses 1-2-3), and our finish() must never close the window that
   * reuses it (e.g. the player's chest) nor route its content into our menu.
   */
  public static synchronized void noteServerClose(int containerId) {
    if (containerId == shownWindowId) {
      shownWindowId = -1;
      shownWindowClosedMs = System.currentTimeMillis();
    }
    boolean ours = state.isCaptured() && containerId == state.windowId();
    state.noteServerClose(containerId, System.currentTimeMillis());
    if (ours) {
      menu = null;
      com.openorigins.client.util.DebugLog.info("[bgmenu] server closed window {}, dropping",
          containerId);
    }
    OutboxStats.ackExact("close w" + containerId);
  }

  /** Drops the arm; a command already sent keeps its claim on a late answer. */
  private static synchronized void disarm() {
    String inFlight = state.inFlightCommand();
    if (state.disarm(System.currentTimeMillis()) && inFlight != null) {
      // Dropped on purpose (the server closed the window or reused its id), so
      // it is not ours to close — but never silently.
      com.openorigins.client.util.DebugLog.warn(
          "[bgmenu] dropping window without close ('{}')", inFlight);
    }
    menu = null;
    pendingTeleport = null;
  }

  /**
   * Intercepts a server GUI open. Returns true when swallowed (no screen).
   * Runs on the main thread (packet handler ensures it).
   */
  public static synchronized boolean handleOpen(ClientboundOpenScreenPacket packet) {
    long now = System.currentTimeMillis();
    int id;
    try {
      id = packet.getContainerId();
    } catch (Throwable t) {
      return false;
    }
    String titleStr = titleOf(packet);
    String typeStr = typeOf(packet);
    Minecraft mc = Minecraft.getInstance();
    boolean playerPresent = mc != null && mc.player != null;
    MenuState.OpenDecision decision = state.onOpen(new MenuState.OpenFacts(id, titleStr,
        isGenericRows(packet.getType()), MenuState.readableTitle(titleStr),
        playerPresent && openContainerScreenShown(mc), playerPresent), now);
    switch (decision.verdict()) {
      case CLOSE_LATE_ANSWER -> {
        closeLateAnswerOverUserWindow(mc, id, titleStr);
        return true;
      }
      case SWALLOW, ADOPTED -> {
        AbstractContainerMenu created = null;
        if (playerPresent) {
          try {
            created = packet.getType().create(id, mc.player.getInventory());
          } catch (Throwable t) {
            com.openorigins.client.util.DebugLog.warn("[bgmenu] open failed: {}", t.toString());
          }
        }
        if (created == null) {
          state.abortCapture(now);
          logOpen(id, typeStr, titleStr, "open-failed");
          return false;
        }
        menu = created;
        WindowLedger.Entry reused = state.commitCapture(id, titleStr, now);
        if (reused != null) {
          com.openorigins.client.util.DebugLog.warn(
              "[bgmenu] window {} claimed for '{}' again, it was '{}' {}ms ago", id,
              state.pendingCommand(), reused.command(), now - reused.claimedAtMs());
        }
        lastSwallowedTitle = titleStr;
        contentPackets = 0;
        lastTopSig = null;
        OutboxStats.ackExact("cmd /" + state.pendingCommand());
        logOpen(id, typeStr, titleStr,
            decision.verdict() == MenuState.Verdict.ADOPTED ? "adopted-orphan" : "swallowed");
        return true;
      }
      case SHOW_REPLACING_OURS -> {
        com.openorigins.client.util.DebugLog.warn(
            "[bgmenu] open window={} title='{}' while ours is captured -> dropping ours without"
                + " close, shown (possible wrong swallow)", id, titleStr);
        disarm();
        return false;
      }
      default -> {
        if (decision.disarm()) {
          disarm();
        }
        logOpen(id, typeStr, titleStr, decision.reason());
        return false;
      }
    }
  }

  private static void logOpen(int id, String typeStr, String titleStr, String verdict) {
    com.openorigins.client.util.DebugLog.info(
        "[bgmenu] open window={} type={} title='{}' verdict={}", id, typeStr, titleStr, verdict);
  }

  /**
   * Our own late answer wants the id the player's container is using: close it
   * so it never replaces their chest, and send them back to the world when the
   * answer took over their own window id (2026-11-09, 2026-11-17).
   */
  private static void closeLateAnswerOverUserWindow(Minecraft mc, int id, String titleStr) {
    com.openorigins.client.util.DebugLog.info(
        "[bgmenu] late answer window={} title='{}' over the user's container, closing", id,
        titleStr);
    boolean ownsScreen;
    try {
      ownsScreen = mc.player != null && mc.player.containerMenu != null
          && mc.player.containerMenu.containerId == id;
    } catch (Throwable t) {
      ownsScreen = false;
    }
    lastSwallowedTitle = titleStr;
    try {
      mc.player.connection.send(new ServerboundContainerClosePacket(id));
      OutboxStats.record("close w" + id, 5000L);
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[bgmenu] late answer close failed: {}",
          t.toString());
    }
    if (ownsScreen) {
      mc.execute(() -> {
        try {
          if (mc.gui != null) {
            mc.gui.setScreen(null);
          }
        } catch (Throwable ignored) {
        }
      });
    }
  }

  private static String titleOf(ClientboundOpenScreenPacket packet) {
    String title;
    try {
      Component t = packet.getTitle();
      title = t == null ? "?" : t.getString();
    } catch (Throwable t) {
      title = "?";
    }
    return title.length() > 48 ? title.substring(0, 48) : title;
  }

  private static String typeOf(ClientboundOpenScreenPacket packet) {
    try {
      return net.minecraft.core.registries.BuiltInRegistries.MENU
          .getKey(packet.getType()).toString();
    } catch (Throwable t) {
      try {
        return packet.getType().getClass().getSimpleName();
      } catch (Throwable t2) {
        return "?";
      }
    }
  }

  /** Server GUI menus are generic chest rows; real block containers have own types. */
  private static boolean isGenericRows(net.minecraft.world.inventory.MenuType<?> type) {
    return type == net.minecraft.world.inventory.MenuType.GENERIC_9x1
        || type == net.minecraft.world.inventory.MenuType.GENERIC_9x2
        || type == net.minecraft.world.inventory.MenuType.GENERIC_9x3
        || type == net.minecraft.world.inventory.MenuType.GENERIC_9x4
        || type == net.minecraft.world.inventory.MenuType.GENERIC_9x5
        || type == net.minecraft.world.inventory.MenuType.GENERIC_9x6;
  }

  /** Routes a full content packet to the background menu. */
  public static synchronized void routeContent(int containerId, int stateId,
      java.util.List<net.minecraft.world.item.ItemStack> items,
      net.minecraft.world.item.ItemStack carried) {
    if (!state.isCaptured() || menu == null || containerId != menu.containerId) {
      if (state.ownsWindow(containerId)) {
        logMismatchThrottled(containerId);
      }
      return;
    }
    try {
      menu.initializeContents(stateId, items, carried);
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[bgmenu] content failed: {}", t.toString());
    }
    com.openorigins.client.util.InventoryKeep.restore();
  }

  private static void logMismatchThrottled(int containerId) {
    long now = System.currentTimeMillis();
    if (now - lastMismatchLogMs < 2000) {
      return;
    }
    lastMismatchLogMs = now;
    com.openorigins.client.util.DebugLog.info(
        "[bgmenu] ignoring packets for window {} (ours {}): id reuse or foreign window",
        containerId, state.windowId());
  }
  /** Routes a single slot packet to the background menu. */
  public static synchronized void routeSlot(int containerId, int slot, int stateId,
      net.minecraft.world.item.ItemStack item) {
    if (!state.isCaptured() || menu == null || containerId != menu.containerId) {
      if (state.ownsWindow(containerId)) {
        logMismatchThrottled(containerId);
      }
      return;
    }
    try {
      menu.setItem(slot, stateId, item);
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[bgmenu] slot failed: {}", t.toString());
    }
    com.openorigins.client.util.InventoryKeep.restore();
  }

  public static void setPendingTeleport(String worldColor) {
    pendingTeleport = worldColor;
  }

  private static long lastTeleportMissLogMs;

  private static void logTeleportMiss(String format, Object... args) {
    long now = System.currentTimeMillis();
    if (now - lastTeleportMissLogMs < 2000L) {
      return;
    }
    lastTeleportMissLogMs = now;
    com.openorigins.client.util.DebugLog.warn(format, args);
  }

  /** Clicks a world button inside the background menu, then closes. */
  private static synchronized boolean tryTeleportClick() {
    String color = pendingTeleport;
    if (color == null || menu == null) {
      return false;
    }
    // Only ever click a slot in the navigator menu the click was armed for.
    // 2026-10-20: a queued world click leaked into a /homes menu and pressed
    // a random slot (world teleport fired 64s late, after the wrong menu).
    if (!"navigator worlds".equals(state.pendingCommand())) {
      logTeleportMiss("[bgmenu] teleport to {} skipped: menu is '{}'", color,
          state.pendingCommand());
      return false;
    }
    int slot = com.openorigins.client.util.OpenWorldCache.slotFor(color);
    if (slot < 0 || slot >= menu.slots.size()) {
      logTeleportMiss("[bgmenu] teleport to {}: slot {} not in menu (size {})",
          color, slot, menu.slots.size());
      return false;
    }
    String expected = com.openorigins.client.util.OpenWorldCache.worldName(color);
    String actual = null;
    try {
      actual = menu.getSlot(slot).getItem().getHoverName().getString();
    } catch (Throwable ignored) {
      // fall through: no name check possible
    }
    if (actual == null || actual.isBlank()) {
      return false;
    }
    if (expected != null && !actual.equalsIgnoreCase(expected)
        && !actual.toLowerCase(java.util.Locale.ROOT)
            .contains(expected.toLowerCase(java.util.Locale.ROOT))) {
      logTeleportMiss("[bgmenu] teleport to {} aborted: slot {} holds '{}'",
          color, slot, actual);
      return false;
    }
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    if (mc == null || mc.player == null || mc.gameMode == null) {
      return false;
    }
    net.minecraft.world.entity.player.Player player = mc.player;
    net.minecraft.world.inventory.AbstractContainerMenu prev = player.containerMenu;
    try {
      player.containerMenu = menu;
      mc.gameMode.handleContainerInput(menu.containerId, slot, 0,
          net.minecraft.world.inventory.ContainerInput.PICKUP, player);
      OutboxStats.record("click " + color + " #" + slot, 15000L);
      com.openorigins.client.util.DebugLog.info("[bgmenu] teleported to {} (slot {})", color, slot);
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[bgmenu] teleport click failed: {}", t.toString());
      return false;
    } finally {
      if (player.containerMenu == menu) {
        player.containerMenu = prev;
      }
    }
    pendingTeleport = null;
    return true;
  }

  /** Runs after container content/slot packets; captures and maybe finishes. */
  public static synchronized void poll() {
    if (!state.isArmed() || menu == null) {
      return;
    }
    contentPackets++;
    int top = 0;
    int filled = 0;
    StringBuilder topNames = new StringBuilder();
    try {
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      Object inv = mc != null && mc.player != null ? mc.player.getInventory() : null;
      for (net.minecraft.world.inventory.Slot s : menu.slots) {
        if (inv != null && s.container == inv) {
          continue;
        }
        top++;
        if (s.hasItem()) {
          filled++;
          if (topNames.length() < 300) {
            if (topNames.length() > 0) {
              topNames.append(" | ");
            }
            net.minecraft.world.item.ItemStack st = s.getItem();
            topNames.append(st.getHoverName().getString()).append(" x").append(st.getCount());
          }
        }
      }
    } catch (Throwable ignored) {
    }
    com.openorigins.client.util.DebugLog.info("[bgmenu] poll #{} top={} filled={} sample=[{}]", contentPackets, top, filled,
        topNames.toString());
    boolean progress = false;
    try {
      if (HomeInfoCache.captureMenu(menu) > 0) {
        progress = true;
      }
      if (OpenWorldCache.scanMenu(menu) > 0) {
        progress = true;
      }
      BadgerCache.scanMenu(menu);
      com.openorigins.client.util.AuctionPriceDb.scanMenu(menu, menu.containerId);
      CosmeticCatalogCache.scanMenu(menu);
      if (CosmeticCatalogCache.profilePollMenu(menu)) {
        progress = true;
      }
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[bgmenu] capture failed: {}", t.toString());
    }
    if (pendingTeleport != null && tryTeleportClick()) {
      finish();
      return;
    }
    if (progress || contentPackets >= 3 || stableUnchanged()) {
      finish();
    }
  }

  private static String computeTopSig() {
    StringBuilder sb = new StringBuilder();
    try {
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      Object inv = mc != null && mc.player != null ? mc.player.getInventory() : null;
      for (net.minecraft.world.inventory.Slot s : menu.slots) {
        if (inv != null && s.container == inv) {
          continue;
        }
        if (s.hasItem()) {
          sb.append(s.getItem().getHoverName().getString()).append('x')
            .append(s.getItem().getCount()).append(';');
        } else {
          sb.append('.');
        }
      }
    } catch (Throwable ignored) {
    }
    return sb.toString();
  }

  private static boolean stableUnchanged() {
    String sig = computeTopSig();
    if (sig.equals(lastTopSig)) {
      return true;
    }
    lastTopSig = sig;
    return contentPackets >= 2;
  }

  /** Force-closes on timeout. Call from client tick. */
  /**
   * Our menu closed: drop a fetch that only runs for the open menu. A world
   * teleport click waits for its own answer and is left alone.
   */
  public static synchronized void cancelForClosedMenu() {
    if (!state.isArmed()
        || parseMode() != com.openorigins.client.OpenOriginsConfig.HomeParseMode.MENU_ONLY
        || isOwnMenuOpen() || pendingTeleport != null
        || !parseGated(state.inFlightCommand())) {
      return;
    }
    com.openorigins.client.util.DebugLog.info("[bgmenu] menu closed, cancelling '{}'",
        state.inFlightCommand());
    finish();
  }

  public static synchronized void tick() {
    long now = System.currentTimeMillis();
    flushQueuedMenuCommand(now);
    flushQueuedUserCommand(now);
    cancelForClosedMenu();
    if (!state.isArmed()) {
      return;
    }
    if (state.pastDeadline(now)) {
      com.openorigins.client.util.DebugLog.info("[bgmenu] deadline, closing");
      finish();
      return;
    }
    if (menu == null && state.pendingCommand() != null) {
      if (state.attempts() > 0) {
        // One send per arm. No resend: an unanswered command deserves a later
        // trigger, not a second window that has to be told apart from the
        // first answer. The orphan claim keeps a late answer swallowed.
        String givenUp = state.giveUp(now);
        if (givenUp != null) {
          com.openorigins.client.util.DebugLog.info(
              "[bgmenu] no answer to '{}' in {}ms, giving up", givenUp, MenuState.GIVE_UP_MS);
        }
        return;
      }
      if (state.userActive(now)) {
        return;
      }
      if (now - state.lastForeignCmdMs() < USER_QUIET_MS) {
        // The user's own command just went out (a home teleport, a chest they
        // opened): ours would land in the same burst and get rate-limited.
        return;
      }
      if (state.afterInteraction(now)) {
        // The user is opening an NPC or block menu right now; a fetch sent
        // here would race its container (and the wrong window swallowed).
        return;
      }
      // Never fire a fetch command while a server window is open: the answer
      // would race it and the server answers "speaking too fast".
      if (canSendCommand()) {
        state.markAttempt();
        String command = state.pendingCommand();
        sendCommand(command);
        com.openorigins.client.util.DebugLog.info("[bgmenu] sending '{}'", command);
      }
    }
  }

  /** True while a nonzero server-window screen is shown (survival inventory excluded). */
  private static boolean openContainerScreenShown(Minecraft mc) {
    try {
      if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs
          && cs.getMenu() != null && cs.getMenu().containerId != 0) {
        return true;
      }
    } catch (Throwable ignored) {
    }
    return false;
  }

  /** Closes early so a manual menu open is never blocked. */
  public static synchronized void finishIfArmed() {
    if (state.isArmed()) {
      finish();
    }
  }

  private static synchronized void finish() {    AbstractContainerMenu m = menu;
    menu = null;
    long now = System.currentTimeMillis();
    int captured = state.finish(now);
    lastFinishMs = now;
    pendingTeleport = null;
    if (com.openorigins.client.util.HomeInfoCache.layout().isEmpty()) {
      lastEmptyFinishMs = System.currentTimeMillis();
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null || m == null) {
      return;
    }
    try {
      int id = captured >= 0 ? captured : m.containerId;
      mc.player.connection.send(new ServerboundContainerClosePacket(id));
      OutboxStats.record("close w" + id, 5000L);
      try {
        m.removed(mc.player);
      } catch (Throwable ignored) {
      }
      com.openorigins.client.util.DebugLog.info("[bgmenu] closed window {} (title '{}')", id,
          lastSwallowedTitle);
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[bgmenu] close failed: {}", t.toString());
    }
    if (mc.gui.screen() instanceof com.openorigins.client.screen.HomePanelHost host) {
      host.rebuildHomeWidgets();
    }
  }
}
