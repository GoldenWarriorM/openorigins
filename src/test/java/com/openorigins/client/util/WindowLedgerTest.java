package com.openorigins.client.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The server recycles window ids, so ownership has to be remembered per id:
 * closing "our" id after reuse is how a player's chest gets closed.
 */
class WindowLedgerTest {
  @Test
  void aClaimedWindowIsOursUntilReleased() {
    WindowLedger ledger = new WindowLedger();
    assertFalse(ledger.owns(2));

    assertNull(ledger.claim(2, "navigator worlds", 1000L));
    assertTrue(ledger.owns(2));
    assertEquals("navigator worlds", ledger.entry(2).command());
    assertEquals(1000L, ledger.entry(2).claimedAtMs());

    assertEquals("navigator worlds", ledger.release(2).command());
    assertFalse(ledger.owns(2));
    assertNull(ledger.release(2), "a released id is not ours any more");
  }

  @Test
  void aRecycledIdReportsTheCommandThatHeldItBefore() {
    WindowLedger ledger = new WindowLedger();
    ledger.claim(1, "homes", 10L);
    // The server handed out id 1 again while we still thought we had it: the
    // old window is gone and its close must never be sent.
    assertEquals("homes", ledger.claim(1, "streaks", 20L).command());
    assertEquals("streaks", ledger.entry(1).command());
    assertEquals(1, ledger.size());
  }

  @Test
  void idsWeNeverClaimedCannotBeClosedByUs() {
    WindowLedger ledger = new WindowLedger();
    ledger.claim(3, "streaks", 5L);
    assertNull(ledger.entry(4));
    assertFalse(ledger.owns(4));
    // The player's own chest on another id stays untouched.
    assertTrue(ledger.owns(3));
  }

  @Test
  void clearingDropsEveryWindow() {
    WindowLedger ledger = new WindowLedger();
    ledger.claim(1, "homes", 1L);
    ledger.claim(2, "streaks", 2L);
    ledger.clear();
    assertEquals(0, ledger.size());
    assertFalse(ledger.owns(1));
    assertFalse(ledger.owns(2));
  }
}
