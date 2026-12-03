package com.axonivy.utils.rule.engine.program.internal;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;

import ch.ivyteam.ivy.environment.Ivy;

/** The results of the evaluated decisions, written to the fields the mapping of the element chooses for each. */
final class ResultMapping {

  private interface Errors {
    String NO_FIELD = "The result '%s' of decision '%s' goes to '%s', which is no field of the process data. Choose a "
        + "field in the section Output of the Business Rule Task '%s', e.g. in.order.discount.";
    String NOT_ONE_ROW = "The decision '%s' has the output columns %s, but its result is not one row of them: %s. The "
        + "Business Rule Task '%s' cannot fill a field per column from it.";
  }

  private interface Logs {
    String NOTHING_WRITTEN = "The Business Rule Task '%s' maps no result of %s to a field: the decision was "
        + "evaluated, nothing was written. Choose the fields in the section Output of its mask.";
  }

  private final RuleTaskElement element;
  private final RuleSelection selection;
  private final DmnModelInfo info;

  ResultMapping(RuleTaskElement element, RuleSelection selection, DmnModelInfo info) {
    this.element = element;
    this.selection = selection;
    this.info = info;
  }

  /** @return whether the element maps one of the results of the selected decisions */
  boolean mapsAny() {
    return selection.decisions(info).stream()
        .flatMap(decision -> decision.outputs().stream().map(output -> selection.outputKey(decision.name(), output.name())))
        .anyMatch(key -> element.mapping(key) != null);
  }

  /**
   * A decision with several output columns gives a structure: each entry goes to the field chosen for its column. Any
   * other decision gives one result, which goes to the field chosen for it. The model says which is which, not the
   * mapping: a column may be named like its decision.
   *
   * @param results the results of the evaluated decisions by their names
   */
  void write(Map<String, Object> results, ProcessData data) {
    int written = 0;
    for (var result : results.entrySet()) {
      String decision = result.getKey();
      List<String> columns = columns(decision);
      if (columns.isEmpty()) {
        written += write(decision, decision, result.getValue(), data);
      } else {
        Map<?, ?> row = row(decision, columns, result.getValue());
        for (String column : columns) {
          written += write(decision, column, row.get(column), data);
        }
      }
    }
    if (written == 0) {
      Ivy.log().warn(Logs.NOTHING_WRITTEN.formatted(element.name(), selection.described()));
    }
  }

  /** @return the output columns of a decision that has several, empty if it gives a single result */
  private List<String> columns(String decision) {
    var outputs = info.decision(decision).map(DmnModelInfo.Decision::outputs).orElse(List.of());
    return outputs.size() > 1 ? outputs.stream().map(DmnModelInfo.Output::name).toList() : List.of();
  }

  /** @return the entries of the one row a decision with several output columns gives; none if no rule matched */
  private Map<?, ?> row(String decision, List<String> columns, Object value) {
    if (value == null) {
      return Map.of();
    }
    if (value instanceof Map<?, ?> entries) {
      return entries;
    }
    throw RuleErrors.mapping(Errors.NOT_ONE_ROW.formatted(decision, columns, value, element.name()));
  }

  /** @return 1 if the result went to the field chosen for it, 0 if no field is chosen */
  private int write(String decision, String output, Object value, ProcessData data) {
    String target = element.mapping(selection.outputKey(decision, output));
    if (target == null) {
      return 0;
    }
    Type type = data.fieldType(target)
        .orElseThrow(() -> RuleErrors.mapping(Errors.NO_FIELD.formatted(output, decision, target, element.name())));
    data.write(target, value, type);
    return 1;
  }
}
