package com.axonivy.utils.rule.engine.program.internal;

import com.axonivy.utils.rule.engine.mapping.DmnType;

/** Words of the mask of the Business Rule Task. */
interface EditorTexts {

  /** In the tooltip of an input or a result of a type that is not supported, behind its type. */
  String NOT_SUPPORTED = "not supported: use " + DmnType.DMN_NAMES;
  String NO_TYPE = "no type";
  /** Separates the parts of a description in the mask, e.g. a type and that it is not supported. */
  String PART_SEPARATOR = " · ";
}
