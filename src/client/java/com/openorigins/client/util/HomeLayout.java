package com.openorigins.client.util;

/**
 * Homes grid geometry. The available slot counts are fixed and each one has
 * its own shape: 5 slots are 5x1, 6 are 6x1, 12 are 6x2, 15 are 5x3, 18 are
 * 6x3 and 21 are 7x3 (rows x columns).
 */
public final class HomeLayout {
  private HomeLayout() {}

  /** Slot counts the - and + buttons move through, in order. */
  public static final int[] STEPS = {5, 6, 12, 15, 18, 21};

  public static final int MIN = 5;

  public static final int MAX = 21;

  /** rows x columns per slot count, in STEPS order. */
  private static final int[][] SHAPES = {{5, 1}, {6, 1}, {6, 2}, {5, 3}, {6, 3}, {7, 3}};

  /** Nearest allowed slot count; a value from an older config lands on a step. */
  public static int snap(int slots) {
    int best = MIN;
    int bestDiff = Integer.MAX_VALUE;
    for (int s : STEPS) {
      int d = Math.abs(s - slots);
      if (d < bestDiff) {
        bestDiff = d;
        best = s;
      }
    }
    return best;
  }

  /** Next step above (dir > 0) or below (dir < 0); the ends stay put. */
  public static int step(int slots, int dir) {
    if (dir > 0) {
      for (int s : STEPS) {
        if (slots < s) {
          return s;
        }
      }
      return MAX;
    }
    for (int i = STEPS.length - 1; i >= 0; i--) {
      if (slots > STEPS[i]) {
        return STEPS[i];
      }
    }
    return MIN;
  }

  public static int rows(int slots) {
    return shape(slots)[0];
  }

  public static int cols(int slots) {
    return shape(slots)[1];
  }

  private static int[] shape(int slots) {
    for (int i = 0; i < STEPS.length; i++) {
      if (STEPS[i] == slots) {
        return SHAPES[i];
      }
    }
    // Off-step counts only come from an unknown server capacity: fall back to
    // columns of six so every cell still gets a place.
    int rows = Math.min(6, Math.max(1, slots));
    return new int[] {rows, Math.max(1, (slots + rows - 1) / rows)};
  }
}
