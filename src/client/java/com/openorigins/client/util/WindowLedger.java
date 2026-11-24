package com.openorigins.client.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which server window id is ours, and for which command. The server recycles
 * ids (1-2-3), so an id means nothing on its own: the only safe rule is
 * "close and feed what we claimed, never what the player opened". Kept apart
 * from the menu state machine so the accounting is plain data.
 */
final class WindowLedger {
  /** The command that asked for a window, and when it was claimed. */
  record Entry(String command, long claimedAtMs) {}

  private final Map<Integer, Entry> owned = new LinkedHashMap<>();

  /**
   * Claims an id for a command. A non-null return means the server handed out
   * an id we already had: the older window is gone and must not be closed.
   */
  Entry claim(int id, String command, long now) {
    return owned.put(id, new Entry(command, now));
  }

  boolean owns(int id) {
    return owned.containsKey(id);
  }

  Entry entry(int id) {
    return owned.get(id);
  }

  java.util.Set<Integer> ids() {
    return java.util.Set.copyOf(owned.keySet());
  }

  /** Gives the id up; null means it was never ours. */
  Entry release(int id) {
    return owned.remove(id);
  }

  void clear() {
    owned.clear();
  }
}
