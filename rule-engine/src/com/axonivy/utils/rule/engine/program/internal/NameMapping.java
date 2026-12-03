package com.axonivy.utils.rule.engine.program.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.axonivy.utils.rule.engine.mapping.FieldLocator;
import com.axonivy.utils.rule.engine.mapping.MappedType;

/**
 * The mapping of a Business Rule Task that maps nothing yet, e.g. one saved before its mask had a mapping: inputs and
 * results go to the fields with their names, as they did then.
 */
final class NameMapping {

  private interface Errors {
    String UNMAPPED = "No process data field found for the input(s) %s %s. The process data needs a field named like "
        + "each input, e.g. in.%s, or map the inputs in the Business Rule Task '%s'.";
  }

  /** The type of an input that the model does not declare. */
  private static final MappedType NO_TYPE = new MappedType.Other(null);

  private NameMapping() {}

  /**
   * @param types the type the model declares for each input, by its name
   * @param selectionDescription which decision the inputs belong to, for the message if one is missing
   */
  static Map<String, Object> input(List<String> names, Map<String, MappedType> types, ProcessData data,
      String selectionDescription, String elementName) {
    var input = new LinkedHashMap<String, Object>();
    var unmapped = new ArrayList<String>();
    for (String name : names) {
      var field = find(data, name);
      if (field.isEmpty()) {
        unmapped.add(name);
      } else {
        input.put(name, data.json(field.get().expression(), types.getOrDefault(name, NO_TYPE)));
      }
    }
    if (!unmapped.isEmpty()) {
      throw RuleErrors.mapping(Errors.UNMAPPED.formatted(unmapped, selectionDescription, unmapped.get(0), elementName));
    }
    return input;
  }

  /**
   * A result goes to the field named like its decision, if there is one. The structure that a table with several
   * output columns gives is unfolded: each entry goes to the field named like it, if there is one.
   */
  static void results(Map<String, Object> results, ProcessData data) {
    results.forEach((decision, value) -> {
      if (value instanceof Map<?, ?> structure) {
        structure.forEach((key, entry) -> write(data, String.valueOf(key), entry));
      } else {
        write(data, decision, value);
      }
    });
  }

  private static void write(ProcessData data, String name, Object value) {
    find(data, name).ifPresent(field -> data.write(field.expression(), value, field.type()));
  }

  private static Optional<FieldLocator.Field> find(ProcessData data, String name) {
    return data.type() == null ? Optional.empty() : FieldLocator.findByName(data.type(), ProcessData.VARIABLE, name);
  }
}
