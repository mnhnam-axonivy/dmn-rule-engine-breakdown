package com.axonivy.utils.rule.engine.mapping;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The type of an input or a result of a model as the connector maps it: a value of a {@link DmnType}, a structure of
 * components, a list, or another type, which is not supported. The parser of a .dmn file builds it from the item
 * definitions of the file. A structure that contains itself, e.g. a person with a parent, refers to itself.
 */
public sealed interface MappedType permits MappedType.Value, MappedType.Structure, MappedType.ListOf, MappedType.Other {

  /** The label of a structure. */
  String STRUCTURE = "structure";
  /** The start of the label of a list. */
  String LIST_OF = "list of ";
  /** The label of the elements of a list whose type is not declared. */
  String ANY = "Any";

  /**
   * @return the type for a reader: <code>string</code>, <code>date</code>, <code>structure</code>,
   *         <code>list of number</code>; null if the model declares no type
   */
  String label();

  /**
   * @return the type with the types of its components, to compare two types, e.g.
   *         <code>structure(tier: string, since: date)</code>
   */
  default String signature() {
    return signatureOf(this, new HashSet<>());
  }

  /**
   * @return why a part of the type is not supported, to follow the name of an input or a result: <code>has no
   *         type</code>, <code>has the type Any</code>, <code>has the type days and time duration in
   *         'customer.period'</code>; empty if every part is supported
   */
  default Optional<String> unsupported() {
    return unsupportedIn(this, "", new HashSet<>());
  }

  /** Each structure once: it may contain itself. */
  private static String signatureOf(MappedType type, Set<Structure> visited) {
    return switch (type) {
      case Value value -> value.label();
      case Other other -> other.name() == null ? ANY : other.name();
      case ListOf list -> LIST_OF + signatureOf(list.element(), visited);
      case Structure structure -> {
        if (!visited.add(structure)) {
          yield structure.name() == null ? STRUCTURE : structure.name();
        }
        yield structure.components().entrySet().stream()
            .map(component -> component.getKey() + ": " + signatureOf(component.getValue(), visited))
            .collect(Collectors.joining(", ", STRUCTURE + "(", ")"));
      }
    };
  }

  /** Each structure once: it may contain itself. */
  private static Optional<String> unsupportedIn(MappedType type, String path, Set<Structure> visited) {
    return switch (type) {
      case Value _ -> Optional.empty();
      case Other other -> Optional.of((other.name() == null ? "has no type" : "has the type " + other.name())
          + (path.isEmpty() ? "" : " in '" + path + "'"));
      case ListOf list -> unsupportedIn(list.element(), path, visited);
      case Structure structure -> {
        if (!visited.add(structure)) {
          yield Optional.empty();
        }
        yield structure.components().entrySet().stream()
            .map(component -> unsupportedIn(component.getValue(),
                path.isEmpty() ? component.getKey() : path + "." + component.getKey(), visited))
            .flatMap(Optional::stream)
            .findFirst();
      }
    };
  }

  /** A text, a number, a truth value, a date, a time or a date and time. */
  record Value(DmnType type) implements MappedType {

    @Override
    public String label() {
      return type.dmnName();
    }
  }

  /** A list whose elements have the same type. */
  record ListOf(MappedType element) implements MappedType {

    @Override
    public String label() {
      return LIST_OF + (element.label() == null ? ANY : element.label());
    }
  }

  /** A type that is not supported: a duration, Any, a function; no type at all if its name is null. */
  record Other(String name) implements MappedType {

    @Override
    public String label() {
      return name;
    }
  }

  /**
   * A structure, a data class of the process data: a value per component, by its name. Its components are added
   * while the parser reads the file, so that a component can refer to the structure itself.
   */
  final class Structure implements MappedType {

    private final String name;
    private final Map<String, MappedType> components = new LinkedHashMap<>();

    /** @param name the name of its item definition, e.g. <code>tInvoice</code>; null for a structure inside another */
    public Structure(String name) {
      this.name = name;
    }

    public String name() {
      return name;
    }

    /** @return the components in the order of the file; the map cannot be changed */
    public Map<String, MappedType> components() {
      return Collections.unmodifiableMap(components);
    }

    /** Only for the parser, while it reads the file. */
    public void addComponent(String componentName, MappedType type) {
      components.put(componentName, type);
    }

    @Override
    public String label() {
      return STRUCTURE;
    }

    @Override
    public String toString() {
      return signature();
    }
  }
}
