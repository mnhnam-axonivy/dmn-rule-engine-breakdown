package com.axonivy.utils.rule.engine.utils;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;

import ch.ivyteam.ivy.environment.Ivy;

public final class IvyVar {

  private IvyVar() {}

  public static boolean bool(String name, boolean defaultValue) {
    String value = StringUtils.trimToEmpty(Ivy.var().get(name));
    if (Boolean.TRUE.toString().equalsIgnoreCase(value)) {
      return true;
    }
    if (Boolean.FALSE.toString().equalsIgnoreCase(value)) {
      return false;
    }
    return defaultValue;
  }

  public static double decimal(String name, double defaultValue) {
    return NumberUtils.toDouble(StringUtils.trimToEmpty(Ivy.var().get(name)), defaultValue);
  }

  public static String text(String name) {
    return StringUtils.trimToNull(Ivy.var().get(name));
  }
}
