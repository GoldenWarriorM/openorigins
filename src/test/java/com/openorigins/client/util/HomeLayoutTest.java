package com.openorigins.client.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HomeLayoutTest {
  @Test
  void everyStepHasItsOwnShape() {
    int[][] expected = {{5, 1}, {6, 1}, {6, 2}, {5, 3}, {6, 3}, {7, 3}};
    for (int i = 0; i < HomeLayout.STEPS.length; i++) {
      int slots = HomeLayout.STEPS[i];
      assertEquals(expected[i][0], HomeLayout.rows(slots), "rows for " + slots);
      assertEquals(expected[i][1], HomeLayout.cols(slots), "cols for " + slots);
      assertTrue(HomeLayout.rows(slots) * HomeLayout.cols(slots) >= slots,
          "grid must hold every slot: " + slots);
    }
  }

  @Test
  void stepperWalksTheWholeList() {
    int[] seen = new int[HomeLayout.STEPS.length];
    int v = HomeLayout.MIN;
    for (int i = 0; i < seen.length; i++) {
      seen[i] = v;
      v = HomeLayout.step(v, 1);
    }
    assertArrayEquals(HomeLayout.STEPS, seen);
    assertEquals(HomeLayout.MAX, v);
    assertEquals(HomeLayout.MAX, HomeLayout.step(HomeLayout.MAX, 1));
    assertEquals(HomeLayout.MIN, HomeLayout.step(HomeLayout.MIN, -1));
  }

  @Test
  void legacyCountsSnapToAStep() {
    assertEquals(5, HomeLayout.snap(0));
    assertEquals(6, HomeLayout.snap(7));
    assertEquals(12, HomeLayout.snap(10));
    assertEquals(15, HomeLayout.snap(14));
    assertEquals(21, HomeLayout.snap(20));
    assertEquals(21, HomeLayout.snap(40));
  }
}
