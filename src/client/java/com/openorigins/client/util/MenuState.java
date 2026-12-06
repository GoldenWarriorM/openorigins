package com.openorigins.client.util;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * State and decisions of the silent background menu, with no game objects and
 * no clock of its own: every call carries `now`, so the historical incidents
 * can be replayed in a test.
 *
 * <p>One explicit state instead of inferring it from
 * `armed && menu == null` plus a handful of timers: on 2026-11-24 the answer
 * landed in the seam between "waiting" and "gave up" and was shown as a plain
 * server menu.
 */
final class MenuState {
  enum Mode {
    /** Nothing outstanding. */
    IDLE,
    /** A command is queued or sent, its window has not opened yet. */
    WAITING,
    /** Our server window is captured and fed, no screen is shown for it. */
    CAPTURED,
    /** We gave up waiting; a late answer may still be adopted. */
    ORPHAN
  }

  enum Verdict {
    /** Ours: the caller captures it and shows nothing. */
    SWALLOW,
    /** Ours, recognised after the give-up: capture and swallow too. */
    ADOPTED,
    /** Not ours: the caller lets the screen open. */
    SHOW,
    /** A second open while ours is captured: drop ours without closing. */
    SHOW_REPLACING_OURS,
    /** Our late answer over the player's own window: close that window id. */
    CLOSE_LATE_ANSWER
  }

  /** What the caller can tell about one server open, without any game logic. */
  record OpenFacts(int id, String title, boolean genericRows, boolean readableTitle,
      boolean userContainerOnScreen, boolean playerPresent) {}

  record OpenDecision(Verdict verdict, String reason, boolean disarm) {}

  static final long USER_QUIET_MS = 2500L;
  static final long GIVE_UP_MS = 10000L;
  static final long LATE_ANSWER_MS = 15000L;
  static final long INTERACT_GUARD_MS = 2500L;
  static final long ANSWER_RACE_MS = 1000L;
  static final long MANUAL_COOLDOWN_MS = 15000L;
  static final long DEADLINE_MS = 30000L;
  static final long ORPHAN_MS = 60000L;
  private static final int MAX_KNOWN_TITLES = 4;

  private Mode mode = Mode.IDLE;
  private String pendingCommand;
  private int attempts;
  private long armedAtMs;
  private long deadline;
  private long lastFetchSendMs;
  private long lastManualContainerMs;
  private long lastInteractMs;
  private String lastInteractName = "?";
  private long lastForeignCmdMs;
  private String lastForeignCommand;
  private int windowId = -1;
  private String orphanCommand;
  private long orphanUntilMs;
  private final WindowLedger ledger = new WindowLedger();
  private final Map<String, LinkedHashSet<String>> knownTitles = new HashMap<>();

  synchronized Mode mode() {
    return mode;
  }

  synchronized boolean isArmed() {
    return mode == Mode.WAITING || mode == Mode.CAPTURED;
  }

  synchronized boolean isCaptured() {
    return mode == Mode.CAPTURED;
  }

  synchronized int windowId() {
    return windowId;
  }

  synchronized String pendingCommand() {
    return pendingCommand;
  }

  synchronized String inFlightCommand() {
    return isArmed() ? pendingCommand : null;
  }

  synchronized int attempts() {
    return attempts;
  }

  synchronized boolean ownsWindow(int id) {
    return ledger.owns(id);
  }

  /** Window ids we still hold, for tests and diagnostics. */
  synchronized Set<Integer> ownedWindows() {
    return ledger.ids();
  }

  /**
   * Why a fetch may not start right now, or null when it may. The caller
   * supplies the facts that need a game client.
   */
  synchronized String armRefusal(long now, boolean connected, boolean screenOpen, boolean deadZone) {
    if (isArmed()) {
      return "a fetch is in flight";
    }
    if (!connected) {
      return "not connected";
    }
    if (screenOpen) {
      return "screen open";
    }
    if (now - lastManualContainerMs < MANUAL_COOLDOWN_MS) {
      return "manual container " + (now - lastManualContainerMs) / 1000 + "s ago";
    }
    if (afterInteraction(now)) {
      return "interaction with " + lastInteractName + " " + (now - lastInteractMs) + "ms ago";
    }
    if (deadZone) {
      return "dead zone";
    }
    return null;
  }

  synchronized void arm(String command, long now) {
    mode = Mode.WAITING;
    armedAtMs = now;
    deadline = now + DEADLINE_MS;
    windowId = -1;
    pendingCommand = command;
    attempts = 0;
    orphanCommand = null;
    orphanUntilMs = 0;
  }

  /** A menu command of ours left the client. */
  synchronized void noteSent(long now) {
    lastFetchSendMs = now;
  }

  /** The fetch command went out for the first time this arm. */
  synchronized void markAttempt() {
    attempts = 1;
  }

  /** Gives up on an unanswered command; returns it, or null while still waiting. */
  synchronized String giveUp(long now) {
    if (mode != Mode.WAITING || attempts == 0) {
      return null;
    }
    if (now - lastFetchSendMs <= GIVE_UP_MS) {
      return null;
    }
    String command = pendingCommand;
    disarm(now);
    return command;
  }

  /** True once the whole fetch overstayed its deadline. */
  synchronized boolean pastDeadline(long now) {
    return now > deadline;
  }

  /**
   * Drops the arm. Leaving with a command already sent keeps a claim on a late
   * answer; that claim is what lets the answer be adopted later.
   */
  synchronized boolean disarm(long now) {
    if (mode == Mode.WAITING && attempts > 0 && pendingCommand != null) {
      orphanCommand = pendingCommand;
      orphanUntilMs = now + ORPHAN_MS;
    } else {
      orphanCommand = null;
      orphanUntilMs = 0;
    }
    boolean droppedWindow = windowId >= 0 && ledger.release(windowId) != null;
    mode = orphanCommand != null ? Mode.ORPHAN : Mode.IDLE;
    windowId = -1;
    return droppedWindow;
  }

  /** Ends the fetch; returns the window id the caller still has to close. */
  synchronized int finish(long now) {
    int id = windowId;
    windowId = -1;
    mode = Mode.IDLE;
    orphanCommand = null;
    orphanUntilMs = 0;
    if (id >= 0) {
      ledger.release(id);
    }
    return id;
  }

  synchronized void forgetOrphan() {
    orphanCommand = null;
    orphanUntilMs = 0;
    mode = Mode.IDLE;
  }

  synchronized void noteServerClose(int id, long now) {
    ledger.release(id);
    if (mode == Mode.CAPTURED && id == windowId) {
      disarm(now);
    }
  }

  /** The user touched a real container: fetches back off for a while. */
  synchronized void noteManualContainer(long now) {
    lastManualContainerMs = now;
  }

  /** A quest completed: the user is done touching containers, drop the wait. */
  synchronized void clearManualCooldown() {
    lastManualContainerMs = 0;
  }

  synchronized void noteInteraction(String what, long now) {
    lastInteractMs = now;
    lastInteractName = what == null ? "?" : what;
  }

  synchronized void noteForeignCommand(String command, long now) {
    lastForeignCmdMs = now;
    lastForeignCommand = command == null ? null : command.strip().toLowerCase(Locale.ROOT);
  }

  synchronized void reset() {
    mode = Mode.IDLE;
    windowId = -1;
    pendingCommand = null;
    attempts = 0;
    orphanCommand = null;
    orphanUntilMs = 0;
    ledger.clear();
  }

  synchronized boolean userActive(long now) {
    if (now - lastForeignCmdMs >= 10000) {
      return false;
    }
    return !isNonMenuCommand(lastForeignCommand);
  }

  synchronized boolean afterInteraction(long now) {
    return now - lastInteractMs < INTERACT_GUARD_MS;
  }

  synchronized long lastForeignCmdMs() {
    return lastForeignCmdMs;
  }

  /**
   * A late answer to our own send counts as ours when the user only typed
   * non-menu commands (or nothing) since.
   */
  synchronized boolean lateOrphanOurs(long now) {
    if (now - lastFetchSendMs > 60000) {
      return false;
    }
    if (now - lastForeignCmdMs > 60000) {
      return true;
    }
    if (lastForeignCommand != null && (lastForeignCommand.equals("streaks")
        || lastForeignCommand.equals("homes") || lastForeignCommand.startsWith("navigator")
        || lastForeignCommand.equals("profile"))) {
      // The user asked for a menu themselves: its answer stays visible.
      return false;
    }
    return isNonMenuCommand(lastForeignCommand);
  }

  /**
   * User commands that never open a menu: an orphaned answer arriving after one
   * of these is still ours (2026-11-05: closing the Badger quest and
   * teleporting home with 'home base' let the /streaks answer through as a
   * chest menu). Menu-opening commands are absent on purpose.
   */
  static boolean isNonMenuCommand(String command) {
    if (command == null || command.isEmpty()) {
      return false;
    }
    return command.equals("realm tp") || command.equals("spawn")
        || command.startsWith("balloon ")
        || command.startsWith("home ") || command.equals("home")
        || command.startsWith("delhome ") || command.startsWith("sethome ")
        || command.equals("tpa") || command.startsWith("tpa ")
        || command.equals("tpaccept");
  }

  /** Decides what one server GUI open means. Pure: no game objects touched. */
  synchronized OpenDecision onOpen(OpenFacts facts, long now) {
    if (!isArmed() || mode == Mode.CAPTURED) {
      if (suppressLateAnswerOverUserWindow(facts, now)) {
        return new OpenDecision(Verdict.CLOSE_LATE_ANSWER, "late answer over user's container",
            false);
      }
      boolean adopted = false;
      if (!isArmed() && orphanCommand != null && now < orphanUntilMs
          && (!userActive(now) || lateOrphanOurs(now))) {
        if (facts.genericRows() && (titleKnownFor(orphanCommand, facts.title())
            || unclaimedAnswer(facts, now))) {
          adopted = true;
          mode = Mode.WAITING;
          attempts = 1;
          pendingCommand = orphanCommand;
          armedAtMs = now;
          deadline = now + DEADLINE_MS;
          orphanCommand = null;
          orphanUntilMs = 0;
        } else {
          forgetOrphan();
        }
      }
      if (!adopted) {
        if (mode == Mode.CAPTURED) {
          return new OpenDecision(Verdict.SHOW_REPLACING_OURS,
              "second open while ours is captured", true);
        }
        lastManualContainerMs = now;
        return new OpenDecision(Verdict.SHOW, "idle", false);
      }
      return new OpenDecision(Verdict.ADOPTED, "adopted-orphan", false);
    }
    if (attempts == 0) {
      return new OpenDecision(Verdict.SHOW, "no-attempts", false);
    }
    boolean knownAnswer = titleKnownFor(pendingCommand, facts.title());
    boolean skipUserChecks = knownAnswer || (mode == Mode.WAITING
        && now - lastManualContainerMs < MANUAL_COOLDOWN_MS && facts.userContainerOnScreen());
    if (!skipUserChecks && userActive(now)) {
      return new OpenDecision(Verdict.SHOW, "user-cmd", true);
    }
    if (!skipUserChecks && lastManualContainerMs > armedAtMs) {
      return new OpenDecision(Verdict.SHOW, "manual-activity", true);
    }
    if (!facts.playerPresent()) {
      return new OpenDecision(Verdict.SHOW, "no-player", true);
    }
    if (!skipUserChecks && facts.userContainerOnScreen()) {
      // A real server window is on screen: showing the answer honestly beats
      // swallowing it (the shown window may be dead server-side).
      return new OpenDecision(Verdict.SHOW, "screen-open", true);
    }
    if (afterInteraction(now) && !knownAnswer) {
      // The user just clicked an NPC or a block: this open is their menu, not
      // our answer. An answer that races the click is recognised by its title.
      if (racedOurAnswer(facts)) {
        return new OpenDecision(Verdict.SWALLOW, "answer-before-click", false);
      }
      return new OpenDecision(Verdict.SHOW, "interaction", false);
    }
    if (!facts.genericRows()) {
      return new OpenDecision(Verdict.SHOW, "not-generic", false);
    }
    if (facts.readableTitle()) {
      // Server GUIs use glyph-only titles; readable words mean a real container.
      return new OpenDecision(Verdict.SHOW, "readable-title", false);
    }
    return new OpenDecision(Verdict.SWALLOW, "swallowed", false);
  }

  /** Commits a swallowed open once the caller created the menu handle. */
  synchronized WindowLedger.Entry commitCapture(int id, String title, long now) {
    mode = Mode.CAPTURED;
    windowId = id;
    rememberTitle(pendingCommand, title);
    return ledger.claim(id, pendingCommand, now);
  }

  /** The caller could not create the menu: drop the capture attempt. */
  synchronized void abortCapture(long now) {
    disarm(now);
  }

  /**
   * A late answer whose glyph title we have never seen as this command's
   * answer. Taken for ours only while nothing of the player's is in front of
   * them and the send is recent (2026-11-24: the answer came after the give-up
   * and its unknown title failed the old check, so it was shown).
   */
  private boolean unclaimedAnswer(OpenFacts facts, long now) {
    if (now - lastFetchSendMs > LATE_ANSWER_MS) {
      return false;
    }
    return !facts.readableTitle() && !facts.userContainerOnScreen()
        && facts.playerPresent() && !afterInteraction(now) && !userActive(now);
  }

  /**
   * 2026-11-25: the join-time /navigator worlds went out one tick before the
   * player right-clicked a chest, and the server, answering in packet order,
   * opened its answer first. Shown as "the click's menu", that answer flashed
   * for a second until the chest replaced it. Our command was already on its
   * way when the click happened, so a glyph-titled generic window right after
   * that send is our answer; the clicked container is either readable ("Large
   * Chest") or opens after it.
   */
  private boolean racedOurAnswer(OpenFacts facts) {
    if (attempts == 0 || lastFetchSendMs > lastInteractMs) {
      return false;
    }
    if (lastInteractMs - lastFetchSendMs > ANSWER_RACE_MS) {
      return false;
    }
    return facts.genericRows() && !facts.readableTitle()
        && !facts.userContainerOnScreen() && facts.playerPresent();
  }

  private boolean suppressLateAnswerOverUserWindow(OpenFacts facts, long now) {
    if (orphanCommand == null || now >= orphanUntilMs) {
      return false;
    }
    if (!facts.genericRows() || facts.readableTitle() || afterInteraction(now)) {
      return false;
    }
    if (!facts.playerPresent() || !facts.userContainerOnScreen()) {
      return false;
    }
    forgetOrphan();
    lastManualContainerMs = now;
    ledger.release(facts.id());
    return true;
  }

  private void rememberTitle(String command, String title) {
    if (command == null || command.isEmpty() || title == null || title.isEmpty()
        || "?".equals(title)) {
      return;
    }
    LinkedHashSet<String> titles = knownTitles.computeIfAbsent(command, k -> new LinkedHashSet<>());
    if (!titles.remove(title) && titles.size() >= MAX_KNOWN_TITLES) {
      java.util.Iterator<String> it = titles.iterator();
      it.next();
      it.remove();
    }
    titles.add(title);
  }

  /**
   * Readable ASCII words in a title mean a real container ("Large Chest"), so
   * its window is the player's, never ours. A title drawn with the pack's glyph
   * font is not readable even when it embeds plain letters: on 2026-12-06 the
   * join-time /navigator worlds answer was titled with glyphs around
   * "GoldenWarriorM", the ASCII check alone took it for a container and the
   * "Open Worlds" menu popped in front of the player.
   */
  static boolean readableTitle(String title) {
    if (title == null) {
      return false;
    }
    boolean glyphs = false;
    boolean words = false;
    for (int i = 0; i < title.length(); i++) {
      char c = title.charAt(i);
      if (c < 0x20 || (c >= 0x7F && c <= 0x9F) || (c >= 0xE000 && c <= 0xF8FF)) {
        glyphs = true;
      } else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
          || (c >= '0' && c <= '9')) {
        words = true;
      }
    }
    return words && !glyphs;
  }

  private boolean titleKnownFor(String command, String title) {
    if (command == null || title == null) {
      return false;
    }
    Set<String> titles = knownTitles.get(command);
    return titles != null && titles.contains(title);
  }
}
