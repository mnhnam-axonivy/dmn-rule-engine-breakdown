package com.axonivy.utils.rule.engine.mapping;

import java.util.Set;

/**
 * The way back from the name of a DMN input or result to the field it was named after. New DMN Rule of the Designer
 * names an input like its field; a field named like a word of FEEL gets a suffix there.
 */
public final class FeelNames {

  /** Words of the FEEL grammar. A variable with one of these names cannot be referenced in an expression. */
  private static final Set<String> KEYWORDS = Set.of(
      "and", "between", "else", "every", "external", "false", "for", "function", "if", "in", "instance",
      "not", "null", "of", "or", "return", "satisfies", "some", "then", "true");

  /** Suffix that makes a reserved word a usable name, e.g. <code>function</code> becomes <code>function_</code>. */
  public static final String RESERVED_SUFFIX = "_";

  private FeelNames() {}

  public static boolean isReserved(String name) {
    return name != null && KEYWORDS.contains(name);
  }

  /**
   * @return the field name a FEEL name was derived from, e.g. <code>function</code> for <code>function_</code>
   */
  public static String toFieldName(String feelName) {
    if (feelName != null && feelName.endsWith(RESERVED_SUFFIX)) {
      var stripped = feelName.substring(0, feelName.length() - RESERVED_SUFFIX.length());
      if (isReserved(stripped)) {
        return stripped;
      }
    }
    return feelName;
  }
}
