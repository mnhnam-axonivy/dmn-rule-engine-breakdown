package com.axonivy.utils.rule.engine.mapping;

import java.lang.reflect.Array;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.axonivy.utils.rule.engine.mapping.internal.BeanProperties;
import com.axonivy.utils.rule.engine.mapping.internal.Temporals;

/**
 * Converts between process data and the JSON values of the DMN engine: texts, numbers, truth values, dates and times
 * as ISO texts, structures as maps and lists. See {@link DmnType} for the types of process data that are mapped. A
 * value of another type is refused, in both directions.
 *
 * <p>An input follows the type the model declares: a data class gives the components of its structure, the fields of
 * the same names, and nothing else. A result follows the type of the field it fills: a structure becomes a new object
 * of the data class of the field.</p>
 */
public final class ValueConverter {

  private interface Errors {
    String UNSUPPORTED_FIELD = "the field%s has the type %s. Supported are " + DmnType.JAVA_NAMES + ".";
    String UNSUPPORTED_TYPE = "the model declares a type that is not supported%s";
    String MISMATCH = "The value '%s' (%s) cannot be converted to %s%s";
    String NO_FIELD = "the data class %s has no field '%s'%s";
    String NOT_CREATED = "Cannot create an object of the data class %s: %s";
    String WRONG_TYPE = "the model declares a %s%s, but the value has the type %s";
  }

  /** A value of the process data that does not fit the type the model declares for it. */
  public static final class WrongType extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final String path;
    private final String declared;
    private final String actual;

    WrongType(String path, String declared, Object value) {
      super(Errors.WRONG_TYPE.formatted(declared, at(path), value.getClass().getSimpleName()));
      this.path = path;
      this.declared = declared;
      this.actual = value.getClass().getSimpleName();
    }

    /** @return where the value is, e.g. <code>customer.birthday</code> or <code>positions[0].city</code>; empty for the value itself */
    public String path() {
      return path;
    }

    /** @return the type the model declares there, e.g. <code>date</code> */
    public String declared() {
      return declared;
    }

    /** @return the simple name of the class of the value, e.g. <code>String</code> */
    public String actual() {
      return actual;
    }
  }

  private ValueConverter() {}

  /**
   * @param value a value of the process data
   * @param type the type the model declares for it
   * @return the value as JSON gives it to the DMN engine: a String, a Number, a Boolean, an ISO text for a date or a
   *         time, a Map for a structure, a List, or null
   * @throws WrongType if the value, or a part of it, does not fit the type
   * @throws IllegalArgumentException if a data class lacks a component of the structure, or the type is not supported
   */
  public static Object toJson(Object value, MappedType type) {
    return toJson(value, type, "");
  }

  private static Object toJson(Object value, MappedType type, String path) {
    if (value == null) {
      return null;
    }
    return switch (type) {
      case MappedType.Value simple -> valueToJson(value, simple.type(), path);
      case MappedType.Structure structure -> structureToJson(value, structure, path);
      case MappedType.ListOf list -> listToJson(value, list, path);
      case MappedType.Other _ -> throw new IllegalArgumentException(Errors.UNSUPPORTED_TYPE.formatted(at(path)));
    };
  }

  private static Object valueToJson(Object value, DmnType type, String path) {
    if (type.isTemporal()) {
      return Temporals.of(value).flatMap(temporal -> Temporals.toJson(temporal, type))
          .orElseThrow(() -> new WrongType(path, type.dmnName(), value));
    }
    if (DmnType.ofValue(value).orElse(null) != type) {
      throw new WrongType(path, type.dmnName(), value);
    }
    return value;
  }

  /** The components the structure declares, each from the field of the same name. */
  private static Map<String, Object> structureToJson(Object value, MappedType.Structure structure, String path) {
    if (!(value instanceof Map<?, ?>) && !isDataClass(value.getClass())) {
      throw new WrongType(path, structure.label(), value);
    }
    var json = new LinkedHashMap<String, Object>();
    structure.components().forEach((name, type) -> {
      String componentPath = path.isEmpty() ? name : path + "." + name;
      json.put(name, toJson(component(value, name, componentPath), type, componentPath));
    });
    return json;
  }

  private static Object component(Object value, String name, String path) {
    if (value instanceof Map<?, ?> map) {
      return map.get(name);
    }
    return BeanProperties.find(value.getClass(), name)
        .orElseThrow(() -> new IllegalArgumentException(
            Errors.NO_FIELD.formatted(value.getClass().getSimpleName(), name, at(path))))
        .read(value);
  }

  private static List<Object> listToJson(Object value, MappedType.ListOf list, String path) {
    List<Object> items = items(value).orElseThrow(() -> new WrongType(path, list.label(), value));
    var json = new ArrayList<Object>();
    for (int index = 0; index < items.size(); index++) {
      json.add(toJson(items.get(index), list.element(), path + "[" + index + "]"));
    }
    return json;
  }

  private static Optional<List<Object>> items(Object value) {
    if (value instanceof Collection<?> collection) {
      return Optional.of(new ArrayList<>(collection));
    }
    if (value.getClass().isArray()) {
      var items = new ArrayList<Object>();
      for (int index = 0; index < Array.getLength(value); index++) {
        items.add(Array.get(value, index));
      }
      return Optional.of(items);
    }
    return Optional.empty();
  }

  /**
   * @param json a value of a decision result
   * @param target the type of the process data field that takes the value
   * @return the value in the target type; null for no value
   * @throws IllegalArgumentException if the type of the field is not supported, or the value does not fit it
   */
  public static Object fromJson(Object json, Type target) {
    return fromJson(json, target, "");
  }

  private static Object fromJson(Object json, Type target, String path) {
    Class<?> raw = rawType(target);
    if (Collection.class.isAssignableFrom(raw)) {
      return listFromJson(json, target, raw, path);
    }
    var type = DmnType.ofJava(target);
    if (type.isPresent()) {
      return valueFromJson(json, type.get(), raw, path);
    }
    if (isDataClass(raw)) {
      return dataClassFromJson(json, raw, path);
    }
    throw unsupportedField(target, path);
  }

  private static Object valueFromJson(Object json, DmnType type, Class<?> target, String path) {
    if (json == null) {
      return null;
    }
    if (type.isTemporal()) {
      Optional<Temporal> temporal = json instanceof String text ? Temporals.parse(text) : Temporals.of(json);
      return temporal.flatMap(value -> Temporals.toField(value, target))
          .orElseThrow(() -> mismatch(json, target, path, null));
    }
    if (DmnType.ofValue(json).orElse(null) != type) {
      throw mismatch(json, target, path, null);
    }
    try {
      return type == DmnType.NUMBER ? toNumber((Number) json, target) : json;
    } catch (ArithmeticException ex) {
      throw mismatch(json, target, path, ex);
    }
  }

  /** A List field gets a List of Ivy, any other a java.util.List. */
  private static Object listFromJson(Object json, Type target, Class<?> raw, String path) {
    Type element = target instanceof ParameterizedType parameterized ? parameterized.getActualTypeArguments()[0] : Object.class;
    boolean ivyList = raw == ch.ivyteam.ivy.scripting.objects.List.class;
    if (!ivyList && !raw.isAssignableFrom(ArrayList.class) || !isMapped(element)) {
      throw unsupportedField(target, path);
    }
    if (json == null) {
      return null;
    }
    if (!(json instanceof List<?> items)) {
      throw mismatch(json, target, path, null);
    }
    var values = new ArrayList<Object>();
    for (int index = 0; index < items.size(); index++) {
      values.add(fromJson(items.get(index), element, path + "[" + index + "]"));
    }
    return ivyList ? ivyList(rawType(element), values) : values;
  }

  @SuppressWarnings("unchecked")
  private static Object ivyList(Class<?> element, List<Object> values) {
    return ch.ivyteam.ivy.scripting.objects.List.create((Class<Object>) element, values);
  }

  /** A new object of the data class: each entry of the structure goes to the field of its name. */
  private static Object dataClassFromJson(Object json, Class<?> dataClass, String path) {
    if (json == null) {
      return null;
    }
    if (!(json instanceof Map<?, ?> entries)) {
      throw mismatch(json, dataClass, path, null);
    }
    Object object = newObject(dataClass);
    for (var entry : entries.entrySet()) {
      String name = String.valueOf(entry.getKey());
      String componentPath = path.isEmpty() ? name : path + "." + name;
      var property = BeanProperties.find(dataClass, name).orElseThrow(() -> new IllegalArgumentException(
          Errors.NO_FIELD.formatted(dataClass.getSimpleName(), name, at(componentPath))));
      property.write(object, fromJson(entry.getValue(), property.type(), componentPath));
    }
    return object;
  }

  private static Object newObject(Class<?> dataClass) {
    try {
      return dataClass.getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException ex) {
      throw new IllegalArgumentException(Errors.NOT_CREATED.formatted(dataClass.getSimpleName(), ex.getMessage()), ex);
    }
  }

  /** @return whether a field of the type can take a result: a value, a data class or a list of them */
  private static boolean isMapped(Type type) {
    Class<?> raw = rawType(type);
    if (Collection.class.isAssignableFrom(raw)) {
      return type instanceof ParameterizedType parameterized && isMapped(parameterized.getActualTypeArguments()[0]);
    }
    return DmnType.ofJava(type).isPresent() || isDataClass(raw);
  }

  /** @return whether it is a data class of a project: no class of the JDK or of Axon Ivy, no enum, no interface */
  private static boolean isDataClass(Class<?> type) {
    return !type.isPrimitive() && !type.isEnum() && !type.isArray() && !type.isInterface()
        && !Modifier.isAbstract(type.getModifiers()) && !BeanProperties.isFrameworkClass(type);
  }

  /** @throws ArithmeticException if the number has decimals or is too large for a whole number type */
  private static Object toNumber(Number json, Class<?> type) {
    BigDecimal number = json instanceof BigDecimal decimal ? decimal : new BigDecimal(json.toString());
    if (type == Integer.class || type == int.class) {
      return number.intValueExact();
    }
    if (type == Long.class || type == long.class) {
      return number.longValueExact();
    }
    if (type == Double.class || type == double.class) {
      return number.doubleValue();
    }
    if (type == Float.class || type == float.class) {
      return number.floatValue();
    }
    if (type == Short.class || type == short.class) {
      return number.shortValueExact();
    }
    if (type == Byte.class || type == byte.class) {
      return number.byteValueExact();
    }
    if (type == BigInteger.class) {
      return number.toBigIntegerExact();
    }
    if (type == BigDecimal.class) {
      return number;
    }
    return wholeOrDecimal(number);
  }

  /** For java.lang.Number, the type of an Ivy 'Number' field: whole numbers stay whole. */
  private static Number wholeOrDecimal(BigDecimal number) {
    if (number.stripTrailingZeros().scale() > 0) {
      return number.doubleValue();
    }
    try {
      return number.intValueExact();
    } catch (ArithmeticException tooLarge) {
      try {
        return number.longValueExact();
      } catch (ArithmeticException evenLarger) {
        return number;
      }
    }
  }

  private static Class<?> rawType(Type type) {
    if (type instanceof Class<?> raw) {
      return raw;
    }
    if (type instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> raw) {
      return raw;
    }
    return Object.class;
  }

  private static String simpleName(Type type) {
    return type instanceof Class<?> raw ? raw.getSimpleName() : type.getTypeName();
  }

  /** @return where in a value, for a message: <code> in 'customer.birthday'</code>; nothing for the value itself */
  private static String at(String path) {
    return path.isEmpty() ? "" : " in '" + path + "'";
  }

  private static IllegalArgumentException unsupportedField(Type type, String path) {
    return new IllegalArgumentException(
        Errors.UNSUPPORTED_FIELD.formatted(path.isEmpty() ? "" : " '" + path + "'", simpleName(type)));
  }

  private static IllegalArgumentException mismatch(Object json, Type type, String path, Exception cause) {
    return new IllegalArgumentException(
        Errors.MISMATCH.formatted(json, json.getClass().getSimpleName(), simpleName(type), at(path)), cause);
  }
}
