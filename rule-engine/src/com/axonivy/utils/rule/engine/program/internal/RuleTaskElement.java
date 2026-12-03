package com.axonivy.utils.rule.engine.program.internal;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import ch.ivyteam.ivy.process.program.exec.ProgramContext;

/** The Business Rule Task in its process: its name and what its mask says. */
final class RuleTaskElement {

  private final ProgramContext context;

  RuleTaskElement(ProgramContext context) {
    this.context = context;
  }

  /** @return the name of the element, for a message */
  String name() {
    return StringUtils.normalizeSpace(context.element().name());
  }

  /** @return what the mapping of the element says for the key, or null if it is left empty */
  String mapping(String key) {
    return StringUtils.trimToNull(context.config().get(key));
  }

  /** @return the entries selected in the decision dropdown */
  List<String> selectedDecisions() {
    return context.config().getList(Conf.DECISION);
  }
}
