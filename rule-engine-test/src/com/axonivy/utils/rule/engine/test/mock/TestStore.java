package com.axonivy.utils.rule.engine.test.mock;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import com.axonivy.utils.rule.engine.version.ModelDeployer;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;
import com.axonivy.utils.rule.engine.version.entity.RegisterVersionRequest;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;

import ch.ivyteam.ivy.application.project.Project;

public final class TestStore {

  private TestStore() {}

  public static void clear() {
    var store = VersionStore.current();
    store.models().forEach(store::delete);
    ModelDeployer.reset();
  }

  public static ModelVersion store(String model, String decision, String... inputs) {
    return store(model, dmn(model, decision, inputs), VersionSource.API, null);
  }

  public static ModelVersion store(String model, String dmn, VersionSource source, Boolean activate) {
    return VersionStore.current().register(model, RegisterVersionRequest.builder()
        .content(dmn)
        .author("test")
        .source(source)
        .activate(activate)
        .build());
  }

  /**
   * @param columns the output columns of its table, as <code>name</code> or <code>name:type</code>, see {@link #dmn}
   * @return a model whose decision gives a structure: its table has an output column per name of the columns
   */
  public static String dmn(String model, String decision, List<String> columns, String... inputs) {
    var outputs = new StringBuilder();
    for (String column : columns) {
      outputs.append("""
                <output id="_output_%1$s" name="%1$s" typeRef="%2$s"/>
          """.formatted(name(column), type(column)));
    }
    String table = """
              <decisionTable id="_table_%s">
          %s      </decisionTable>
          """.formatted(name(decision), outputs);
    return dmn(model, decision, inputs).replace("  </decision>", table + "  </decision>");
  }

  /** @return the model with that hit policy on its decision table, e.g. COLLECT: the table gives every matching rule */
  public static String withHitPolicy(String dmn, String hitPolicy) {
    return dmn.replace("<decisionTable ", "<decisionTable hitPolicy=\"" + hitPolicy + "\" ");
  }

  /**
   * @param itemDefinitions types the inputs and outputs of the model refer to, as XML
   * @return the model with these item definitions, before its inputs
   */
  public static String withTypes(String dmn, String itemDefinitions) {
    int end = dmn.indexOf('>', dmn.indexOf("<definitions")) + 1;
    return dmn.substring(0, end) + "\n" + itemDefinitions + dmn.substring(end);
  }

  /** @return a structure: <code>name:type</code> per component, see {@link #dmn} */
  public static String structure(String name, String... components) {
    var items = new StringBuilder();
    for (String component : components) {
      items.append("""
              <itemComponent id="_%1$s_%2$s" name="%2$s"><typeRef>%3$s</typeRef></itemComponent>
          """.formatted(name, name(component), type(component)));
    }
    return """
          <itemDefinition id="_%1$s" name="%1$s">
        %2$s  </itemDefinition>
        """.formatted(name, items);
  }

  /** @return a list of the type, e.g. <code>listOf("tAddresses", "tAddress")</code> */
  public static String listOf(String name, String elementType) {
    return """
          <itemDefinition id="_%1$s" name="%1$s" isCollection="true"><typeRef>%2$s</typeRef></itemDefinition>
        """.formatted(name, elementType);
  }

  /** @return the file New DMN Rule of the VS Code extension writes from the data classes TestData and Recommendation */
  public static String generatedRule() {
    try {
      return Files.readString(Project.current().directory().getParent()
          .resolve("rule-engine-vscode/extension/src/dmn/fixtures/generated-rule.dmn"));
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  /**
   * @param decision the name of the decision and the type of its result, as <code>name</code> or
   *          <code>name:type</code>: <code>discount:number</code> gives a number, <code>reason</code> a string
   * @param inputs its inputs, each as <code>name</code> or <code>name:type</code>
   */
  public static String dmn(String model, String decision, String... inputs) {
    var inputData = new ArrayList<String>();
    var requirements = new ArrayList<String>();
    for (String input : List.of(inputs)) {
      inputData.add("""
            <inputData id="_input_%1$s" name="%1$s">
              <variable id="_input_var_%1$s" name="%1$s" typeRef="%2$s"/>
            </inputData>
          """.formatted(name(input), type(input)));
      requirements.add("""
              <informationRequirement id="_requirement_%1$s">
                <requiredInput href="#_input_%1$s"/>
              </informationRequirement>
          """.formatted(name(input)));
    }
    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <definitions xmlns="https://www.omg.org/spec/DMN/20230324/MODEL/" id="_%1$s" name="%1$s"
            namespace="https://axonivy.com/dmn/%1$s">
        %4$s  <decision id="_decision_%2$s" name="%2$s">
            <variable id="_decision_var_%2$s" name="%2$s" typeRef="%3$s"/>
        %5$s  </decision>
        </definitions>
        """.formatted(model, name(decision), type(decision), String.join("", inputData), String.join("", requirements));
  }

  private static String name(String nameAndType) {
    return nameAndType.split(":")[0];
  }

  private static String type(String nameAndType) {
    String[] parts = nameAndType.split(":");
    return parts.length > 1 ? parts[1] : "string";
  }
}
