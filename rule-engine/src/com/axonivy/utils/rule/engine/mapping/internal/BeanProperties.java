package com.axonivy.utils.rule.engine.mapping.internal;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reads and writes the properties of a data class with plain reflection: fields with a public getter, in declaration
 * order, and their public setters.
 */
public final class BeanProperties {

  /**
   * @param name property name, e.g. <code>purchaseAmount</code>
   * @param type declared type including generics, e.g. <code>List&lt;String&gt;</code>
   * @param setter the public setter; null if the property cannot be written
   */
  public record Property(String name, Type type, Method getter, Method setter) {

    public Object read(Object bean) {
      try {
        return getter.invoke(bean);
      } catch (ReflectiveOperationException ex) {
        throw new IllegalStateException(Errors.UNREADABLE.formatted(name, bean.getClass().getName()), ex);
      }
    }

    /** @throws IllegalArgumentException if the property has no setter */
    public void write(Object bean, Object value) {
      if (setter == null) {
        throw new IllegalArgumentException(Errors.NO_SETTER.formatted(name, bean.getClass().getSimpleName()));
      }
      try {
        setter.invoke(bean, value);
      } catch (ReflectiveOperationException ex) {
        throw new IllegalStateException(Errors.UNWRITABLE.formatted(name, bean.getClass().getName()), ex);
      }
    }
  }

  private interface Errors {
    String UNREADABLE = "Cannot read '%s' of %s";
    String UNWRITABLE = "Cannot write '%s' of %s";
    String NO_SETTER = "the field '%s' of %s has no setter";
  }

  private static final List<String> FRAMEWORK_PACKAGES = List.of("java.", "javax.", "jakarta.", "ch.ivyteam.");
  private static final List<String> GETTER_PREFIXES = List.of("get", "is");

  /** The properties of a class, found once: reflection on every field of a path for every evaluation is costly. */
  private static final ClassValue<Map<String, Property>> PROPERTIES = new ClassValue<>() {
    @Override
    protected Map<String, Property> computeValue(Class<?> type) {
      return Collections.unmodifiableMap(scan(type));
    }
  };

  private BeanProperties() {}

  /** @return the properties of the class, in the order of its fields; the list cannot be changed */
  public static List<Property> of(Class<?> beanClass) {
    return List.copyOf(PROPERTIES.get(beanClass).values());
  }

  public static Optional<Property> find(Class<?> beanClass, String name) {
    return Optional.ofNullable(PROPERTIES.get(beanClass).get(name));
  }

  public static Map<String, Property> byName(Class<?> beanClass) {
    return PROPERTIES.get(beanClass);
  }

  /** The properties of the declared fields first, in the order a developer expects; then those of getters only. */
  private static LinkedHashMap<String, Property> scan(Class<?> beanClass) {
    var properties = new LinkedHashMap<String, Property>();
    addFieldProperties(beanClass, properties);
    addGetterOnlyProperties(beanClass, properties);
    return properties;
  }

  private static void addFieldProperties(Class<?> beanClass, Map<String, Property> properties) {
    for (Class<?> type : hierarchy(beanClass)) {
      for (Field field : type.getDeclaredFields()) {
        if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
          getter(beanClass, field.getName())
              .ifPresent(getter -> properties.putIfAbsent(field.getName(), property(beanClass, field.getName(), getter)));
        }
      }
    }
  }

  private static void addGetterOnlyProperties(Class<?> beanClass, Map<String, Property> properties) {
    for (Method method : beanClass.getMethods()) {
      propertyName(method).ifPresent(name -> properties.putIfAbsent(name, property(beanClass, name, method)));
    }
  }

  private static Property property(Class<?> beanClass, String name, Method getter) {
    return new Property(name, getter.getGenericReturnType(), getter, setter(beanClass, name, getter.getReturnType()));
  }

  private static Method setter(Class<?> beanClass, String name, Class<?> type) {
    try {
      Method method = beanClass.getMethod("set" + capitalize(name), type);
      return Modifier.isStatic(method.getModifiers()) ? null : method;
    } catch (NoSuchMethodException ex) {
      return null;
    }
  }

  private static List<Class<?>> hierarchy(Class<?> beanClass) {
    var hierarchy = new ArrayList<Class<?>>();
    for (Class<?> type = beanClass; type != null && !isFrameworkClass(type); type = type.getSuperclass()) {
      hierarchy.add(0, type);
    }
    return hierarchy;
  }

  /** @return whether the class belongs to the JDK, Jakarta or Axon Ivy: it is no data class of a project */
  public static boolean isFrameworkClass(Class<?> type) {
    String name = type.getName();
    return FRAMEWORK_PACKAGES.stream().anyMatch(name::startsWith);
  }

  private static Optional<Method> getter(Class<?> beanClass, String field) {
    String suffix = capitalize(field);
    for (String prefix : GETTER_PREFIXES) {
      try {
        Method method = beanClass.getMethod(prefix + suffix);
        if (isGetter(method)) {
          return Optional.of(method);
        }
      } catch (NoSuchMethodException ex) {
        // try next prefix
      }
    }
    return Optional.empty();
  }

  private static Optional<String> propertyName(Method method) {
    if (!isGetter(method) || isFrameworkClass(method.getDeclaringClass())) {
      return Optional.empty();
    }
    String name = method.getName();
    String suffix = name.startsWith("get") ? name.substring(3) : name.substring(2);
    return Optional.of(suffix.substring(0, 1).toLowerCase(Locale.ROOT) + suffix.substring(1));
  }

  private static boolean isGetter(Method method) {
    if (Modifier.isStatic(method.getModifiers()) || !Modifier.isPublic(method.getModifiers())
        || method.getParameterCount() != 0 || method.getReturnType() == void.class) {
      return false;
    }
    String name = method.getName();
    if (name.startsWith("get") && name.length() > 3) {
      return true;
    }
    return name.startsWith("is") && name.length() > 2
        && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class);
  }

  private static String capitalize(String name) {
    return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
  }
}
