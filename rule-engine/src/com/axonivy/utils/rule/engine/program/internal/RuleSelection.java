package com.axonivy.utils.rule.engine.program.internal;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;

import ch.ivyteam.ivy.environment.Ivy;

/** @param decision null for all decisions of the model */
record RuleSelection(String model, String decision) {

  private interface Errors {
    String NOTHING_SELECTED = "No decision selected. Choose a decision of a .dmn file in the Business Rule Task '%s'.";
    String NEW_DMN_GONE = "The Business Rule Task '%s' asks for 'New DMN...', which is no longer offered. Create the "
        + ".dmn file with Axon Ivy > New > DMN Rule in the menu of the project and select its decision.";
    String NO_DECISION = "%s has no decision '%s'. Its decisions are: %s";
    String VERSION = "Version %d of model '%s'";
    String FILE = "The file of model '%s'";
  }

  private interface Logs {
    String ONLY_ONE = "Only one decision is evaluated. Using %s and ignoring the others of %s";
  }

  /** Legacy dropdown value of 'New DMN...'. */
  private static final String NEW_DMN = "#create";

  static RuleSelection of(RuleTaskElement element) {
    List<String> selected = element.selectedDecisions();
    String value = selected.isEmpty() ? "" : StringUtils.trimToEmpty(selected.get(0));
    if (value.isEmpty()) {
      throw RuleErrors.mapping(Errors.NOTHING_SELECTED.formatted(element.name()));
    }
    if (selected.size() > 1) {
      Ivy.log().warn(Logs.ONLY_ONE.formatted(value, selected));
    }
    if (NEW_DMN.equals(value)) {
      throw RuleErrors.mapping(Errors.NEW_DMN_GONE.formatted(element.name()));
    }
    int separatorIndex = value.indexOf(Conf.SEPARATOR);
    String model = separatorIndex < 0 ? value : value.substring(0, separatorIndex);
    String decision = separatorIndex < 0 ? null : StringUtils.trimToNull(value.substring(separatorIndex + 1));
    return new RuleSelection(model.trim(), decision);
  }

  String choice() {
    return Conf.choice(model, decision);
  }

  String inputKey(String input) {
    return Conf.inputKey(choice(), input);
  }

  String outputKey(String decisionName, String output) {
    return Conf.outputKey(choice(), decisionName, output);
  }

  String described() {
    return decision == null ? "the model '" + model + "'" : "the decision '" + decision + "' in model '" + model + "'";
  }

  List<DmnModelInfo.Decision> decisions(DmnModelInfo info) {
    return decision == null ? info.decisions() : info.decision(decision).map(List::of).orElse(List.of());
  }

  /** A rule owner's active version may need other inputs than the project file. */
  List<String> inputNames(ModelVersion version, DmnModelInfo info) {
    return inputNames(Errors.VERSION.formatted(version.version(), model), info);
  }

  List<String> inputNames(DmnModelInfo info) {
    return inputNames(Errors.FILE.formatted(model), info);
  }

  private List<String> inputNames(String source, DmnModelInfo info) {
    if (decision == null) {
      return info.inputNames();
    }
    return info.decision(decision)
        .map(DmnModelInfo.Decision::requiredInputs)
        .orElseThrow(() -> new IllegalArgumentException(
            Errors.NO_DECISION.formatted(source, decision, info.decisionNames())));
  }
}
