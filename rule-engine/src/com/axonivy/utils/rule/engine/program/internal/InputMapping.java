package com.axonivy.utils.rule.engine.program.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.axonivy.utils.rule.engine.mapping.MappedType;
import com.axonivy.utils.rule.engine.mapping.ValueConverter;

/** The inputs of a decision, read from the process data the mapping of the element chooses for each. */
final class InputMapping {

  private interface Errors {
    String UNMAPPED = "No process data for the input(s) %s of %s. Choose the process data of each input in the "
        + "section Input of the Business Rule Task '%s', e.g. in.order.amount.";
    String WRONG_INPUT = "%s of %s has the type %s, but %s gives a value of the type %s. Choose process data of that "
        + "type in the section Input of the Business Rule Task '%s'.";
    String THE_INPUT = "The input '%s'";
    String THE_COMPONENT = "The component '%s' of the input '%s'";
    String UNMAPPABLE = "Cannot map %s to the input '%s' of %s: %s. Check the section Input of the Business Rule "
        + "Task '%s'.";
  }

  /** The type of an input that the model does not declare. */
  private static final MappedType NO_TYPE = new MappedType.Other(null);

  private final RuleTaskElement element;
  private final RuleSelection selection;

  InputMapping(RuleTaskElement element, RuleSelection selection) {
    this.element = element;
    this.selection = selection;
  }

  /** @return whether the element maps one of the inputs */
  boolean mapsAny(List<String> inputs) {
    return inputs.stream().anyMatch(input -> element.mapping(selection.inputKey(input)) != null);
  }

  /**
   * @param types the type the model declares for each input, by its name
   * @return the value of every input: the process data chosen in the mapping, a field or a calculation, as the type
   *         of the input says
   */
  Map<String, Object> read(List<String> inputs, Map<String, MappedType> types, ProcessData data) {
    var values = new LinkedHashMap<String, Object>();
    var unmapped = new ArrayList<String>();
    for (String input : inputs) {
      String chosen = element.mapping(selection.inputKey(input));
      if (chosen == null) {
        unmapped.add(input);
      } else {
        values.put(input, json(input, types.getOrDefault(input, NO_TYPE), chosen, data.value(chosen)));
      }
    }
    if (!unmapped.isEmpty()) {
      throw RuleErrors.mapping(Errors.UNMAPPED.formatted(unmapped, selection.described(), element.name()));
    }
    return values;
  }

  /**
   * The model declares a type for the input, the process data has another one: a text for a number, for example, or a
   * text for the date of a component of a data class.
   */
  private Object json(String input, MappedType type, String chosen, Object value) {
    try {
      return ValueConverter.toJson(value, type);
    } catch (ValueConverter.WrongType ex) {
      boolean whole = ex.path().isEmpty();
      String subject = whole ? Errors.THE_INPUT.formatted(input) : Errors.THE_COMPONENT.formatted(ex.path(), input);
      String source = whole ? chosen : chosen + (ex.path().startsWith("[") ? "" : ".") + ex.path();
      throw RuleErrors.mapping(Errors.WRONG_INPUT.formatted(subject, selection.described(), ex.declared(), source,
          ex.actual(), element.name()), ex);
    } catch (IllegalArgumentException ex) {
      throw RuleErrors.mapping(Errors.UNMAPPABLE.formatted(chosen, input, selection.described(), ex.getMessage(),
          element.name()), ex);
    }
  }
}
