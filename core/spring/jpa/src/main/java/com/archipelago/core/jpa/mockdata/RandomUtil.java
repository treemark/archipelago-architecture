package com.archipelago.core.jpa.mockdata;

import java.util.Random;

public class RandomUtil {
  static Random random = new Random();

  public static <T extends Enum> T rand(Class<T> enumCls) {
    return enumCls.getEnumConstants()[random.nextInt(enumCls.getEnumConstants().length - 1)];
  }

  public static int rand(int low, int high) {
    return random.nextInt(high - low) + high;
  }
}
