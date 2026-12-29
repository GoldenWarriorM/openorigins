package com.openorigins.client.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class RadialCustomTest {
  @Test
  void parsesHexColors() {
    assertEquals(0x5FB2FF, RadialCustom.parseColor("#5FB2FF"));
    assertEquals(0x5FB2FF, RadialCustom.parseColor("5fb2ff"));
    assertEquals(0xAABBCC, RadialCustom.parseColor("#abc"));
    assertNull(RadialCustom.parseColor(""));
    assertNull(RadialCustom.parseColor("xyz"));
    assertNull(RadialCustom.parseColor("#12345"));
    assertNull(RadialCustom.parseColor("#GGGGGG"));
    assertNull(RadialCustom.parseColor(null));
  }

  @Test
  void formatsColorsAsHex() {
    assertEquals("#05B2FF", RadialCustom.formatColor(0x05B2FF));
    assertEquals("#FFFFFF", RadialCustom.formatColor(0xFFFFFFFF));
    assertEquals("#000000", RadialCustom.formatColor(0));
  }

  @Test
  void autoColorIsStableAndOpaqueRgb() {
    int first = RadialCustom.autoColor("custom_1");
    assertEquals(first, RadialCustom.autoColor("custom_1"));
    assertNotEquals(first, RadialCustom.autoColor("custom_2"));
    assertTrue((first & 0xFF000000) == 0);
    assertTrue(first >= 0 && first <= 0xFFFFFF);
  }

  @Test
  void convertsBetweenRgbAndHsv() {
    int[] colors = {0x5FB2FF, 0xFF0000, 0x00FF00, 0x0000FF, 0xFFFFFF, 0x000000, 0x123456};
    for (int color : colors) {
      float[] hsv = RadialCustom.rgbToHsv(color);
      int back = RadialCustom.hsvToRgb(hsv[0], hsv[1], hsv[2]);
      assertEquals(color, back & 0xFFFFFF, "round trip " + Integer.toHexString(color));
    }
    assertEquals(0xFF0000, RadialCustom.hsvToRgb(0.0F, 1.0F, 1.0F));
    assertEquals(0xFFFFFF, RadialCustom.hsvToRgb(0.5F, 0.0F, 1.0F));
    assertEquals(0x000000, RadialCustom.hsvToRgb(0.25F, 1.0F, 0.0F));
  }

  @Test
  void buttonKeepsExplicitAndDefaultColors() {
    RadialCustom.Button automatic = new RadialCustom.Button("custom_1", "Shop", "shop",
        false, null, null);
    assertNull(automatic.color());
    RadialCustom.Button colored = new RadialCustom.Button("custom_1", "Shop", "shop",
        false, null, null, 0x123456);
    assertEquals(0x123456, colored.color());
  }
}
