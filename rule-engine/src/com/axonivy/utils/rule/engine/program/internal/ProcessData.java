package com.axonivy.utils.rule.engine.program.internal;

import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;

import com.axonivy.utils.rule.engine.mapping.FieldLocator;
import com.axonivy.utils.rule.engine.mapping.MappedType;
import com.axonivy.utils.rule.engine.mapping.ValueConverter;

import ch.ivyteam.ivy.process.program.exec.ProgramContext;

/**
 * The process data of a Business Rule Task, read once per run: the values its inputs read and the fields its results
 * fill.
 */
class ProcessData {

  /** The variable of the process data in IvyScript. */
  static final String VARIABLE = "in";
  private static final String RESULT = "result";

  private interface Errors {
    String UNREADABLE = "Cannot read the input field %s: %s";
    String UNSUPPORTED = "Cannot map %s to an input: %s";
    String UNWRITABLE = "Cannot write the result to %s: %s";
  }

  private final ProgramContext context;
  private final Object data;

  ProcessData(ProgramContext context) {
    this.context = context;
    this.data = context.script().executeExpression(VARIABLE, Object.class).orElse(null);
  }

  /** @return the class of the process data, null if there is none */
  Class<?> type() {
    return data == null ? null : data.getClass();
  }

  /** @return the declared type of a field path like <code>in.order.discount</code>, empty for anything else */
  Optional<Type> fieldType(String expression) {
    return data != null && isFieldPath(expression) ? FieldLocator.typeOf(type(), expression) : Optional.empty();
  }

  /**
   * @param type the type the model declares for the input
   * @return the value of a field or of a calculation, as JSON gives it to the DMN engine, see
   *         {@link ValueConverter#toJson}. A value that does not fit the type is a mapping error.
   */
  Object json(String expression, MappedType type) {
    Object value = value(expression);
    try {
      return ValueConverter.toJson(value, type);
    } catch (IllegalArgumentException ex) {
      throw RuleErrors.mapping(Errors.UNSUPPORTED.formatted(expression, ex.getMessage()), ex);
    }
  }

  /** @return the value of a field or of a calculation, as the process data has it */
  Object value(String expression) {
    if (isFieldPath(expression)) {
      var value = FieldLocator.read(data, expression);
      if (value.isPresent()) {
        return value.get().orElse(null);
      }
    }
    // not a plain field path, e.g. a calculation: let IvyScript evaluate it
    try {
      return context.script().executeExpression(expression, Object.class).orElse(null);
    } catch (RuntimeException ex) {
      throw RuleErrors.mapping(Errors.UNREADABLE.formatted(expression, ex.getMessage()), ex);
    }
  }

  /**
   * @return whether the expression is a field of the process data, e.g. <code>in.member.purchaseAmount</code>: the
   *         variable and the names of fields, separated by dots. Anything else is a calculation.
   */
  private static boolean isFieldPath(String expression) {
    String[] parts = StringUtils.splitPreserveAllTokens(expression, '.');
    return parts != null && parts.length > 1 && VARIABLE.equals(parts[0])
        && Arrays.stream(parts).skip(1).allMatch(ProcessData::isFieldName);
  }

  private static boolean isFieldName(String name) {
    return !name.isEmpty() && isNameStart(name.charAt(0))
        && name.chars().allMatch(character -> isNameStart(character) || isDigit(character));
  }

  private static boolean isNameStart(int character) {
    return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z') || character == '_'
        || character == '$';
  }

  private static boolean isDigit(int character) {
    return character >= '0' && character <= '9';
  }

  /** Writes a result of the DMN engine to a field, converted to the type of the field. */
  void write(String expression, Object value, Type type) {
    Object converted;
    try {
      converted = ValueConverter.fromJson(value, type);
    } catch (IllegalArgumentException ex) {
      throw RuleErrors.mapping(Errors.UNWRITABLE.formatted(expression, ex.getMessage()), ex);
    }
    try {
      if (converted == null) {
        context.script().executeScript(expression + " = null;");
      } else {
        context.script().variable(RESULT, converted).executeScript(expression + " = " + RESULT + ";");
      }
    } catch (RuntimeException ex) {
      throw RuleErrors.mapping(Errors.UNWRITABLE.formatted(expression, ex.getMessage()), ex);
    }
  }
}
