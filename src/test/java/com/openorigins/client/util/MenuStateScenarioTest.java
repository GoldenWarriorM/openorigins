package com.openorigins.client.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Replays the incidents that shaped the background menu, on a fake clock:
 * every call carries `now`, so a slow server answer or a click landing in the
 * same tick is a test, not a report from the game.
 */
class MenuStateScenarioTest {
  private static final long T0 = 1_000_000L;
  /** The server's answer titles are glyphs, so they read as "not user facing". */
  private static final String GLYPH = "\u0001\u0010\u0011";
  private static final String BADGER = "\u0002\u0003";

  private static MenuState fetchSent(String command) {
    MenuState state = new MenuState();
    state.arm(command, T0);
    state.markAttempt();
    state.noteSent(T0);
    return state;
  }

  private static MenuState.OpenFacts glyph(int id, String title) {
    return new MenuState.OpenFacts(id, title, true, false, false, true);
  }

  /**
   * 2026-10-20: a /streaks fetch was armed in the same tick as the Badger NPC
   * click, before it went out. The task menu must be shown, not swallowed and
   * closed; the real answer, sent after the click, is still ours and stays
   * invisible.
   */
  @Test
  void npcClickBeforeOurFetchGoesOutKeepsItsMenu() {
    MenuState state = new MenuState();
    state.arm("streaks", T0);
    state.noteInteraction("badger", T0 + 50);

    MenuState.OpenDecision npc = state.onOpen(glyph(1, BADGER), T0 + 100);
    assertEquals(MenuState.Verdict.SHOW, npc.verdict());
    assertEquals("no-attempts", npc.reason());
    assertFalse(npc.disarm(), "our fetch keeps its claim: the answer may still come");
    assertTrue(state.ownedWindows().isEmpty(), "nothing of the player's was claimed");

    state.markAttempt();
    state.noteSent(T0 + 3000);
    MenuState.OpenDecision answer = state.onOpen(glyph(2, GLYPH), T0 + 3600);
    assertEquals(MenuState.Verdict.SWALLOW, answer.verdict());
    assertNull(state.commitCapture(2, GLYPH, T0 + 3000), "fresh id, nobody held it");
    assertEquals(Set.of(2), state.ownedWindows());

    assertEquals(2, state.finish(T0 + 3400));
    assertTrue(state.ownedWindows().isEmpty(), "the closed window left the ledger");
    assertEquals(MenuState.Mode.IDLE, state.mode());
  }

  /**
   * 2026-11-25: the join-time /navigator worlds went out one tick before the
   * player right-clicked a chest. The server answered in order, so its worlds
   * window opened first and, shown as the click's menu, flashed for a second
   * until the chest replaced it. It is our answer: swallow it and let the
   * chest open by itself.
   */
  @Test
  void answerOvertakingThePlayersChestIsSwallowed() {
    MenuState state = fetchSent("navigator worlds");
    state.noteInteraction("block", T0 + 50);

    MenuState.OpenDecision answer = state.onOpen(glyph(2, GLYPH), T0 + 120);
    assertEquals(MenuState.Verdict.SWALLOW, answer.verdict());
    assertEquals("answer-before-click", answer.reason());
    state.commitCapture(2, GLYPH, T0 + 120);

    MenuState.OpenFacts chest =
        new MenuState.OpenFacts(3, "Large Chest", true, true, false, true);
    MenuState.OpenDecision shown = state.onOpen(chest, T0 + 900);
    assertEquals(MenuState.Verdict.SHOW_REPLACING_OURS, shown.verdict());
    assertTrue(shown.disarm(), "the chest takes the window over");
  }

  /** A click long after our send is the player's: its menu stays visible. */
  @Test
  void clickLongAfterOurSendKeepsItsMenu() {
    MenuState state = fetchSent("navigator worlds");
    state.noteInteraction("block", T0 + 3000);

    MenuState.OpenDecision npc = state.onOpen(glyph(2, BADGER), T0 + 3100);
    assertEquals(MenuState.Verdict.SHOW, npc.verdict());
    assertEquals("interaction", npc.reason());
  }

  /**
   * 2026-11-17: the fetch went out a moment before the player's chest opened.
   * The fetch is dropped by the manual container and its late answer must be
   * closed, not shown over the chest, and it must leave no claim behind.
   */
  @Test
  void lateAnswerOverThePlayersChestIsClosed() {
    MenuState state = fetchSent("navigator worlds");
    state.noteInteraction("block", T0 + 150);
    state.noteManualContainer(T0 + 200);
    assertFalse(state.disarm(T0 + 200), "no window was captured, so nothing to close");
    assertEquals(MenuState.Mode.ORPHAN, state.mode());

    MenuState.OpenFacts overChest =
        new MenuState.OpenFacts(3, GLYPH, true, false, true, true);
    MenuState.OpenDecision late = state.onOpen(overChest, T0 + 3000);
    assertEquals(MenuState.Verdict.CLOSE_LATE_ANSWER, late.verdict());
    assertEquals(MenuState.Mode.IDLE, state.mode());
    assertTrue(state.ownedWindows().isEmpty());
  }

  /**
   * 2026-11-24: on 26.3 the server answered /navigator worlds at ~4s. The
   * give-up used to fire first and the unknown glyph title then failed every
   * check, so the navigator opened as a plain server menu.
   */
  @Test
  void answerAtFourSecondsIsStillSwallowed() {
    MenuState state = fetchSent("navigator worlds");
    assertNull(state.giveUp(T0 + 4001), "10s give-up must outlast a ~4s answer");

    MenuState.OpenDecision decision = state.onOpen(glyph(2, GLYPH), T0 + 4001);
    assertEquals(MenuState.Verdict.SWALLOW, decision.verdict());
    state.commitCapture(2, GLYPH, T0 + 4001);
    assertEquals(2, state.finish(T0 + 4300));
    assertTrue(state.ownedWindows().isEmpty());
  }

  /** The same incident when the answer arrives after the give-up. */
  @Test
  void answerAfterTheGiveUpIsAdoptedWithAnUnknownTitle() {
    MenuState state = fetchSent("navigator worlds");
    assertEquals("navigator worlds", state.giveUp(T0 + 10001));
    assertEquals(MenuState.Mode.ORPHAN, state.mode());
    assertTrue(state.ownedWindows().isEmpty());

    MenuState.OpenDecision adopted = state.onOpen(glyph(2, GLYPH), T0 + 10002);
    assertEquals(MenuState.Verdict.ADOPTED, adopted.verdict());
    state.commitCapture(2, GLYPH, T0 + 10002);
    assertEquals(Set.of(2), state.ownedWindows());

    assertEquals(2, state.finish(T0 + 10300));
    assertTrue(state.ownedWindows().isEmpty());
    assertEquals(MenuState.Mode.IDLE, state.mode());
  }

  /** A late answer is not adopted when something of the player's is in front. */
  @Test
  void lateAnswerIsNotAdoptedOverThePlayersOwnWindow() {
    MenuState state = fetchSent("navigator worlds");
    state.giveUp(T0 + 10001);

    MenuState.OpenFacts overOwn =
        new MenuState.OpenFacts(2, GLYPH, true, false, true, true);
    MenuState.OpenDecision decision = state.onOpen(overOwn, T0 + 10002);
    assertFalse(decision.verdict() == MenuState.Verdict.ADOPTED,
        "a window over the player's own container is never taken for ours");
    assertFalse(state.isCaptured());
    assertTrue(state.ownedWindows().isEmpty());
  }

  /**
   * 2026-12-06: the join-time /navigator worlds answer is titled with the pack's
   * glyph font around the player's name, so the ASCII check alone took it for a
   * container and "Open Worlds" popped in front of the player.
   */
  @Test
  void glyphTitleWithAPlayerNameIsStillOurAnswer() {
    String title = "\uEFF3\u0010\uEFF5GoldenWarriorM\uEFF6\uEFF5";
    assertFalse(MenuState.readableTitle(title));
    assertTrue(MenuState.readableTitle("Large Chest"));
    assertTrue(MenuState.readableTitle("Storage 2"));

    MenuState state = fetchSent("navigator worlds");
    MenuState.OpenFacts answer = new MenuState.OpenFacts(2, title, true,
        MenuState.readableTitle(title), false, true);
    MenuState.OpenDecision decision = state.onOpen(answer, T0 + 1000);
    assertEquals(MenuState.Verdict.SWALLOW, decision.verdict());
  }

  /** A second open while ours is captured drops our claim without closing it. */
  @Test
  void replacedWindowLeavesNoClaim() {
    MenuState state = fetchSent("homes");
    state.onOpen(glyph(2, GLYPH), T0 + 1000);
    state.commitCapture(2, GLYPH, T0 + 1000);

    MenuState.OpenDecision replaced = state.onOpen(glyph(2, BADGER), T0 + 2000);
    assertEquals(MenuState.Verdict.SHOW_REPLACING_OURS, replaced.verdict());
    assertTrue(replaced.disarm());
    state.disarm(T0 + 2000);
    assertTrue(state.ownedWindows().isEmpty(), "the id may now belong to the user");
    assertEquals(MenuState.Mode.IDLE, state.mode());
  }

  /** Every window ends up closed or released: no id stays claimed when idle. */
  @Test
  void noWindowStaysClaimedOnceTheFetchEnds() {
    MenuState state = fetchSent("streaks");
    state.onOpen(glyph(1, GLYPH), T0 + 1000);
    state.commitCapture(1, GLYPH, T0 + 1000);
    state.noteServerClose(1, T0 + 1500);
    assertTrue(state.ownedWindows().isEmpty());
    assertFalse(state.isArmed());
    assertEquals(-1, state.finish(T0 + 1600), "nothing left to close");
  }

  /** The right-click guard blocks a fetch in the tick the player opens a chest. */
  @Test
  void blockClickBlocksTheFetchAndExpires() {
    MenuState state = new MenuState();
    state.noteInteraction("block", T0);
    assertNotNull(state.armRefusal(T0 + 1000, true, false, false));
    assertTrue(state.armRefusal(T0 + 1000, true, false, false).contains("block"));
    assertNull(state.armRefusal(T0 + 3000, true, false, false));
  }
}
