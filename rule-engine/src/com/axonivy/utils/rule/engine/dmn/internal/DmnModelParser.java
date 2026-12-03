package com.axonivy.utils.rule.engine.dmn.internal;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.DmnModelInfo.Decision;
import com.axonivy.utils.rule.engine.dmn.DmnModelInfo.Input;
import com.axonivy.utils.rule.engine.dmn.DmnModelInfo.Output;
import com.axonivy.utils.rule.engine.mapping.DmnType;
import com.axonivy.utils.rule.engine.mapping.MappedType;

/** Reads the decisions and inputs of a .dmn file with the XML parser of the JDK. */
public final class DmnModelParser {

  private interface Elements {
    String DEFINITIONS = "definitions";
    String ITEM_DEFINITION = "itemDefinition";
    String ITEM_COMPONENT = "itemComponent";
    String TYPE_REF = "typeRef";
    String INPUT_DATA = "inputData";
    String DECISION = "decision";
    String DECISION_TABLE = "decisionTable";
    String OUTPUT = "output";
    String VARIABLE = "variable";
    String INFORMATION_REQUIREMENT = "informationRequirement";
    String REQUIRED_INPUT = "requiredInput";
    String REQUIRED_DECISION = "requiredDecision";
  }

  private interface Attributes {
    String ID = "id";
    String NAME = "name";
    String LABEL = "label";
    String NAMESPACE = "namespace";
    String TYPE_REF = "typeRef";
    String HIT_POLICY = "hitPolicy";
    String AGGREGATION = "aggregation";
    String HREF = "href";
    String IS_COLLECTION = "isCollection";
  }

  /** The hit policies of a decision table that give every matching rule: its result is a list. */
  private static final Set<String> HIT_POLICIES_OF_A_LIST = Set.of("COLLECT", "RULE ORDER", "OUTPUT ORDER");

  private interface Errors {
    String NOT_DMN = "Not a DMN file: the root element is <%s>";
    String UNREADABLE = "Not a readable DMN file: %s";
  }

  private record Requirements(List<String> inputIds, List<String> decisionIds) {}

  /**
   * The types of a file: a FEEL type as it is (<code>number</code>, <code>date and time</code>), an item definition
   * resolved to what it stands for (<code>tSupplierRating</code> → <code>string</code>), with the components of a
   * structure and the elements of a collection. Each item definition is read once: a structure may contain itself.
   */
  private static final class TypeReader {

    private final Map<String, Element> itemDefinitions;
    private final Map<String, MappedType> read = new HashMap<>();

    TypeReader(Map<String, Element> itemDefinitions) {
      this.itemDefinitions = itemDefinitions;
    }

    MappedType of(String typeRef) {
      if (typeRef == null || typeRef.isBlank()) {
        return new MappedType.Other(null);
      }
      String name = typeRef.strip();
      int prefixEnd = name.indexOf(':');
      if (prefixEnd > 0 && !itemDefinitions.containsKey(name)) {
        name = name.substring(prefixEnd + 1); // feel:string, or a type of a namespace of the file
      }
      Element item = itemDefinitions.get(name);
      if (item == null) {
        String feelType = name;
        return DmnType.ofDmn(feelType).<MappedType>map(MappedType.Value::new)
            .orElseGet(() -> new MappedType.Other(feelType));
      }
      MappedType known = read.get(name);
      return known != null ? known : definition(item, name);
    }

    /**
     * @param item an item definition, or an item component of a structure
     * @param name the name of the item definition; null for a component
     */
    private MappedType definition(Element item, String name) {
      boolean collection = "true".equals(item.getAttribute(Attributes.IS_COLLECTION));
      List<Element> components = childrenNamed(item, Elements.ITEM_COMPONENT);
      if (!components.isEmpty()) {
        var structure = new MappedType.Structure(name);
        MappedType type = collection ? new MappedType.ListOf(structure) : structure;
        remember(name, type); // before its components: one of them may be the structure itself
        components.forEach(component -> structure.addComponent(component.getAttribute(Attributes.NAME),
            definition(component, null)));
        return type;
      }
      remember(name, new MappedType.Other(name)); // a definition that refers to itself stands for nothing
      MappedType base = childrenNamed(item, Elements.TYPE_REF).stream().findFirst()
          .map(typeRef -> of(typeRef.getTextContent()))
          .orElseGet(() -> new MappedType.Other(name));
      MappedType type = collection ? new MappedType.ListOf(base) : base;
      remember(name, type);
      return type;
    }

    private void remember(String name, MappedType type) {
      if (name != null) {
        read.put(name, type);
      }
    }
  }

  private DmnModelParser() {}

  /** @throws IllegalArgumentException if the content is not a DMN file */
  public static DmnModelInfo parse(String xml) {
    Element definitions = definitions(xml);
    var types = new TypeReader(itemDefinitions(definitions));
    List<Input> inputs = inputs(definitions, types);
    List<Decision> decisions = decisions(definitions, types, inputs);
    return new DmnModelInfo(definitions.getAttribute(Attributes.NAME), definitions.getAttribute(Attributes.NAMESPACE),
        inputs, decisions);
  }

  private static Map<String, Element> itemDefinitions(Element definitions) {
    var itemDefinitions = new HashMap<String, Element>();
    childrenNamed(definitions, Elements.ITEM_DEFINITION)
        .forEach(item -> itemDefinitions.put(item.getAttribute(Attributes.NAME), item));
    return itemDefinitions;
  }

  private static List<Input> inputs(Element definitions, TypeReader types) {
    return childrenNamed(definitions, Elements.INPUT_DATA).stream()
        .map(input -> {
          String typeRef = variableType(input);
          return new Input(input.getAttribute(Attributes.ID), input.getAttribute(Attributes.NAME), typeRef,
              types.of(typeRef));
        })
        .toList();
  }

  private static List<Decision> decisions(Element definitions, TypeReader types, List<Input> inputs) {
    List<Element> decisionElements = childrenNamed(definitions, Elements.DECISION);
    var requirementsById = new HashMap<String, Requirements>();
    decisionElements.forEach(decision -> requirementsById.put(decision.getAttribute(Attributes.ID), requirements(decision)));
    var inputNamesById = new HashMap<String, String>();
    inputs.forEach(input -> inputNamesById.put(input.id(), input.name()));
    return decisionElements.stream()
        .map(decision -> {
          var inputIds = new LinkedHashSet<String>();
          collectInputs(decision.getAttribute(Attributes.ID), requirementsById, inputIds, new LinkedHashSet<>());
          List<String> requiredInputs = inputIds.stream().map(inputNamesById::get).filter(Objects::nonNull).toList();
          return new Decision(decision.getAttribute(Attributes.ID), decision.getAttribute(Attributes.NAME),
              variableType(decision), requiredInputs, outputs(decision, types));
        })
        .toList();
  }

  /**
   * One result named like the decision; or, when its decision table has several output columns, the entries of the
   * structure it gives, named like the columns. A table that gives every matching rule gives one result too: a list,
   * of its rows or of the values of its one column.
   */
  private static List<Output> outputs(Element decision, TypeReader types) {
    String name = decision.getAttribute(Attributes.NAME);
    String typeRef = variableType(decision);
    for (Element table : childrenNamed(decision, Elements.DECISION_TABLE)) {
      List<Element> columns = childrenNamed(table, Elements.OUTPUT);
      boolean everyRule = givesEveryRule(table);
      if (columns.size() > 1) {
        var row = row(columns, types, types.of(typeRef));
        return everyRule ? List.of(new Output(name, new MappedType.ListOf(row)))
            : row.components().entrySet().stream().map(column -> new Output(column.getKey(), column.getValue())).toList();
      }
      if (typeRef == null && columns.size() == 1) {
        typeRef = columns.get(0).getAttribute(Attributes.TYPE_REF);
      }
      if (everyRule) {
        return List.of(new Output(name, listOf(types.of(typeRef))));
      }
    }
    return List.of(new Output(name, types.of(typeRef)));
  }

  /**
   * The row of a table with several output columns: a structure with a component per column. A column without a type
   * has the type of the component of the same name of the type of its decision, if it has one.
   */
  private static MappedType.Structure row(List<Element> columns, TypeReader types, MappedType decisionType) {
    var row = new MappedType.Structure(null);
    for (Element column : columns) {
      String name = column.hasAttribute(Attributes.NAME) ? column.getAttribute(Attributes.NAME)
          : column.getAttribute(Attributes.LABEL);
      MappedType type = types.of(column.getAttribute(Attributes.TYPE_REF));
      if (type instanceof MappedType.Other other && other.name() == null
          && decisionType instanceof MappedType.Structure structure && structure.components().containsKey(name)) {
        type = structure.components().get(name);
      }
      row.addComponent(name, type);
    }
    return row;
  }

  /** @return whether the table gives a list: every matching rule, not aggregated to one value like their sum */
  private static boolean givesEveryRule(Element table) {
    return HIT_POLICIES_OF_A_LIST.contains(table.getAttribute(Attributes.HIT_POLICY))
        && !table.hasAttribute(Attributes.AGGREGATION);
  }

  /** @return the type of a list of that type; the type itself if the file declares the list already */
  private static MappedType listOf(MappedType type) {
    return type instanceof MappedType.ListOf ? type : new MappedType.ListOf(type);
  }

  private static Requirements requirements(Element decision) {
    var inputIds = new ArrayList<String>();
    var decisionIds = new ArrayList<String>();
    for (Element requirement : childrenNamed(decision, Elements.INFORMATION_REQUIREMENT)) {
      for (Element required : children(requirement)) {
        String id = idOf(required.getAttribute(Attributes.HREF));
        if (Elements.REQUIRED_INPUT.equals(required.getLocalName())) {
          inputIds.add(id);
        } else if (Elements.REQUIRED_DECISION.equals(required.getLocalName())) {
          decisionIds.add(id);
        }
      }
    }
    return new Requirements(inputIds, decisionIds);
  }

  private static void collectInputs(String decisionId, Map<String, Requirements> requirementsById, Set<String> inputIds,
      Set<String> visitedDecisionIds) {
    if (!visitedDecisionIds.add(decisionId)) {
      return;
    }
    var requirements = requirementsById.get(decisionId);
    if (requirements == null) {
      return;
    }
    inputIds.addAll(requirements.inputIds());
    requirements.decisionIds().forEach(id -> collectInputs(id, requirementsById, inputIds, visitedDecisionIds));
  }

  private static String idOf(String href) {
    int hashIndex = href.lastIndexOf('#');
    return hashIndex < 0 ? href : href.substring(hashIndex + 1);
  }

  private static String variableType(Element element) {
    return childrenNamed(element, Elements.VARIABLE).stream()
        .findFirst()
        .filter(variable -> variable.hasAttribute(Attributes.TYPE_REF))
        .map(variable -> variable.getAttribute(Attributes.TYPE_REF))
        .orElse(null);
  }

  private static List<Element> childrenNamed(Element parent, String localName) {
    return children(parent).stream().filter(child -> localName.equals(child.getLocalName())).toList();
  }

  private static List<Element> children(Element parent) {
    var children = new ArrayList<Element>();
    for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (node instanceof Element element && element.getLocalName() != null) {
        children.add(element);
      }
    }
    return children;
  }

  private static Element definitions(String xml) {
    Element root = parseXml(xml);
    if (!Elements.DEFINITIONS.equals(root.getLocalName())) {
      throw new IllegalArgumentException(Errors.NOT_DMN.formatted(root.getNodeName()));
    }
    return root;
  }

  private static Element parseXml(String xml) {
    try {
      var factory = DocumentBuilderFactory.newInstance();
      factory.setNamespaceAware(true);
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setXIncludeAware(false);
      factory.setExpandEntityReferences(false);
      var builder = factory.newDocumentBuilder();
      builder.setErrorHandler(null);
      return builder.parse(new InputSource(new StringReader(xml))).getDocumentElement();
    } catch (ParserConfigurationException | SAXException | IOException | RuntimeException ex) {
      throw new IllegalArgumentException(Errors.UNREADABLE.formatted(ex.getMessage()), ex);
    }
  }
}
