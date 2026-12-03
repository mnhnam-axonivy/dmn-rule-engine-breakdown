package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.FieldChanges;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles;
import com.axonivy.utils.rule.engine.dmn.UnsupportedTypes;
import com.axonivy.utils.rule.engine.dmn.internal.DmnHash;
import com.axonivy.utils.rule.engine.dmn.internal.ProjectRoot;
import com.axonivy.utils.rule.engine.program.internal.Conf;
import com.axonivy.utils.rule.engine.program.internal.RuleTaskEditor;
import com.axonivy.utils.rule.engine.test.mock.TestStore;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.environment.IvyTest;
import ch.ivyteam.ivy.process.program.ui.ProgramUiBuilder;
import ch.ivyteam.ivy.process.program.ui.ProgramWidget;
import ch.ivyteam.ivy.process.program.ui.select.SelectItem;

/**
 * The .dmn files of a project: what they offer and how the inscription mask lists and maps them.
 */
@IvyTest
class TestProjectDmn {

  /** Records what the element builds as inscription mask. */
  static class RecordingUi {

    final List<String> groups = new ArrayList<>();
    final List<String> fields = new ArrayList<>();
    final List<String> labels = new ArrayList<>();
    final Map<String, String> fieldLabels = new LinkedHashMap<>();
    final Map<String, String> fieldHelps = new LinkedHashMap<>();
    final Map<String, Class<?>> fieldTypes = new LinkedHashMap<>();
    final Map<String, List<SelectItem>> selects = new LinkedHashMap<>();

    ProgramUiBuilder ui() {
      return (ProgramUiBuilder) Proxy.newProxyInstance(getClass().getClassLoader(),
          new Class<?>[] {ProgramUiBuilder.class}, (proxy, method, args) -> {
            String key = String.valueOf(args[0]);
            switch (method.getName()) {
              case "group" -> groups.add(key);
              case "label" -> labels.add(key);
              default -> fields.add(key);
            }
            return builder(method.getReturnType(), key);
          });
    }

    @SuppressWarnings("unchecked")
    private Object builder(Class<?> type, String key) {
      return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
        if (method.getName().equals("create")) {
          return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {ProgramWidget.class},
              (widget, call, params) -> null);
        }
        if (method.getName().equals("items") && args != null) {
          selects.put(key, (List<SelectItem>) args[0]);
        }
        if (method.getName().equals("label") && args != null) {
          fieldLabels.put(key, (String) args[0]);
        }
        if (method.getName().equals("help") && args != null) {
          fieldHelps.put(key, (String) args[0]);
        }
        if (method.getName().equals("requireType") && args != null) {
          fieldTypes.put(key, (Class<?>) args[0]);
        }
        return method.getReturnType().isInstance(proxy) ? proxy : null;
      });
    }
  }

  @BeforeEach
  public void refresh() {
    ProjectDmnFiles.refresh();
  }

  @Test
  void dmnFilesOfTheProjectAndItsRequiredProjects_areFound() {
    var files = ProjectDmnFiles.list(Project.current());
    assertThat(files).extracting(ProjectDmnFiles.DmnFile::model).contains("discount", "invoice-approval", "invoice-discount");
    assertThat(ProjectDmnFiles.find(Project.current(), "invoice-discount").orElseThrow().project())
        .as("a file of the required project rule-engine-demo").startsWith("rule-engine-demo");

    var discount = ProjectDmnFiles.load(ProjectDmnFiles.find(Project.current(), "discount").orElseThrow());
    assertThat(discount.parseError()).isNull();
    assertThat(discount.info().name()).isEqualTo("discount");
    assertThat(discount.info().inputNames()).containsExactly("purchaseAmount", "type", "country");
    assertThat(discount.hash()).hasSize(64).isEqualTo(DmnHash.of(discount.content().replace("\n", "\r\n")));
  }

  /** An engine keeps a deployed project packed: its directory is the .iar, a zip with the files under META-INF/ivy. */
  @Test
  void dmnFilesOfAPackedProject_areFound() throws IOException {
    Path iar = Files.createTempFile("packed-project", ".iar");
    try {
      String dmn = Files.readString(ProjectDmnFiles.find(Project.current(), "discount").orElseThrow().path());
      try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(iar))) {
        zip.putNextEntry(new java.util.zip.ZipEntry("META-INF/ivy/dmn/discount.dmn"));
        zip.write(dmn.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.putNextEntry(new java.util.zip.ZipEntry("META-INF/ivy/target/classes/dmn/copy.dmn"));
        zip.write(dmn.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      }

      Path root = ProjectRoot.of(iar);

      assertThat(root).isNotNull();
      assertThat(root.toString()).isEqualTo("/META-INF/ivy");
      try (var paths = Files.walk(root)) {
        assertThat(paths.map(Path::toString).filter(path -> path.endsWith(".dmn")))
            .contains("/META-INF/ivy/dmn/discount.dmn");
      }
      var file = new ProjectDmnFiles.DmnFile("discount", root.resolve("dmn/discount.dmn"), "packed", "1", "app v1");
      assertThat(ProjectDmnFiles.load(file).info().inputNames()).containsExactly("purchaseAmount", "type", "country");
      assertThat(ProjectRoot.of(Files.createTempDirectory("unpacked"))).as("a project folder is its own root").isNotNull();
    } finally {
      try {
        Files.deleteIfExists(iar);
      } catch (IOException ex) {
        iar.toFile().deleteOnExit(); // still open: ProjectDmnFiles keeps packed projects open
      }
    }
  }

  @Test
  void decisionsKnowTheirInputs_alsoThroughOtherDecisions_andTheirResults() {
    var file = ProjectDmnFiles.find(Project.current(), "invoice-approval").orElseThrow();
    DmnModelInfo info = ProjectDmnFiles.load(file).info();

    assertThat(info.decisions()).extracting(DmnModelInfo.Decision::name)
        .containsExactly("riskLevel", "approval", "dueDate");
    assertThat(info.decision("riskLevel").orElseThrow().requiredInputs())
        .containsExactlyInAnyOrder("amount", "supplierRating", "hasPurchaseOrder");
    assertThat(info.decision("approval").orElseThrow().requiredInputs())
        .as("approval needs riskLevel, which needs its own inputs")
        .containsExactlyInAnyOrder("amount", "supplierRating", "hasPurchaseOrder");
    assertThat(info.decision("dueDate").orElseThrow().requiredInputs()).containsExactly("invoiceDate", "paymentTerm");
    assertThat(info.decision("dueDate").orElseThrow().typeRef()).isEqualTo("date");
    assertThat(info.inputTypes()).as("an item definition is resolved to what it stands for")
        .containsEntry("amount", "number")
        .containsEntry("supplierRating", "string")
        .containsEntry("hasPurchaseOrder", "boolean")
        .containsEntry("invoiceDate", "date");
    var riskLevel = info.decision("riskLevel").orElseThrow();
    assertThat(riskLevel.outputs()).extracting(DmnModelInfo.Output::name, DmnModelInfo.Output::type)
        .containsExactly(tuple("riskLevel", "string"));
    assertThat(info.describeInputs(riskLevel)).isEqualTo("amount (number), supplierRating (string), hasPurchaseOrder (boolean)");
    assertThat(DmnModelInfo.describeOutputs(info.decision("approval").orElseThrow()))
        .as("a table with several output columns gives the entries of a structure")
        .isEqualTo("nextStep (string), fourEyes (boolean)");
    assertThat(DmnModelInfo.describeOutputs(info.decision("dueDate").orElseThrow())).isEqualTo("dueDate (date)");
  }

  /**
   * A table with several output columns gives one row, the entries of a structure, unless its hit policy gives every
   * matching rule: then it gives one result, the list of its rows. A table with one output column gives a list then
   * too, unless it aggregates the values to one, e.g. to their sum.
   */
  @Test
  void tableThatGivesEveryMatchingRule_givesOneResult_aList() {
    String table = TestStore.dmn("offers", "offers", List.of("product", "score"), "amount");

    for (String hitPolicy : List.of("COLLECT", "RULE ORDER", "OUTPUT ORDER")) {
      DmnModelInfo info = DmnModelInfo.parse(TestStore.withHitPolicy(table, hitPolicy));
      assertThat(info.decision("offers").orElseThrow().outputs()).as(hitPolicy)
          .extracting(DmnModelInfo.Output::name, DmnModelInfo.Output::type).containsExactly(tuple("offers", "list of structure"));
      assertThat(info.decision("offers").orElseThrow().outputs().get(0).mappedType().signature())
          .as("the rows of the columns").isEqualTo("list of structure(product: string, score: string)");
    }

    String oneColumn = TestStore.withHitPolicy(TestStore.dmn("offers", "offers:number", List.of("score"), "amount"), "COLLECT");
    assertThat(DmnModelInfo.parse(oneColumn).decision("offers").orElseThrow().outputs())
        .extracting(DmnModelInfo.Output::name, DmnModelInfo.Output::type).containsExactly(tuple("offers", "list of number"));
    String sum = oneColumn.replace("hitPolicy=\"COLLECT\"", "hitPolicy=\"COLLECT\" aggregation=\"SUM\"");
    assertThat(DmnModelInfo.parse(sum).decision("offers").orElseThrow().outputs()).as("the sum is one value")
        .extracting(DmnModelInfo.Output::name, DmnModelInfo.Output::type).containsExactly(tuple("offers", "number"));
  }

  /**
   * The inputs and results of a model are texts, numbers, truth values, dates and times, structures and lists. A type
   * that the file defines counts as what it stands for. A duration is not supported, nor an input or a result without
   * a type or with the type Any, also as a component of a structure.
   */
  @Test
  void typesThatAreNotSupported_ofAModel() {
    DmnModelInfo approval = ProjectDmnFiles.load(ProjectDmnFiles.find(Project.current(), "invoice-approval").orElseThrow()).info();
    var riskLevel = approval.decision("riskLevel").orElseThrow();

    assertThat(UnsupportedTypes.of(approval)).as("its dates are supported, its duration is not")
        .containsExactly("the input 'paymentTerm' has the type days and time duration");
    assertThat(UnsupportedTypes.of(approval, riskLevel.requiredInputs(), List.of(riskLevel)))
        .as("supplierRating is a tSupplierRating, which is a string").isEmpty();
    String typed = TestStore.dmn("typed", "discount:number", "amount:number", "tier", "vip:boolean");
    assertThat(UnsupportedTypes.of(DmnModelInfo.parse(typed))).isEmpty();
    assertThat(UnsupportedTypes.of(DmnModelInfo.parse(typed.replace(" typeRef=\"number\"", "")))).containsExactly(
        "the input 'amount' has no type", "the output 'discount' of the decision 'discount' has no type");
    assertThat(UnsupportedTypes.of(DmnModelInfo.parse(typed.replace("typeRef=\"string\"", "typeRef=\"Any\""))))
        .containsExactly("the input 'tier' has the type Any");
    String list = TestStore.withHitPolicy(TestStore.dmn("offers", "offers", List.of("product", "score"), "amount"), "COLLECT");
    assertThat(UnsupportedTypes.of(DmnModelInfo.parse(list))).as("a table that gives every matching rule gives a list")
        .isEmpty();
    String nested = TestStore.withTypes(TestStore.dmn("nested", "discount:number", "customers:tCustomers"),
        TestStore.structure("tCustomer", "name", "period:days and time duration") + TestStore.listOf("tCustomers", "tCustomer"));
    assertThat(UnsupportedTypes.of(DmnModelInfo.parse(nested))).as("a component of the structures of a list")
        .containsExactly("the input 'customers' has the type days and time duration in 'period'");
    assertThat(UnsupportedTypes.summary("The model 'nested'", UnsupportedTypes.of(DmnModelInfo.parse(nested))))
        .startsWith("The model 'nested' uses types that are not supported: the input")
        .endsWith("Supported are string, number, boolean, date, time, date and time, structures and lists.");
  }

  /** The fields that processes map: the decisions, the inputs they need and the results they give, with their types. */
  @Test
  void fieldChanges_ofAVersionAgainstTheFileOfTheProject() {
    String file = ProjectDmnFiles.load(ProjectDmnFiles.find(Project.current(), "discount").orElseThrow()).content();
    DmnModelInfo project = DmnModelInfo.parse(file);

    assertThat(FieldChanges.between(project, DmnModelInfo.parse(file.replace("<text>15</text>", "<text>30</text>"))))
        .as("a rule is no field").isEmpty();
    assertThat(FieldChanges.between(project, DmnModelInfo.parse(TestStore.dmn("discount", "discount", "purchaseAmount", "segment"))))
        .contains("the decision 'discount' has the new input 'segment'")
        .contains("the decision 'discount' no longer has the input 'country'")
        .contains("the input 'purchaseAmount' of the decision 'discount' changes from number to string");
    assertThat(FieldChanges.between(project, DmnModelInfo.parse(TestStore.dmn("discount", "other", "purchaseAmount"))))
        .containsExactly("the decision 'discount' is gone", "the decision 'other' is new");
    String generated = TestStore.generatedRule();
    String retyped = generated.replaceFirst("(name=\"dueDate\" isCollection=\"false\">\\s*<typeRef>)date(</typeRef>)",
        "$1string$2");
    assertThat(retyped).isNotEqualTo(generated);
    assertThat(FieldChanges.between(DmnModelInfo.parse(generated), DmnModelInfo.parse(retyped)))
        .as("a component of a structure that changes its type changes the structure").singleElement().asString()
        .startsWith("the input 'testData' of the decision 'generated_rule' changes from structure(")
        .contains("dueDate: date").contains("dueDate: string");
    String unneeded = "<inputData id=\"_input_region\" name=\"region\"><variable id=\"_input_var_region\" name=\"region\"/></inputData>";
    assertThat(FieldChanges.between(project, DmnModelInfo.parse(file.replace("  <decision ", "  " + unneeded + "\n  <decision "))))
        .as("a Business Rule Task with all decisions of the model maps every input of the model")
        .containsExactly("the model has the new input 'region', which no decision needs");
  }

  @Test
  void inscriptionMask_listsTheDecisions_andMapsTheInputsAndResultsOfEach() {
    var ui = new RecordingUi();
    new BusinessRuleTask().editor(ui.ui());

    assertThat(ui.groups).as("the decision, the process data of its inputs and the fields of its results")
        .containsExactly(RuleTaskEditor.DECISION_GROUP, RuleTaskEditor.INPUT_GROUP, RuleTaskEditor.OUTPUT_GROUP);
    assertThat(ui.labels).as("a help on top of each group, instead of a remark in every row")
        .containsExactly(RuleTaskEditor.DECISION_HELP, RuleTaskEditor.INPUT_HELP, RuleTaskEditor.OUTPUT_HELP);
    assertThat(ui.fields.get(0)).isEqualTo(Conf.DECISION);
    var decisions = ui.selects.get(Conf.DECISION);
    assertThat(decisions).extracting(SelectItem::id).contains(
        "discount#discount",
        "invoice-approval#riskLevel", "invoice-approval#approval", "invoice-approval#dueDate",
        "invoice-approval");
    assertThat(decisions).extracting(SelectItem::label).as("files are created in the menu of the project")
        .doesNotContain("New DMN...");
    var discount = decisions.stream().filter(item -> item.id().equals("discount#discount")).findFirst().orElseThrow();
    assertThat(discount.label()).isEqualTo("discount › discount");
    assertThat(discount.description())
        .as("the inputs and outputs of the decision, with their types")
        .contains("in: purchaseAmount (number), type (string), country (string) · out: discount (number)")
        .doesNotContain(RuleTaskEditor.NOT_SUPPORTED);
    assertThat(decisions).filteredOn(item -> item.description().contains(RuleTaskEditor.NOT_SUPPORTED))
        .as("a choice with a duration says that it is not supported").extracting(SelectItem::id)
        .contains("invoice-approval#dueDate", "invoice-approval").doesNotContain("invoice-approval#riskLevel");

    String dueDate = Conf.choice("invoice-approval", "dueDate");
    String approval = Conf.choice("invoice-approval", "approval");
    String allOfApproval = Conf.choice("invoice-approval", null);
    assertThat(ui.fieldLabels).as("a script field per input and result of a choice, named like it")
        .containsEntry(Conf.inputKey(dueDate, "invoiceDate"), "invoiceDate")
        .containsEntry(Conf.outputKey(approval, "approval", "fourEyes"), "fourEyes")
        .containsEntry(Conf.inputKey(allOfApproval, "amount"), "amount")
        .containsEntry(Conf.outputKey(allOfApproval, "approval", "fourEyes"), "fourEyes");
    assertThat(ui.fieldLabels).as("only the inputs the decision needs")
        .doesNotContainKey(Conf.inputKey(dueDate, "amount"));
    assertThat(ui.fields).as("each field once").doesNotHaveDuplicates();
    assertThat(ui.fieldHelps).as("its type, the tooltip of its row; a type that is not supported says so")
        .containsEntry(Conf.inputKey(dueDate, "invoiceDate"), "date")
        .containsEntry(Conf.inputKey(dueDate, "paymentTerm"), "days and time duration · " + RuleTaskEditor.NOT_SUPPORTED)
        .containsEntry(Conf.outputKey(approval, "approval", "fourEyes"), "boolean")
        .containsEntry(Conf.outputKey(allOfApproval, "approval", "fourEyes"), "boolean · approval");
    assertThat(ui.fieldTypes).as("the Ivy type of the DMN type, which the Designer checks the process data against")
        .containsEntry(Conf.inputKey("discount#discount", "purchaseAmount"), Number.class)
        .containsEntry(Conf.inputKey("discount#discount", "type"), String.class)
        .containsEntry(Conf.outputKey(approval, "approval", "fourEyes"), Boolean.class)
        .as("a Date and a LocalDate fit a date: the Designer checks neither")
        .doesNotContainKey(Conf.inputKey(dueDate, "invoiceDate"));
  }
}
