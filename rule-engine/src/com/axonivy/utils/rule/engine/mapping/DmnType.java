package com.axonivy.utils.rule.engine.mapping;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;

import ch.ivyteam.ivy.scripting.objects.Date;
import ch.ivyteam.ivy.scripting.objects.DateTime;
import ch.ivyteam.ivy.scripting.objects.Time;

/**
 * The values of the type mapping: a text, a number, a truth value, a date, a time and a date and time. Each is a type
 * of DMN, and the types of process data that are mapped to it. Structures and lists of them are mapped too, see
 * {@link MappedType}.
 *
 * <table>
 * <caption>The supported types</caption>
 * <tr><th>DMN</th><th>Process data</th></tr>
 * <tr><td>string</td><td>String</td></tr>
 * <tr><td>boolean</td><td>Boolean, boolean</td></tr>
 * <tr><td>number</td><td>Number, Integer, Long, Short, Byte, Double, Float, BigDecimal, BigInteger and their
 * primitives</td></tr>
 * <tr><td>date</td><td>Date, java.time.LocalDate</td></tr>
 * <tr><td>time</td><td>Time, java.time.LocalTime</td></tr>
 * <tr><td>date and time</td><td>DateTime, java.util.Date, java.time.LocalDateTime</td></tr>
 * <tr><td>a structure</td><td>a data class: each component of the structure is the field of the same name</td></tr>
 * <tr><td>a list</td><td>List, java.util.List</td></tr>
 * </table>
 *
 * <p>Every other type is refused: a duration, an enum, and an input or result of a model that declares no type or
 * <code>Any</code>. The checks are in {@link ValueConverter} (the values of a Business Rule Task) and in
 * {@link com.axonivy.utils.rule.engine.dmn.UnsupportedTypes} (the types a model declares). New DMN Rule of the VS Code
 * extension in rule-engine-vscode maps the fields of data classes the same way, see its
 * extension/src/data-classes/java-types.ts.</p>
 */
public enum DmnType {

  STRING("string", String.class),
  BOOLEAN("boolean", Boolean.class),
  NUMBER("number", Number.class),
  DATE("date", null),
  TIME("time", null),
  DATE_AND_TIME("date and time", null);

  /** The supported types as a .dmn file names them, for a message. */
  public static final String DMN_NAMES = "string, number, boolean, date, time, date and time, structures and lists";
  /** The supported types as process data has them, for a message. */
  public static final String JAVA_NAMES = "String, Boolean, Number (Integer, Long, Double, BigDecimal and the like), "
      + "Date, Time, DateTime, java.util.Date, LocalDate, LocalTime, LocalDateTime, data classes and lists";

  /** DMN 1.1 named a date and time so. */
  private static final String DATE_AND_TIME_ALIAS = "dateTime";

  private static final Set<Class<?>> BOOLEANS = Set.of(Boolean.class, boolean.class);
  private static final Set<Class<?>> NUMBERS = Set.of(
      Number.class, Integer.class, Long.class, Short.class, Byte.class, Double.class, Float.class,
      BigDecimal.class, BigInteger.class,
      int.class, long.class, short.class, byte.class, double.class, float.class);
  private static final Set<Class<?>> DATES = Set.of(Date.class, LocalDate.class);
  private static final Set<Class<?>> TIMES = Set.of(Time.class, LocalTime.class);
  private static final Set<Class<?>> DATES_AND_TIMES = Set.of(DateTime.class, java.util.Date.class, LocalDateTime.class);

  private final String dmnName;
  private final Class<?> ivyType;

  DmnType(String dmnName, Class<?> ivyType) {
    this.dmnName = dmnName;
    this.ivyType = ivyType;
  }

  /** @return the name of the type in a .dmn file, e.g. <code>number</code> */
  public String dmnName() {
    return dmnName;
  }

  /**
   * @return the Ivy type that takes every value of this type: the mask of the Business Rule Task requires it. Null if
   *         process data of several types fits, e.g. a Date or a LocalDate for a date.
   */
  public Class<?> ivyType() {
    return ivyType;
  }

  /** @return whether it is a date, a time or a date and time */
  public boolean isTemporal() {
    return this == DATE || this == TIME || this == DATE_AND_TIME;
  }

  /**
   * @param name the type of an input or result as {@link com.axonivy.utils.rule.engine.dmn.DmnModelInfo} reads it
   * @return the type of that name; empty for every other type, also for none and for Any
   */
  public static Optional<DmnType> ofDmn(String name) {
    if (DATE_AND_TIME_ALIAS.equals(name)) {
      return Optional.of(DATE_AND_TIME);
    }
    for (DmnType type : values()) {
      if (type.dmnName.equals(name)) {
        return Optional.of(type);
      }
    }
    return Optional.empty();
  }

  /**
   * @param type the declared type of a field of the process data
   * @return the DMN type of its values; empty for a data class, a list and a type that is not supported
   */
  public static Optional<DmnType> ofJava(Type type) {
    if (type == String.class) {
      return Optional.of(STRING);
    }
    if (BOOLEANS.contains(type)) {
      return Optional.of(BOOLEAN);
    }
    if (NUMBERS.contains(type)) {
      return Optional.of(NUMBER);
    }
    if (DATES.contains(type)) {
      return Optional.of(DATE);
    }
    if (TIMES.contains(type)) {
      return Optional.of(TIME);
    }
    if (DATES_AND_TIMES.contains(type)) {
      return Optional.of(DATE_AND_TIME);
    }
    return Optional.empty();
  }

  /** @return the DMN type of a value of the process data; empty for null and for a value of another type */
  public static Optional<DmnType> ofValue(Object value) {
    return value == null ? Optional.empty() : ofJava(value.getClass());
  }
}
