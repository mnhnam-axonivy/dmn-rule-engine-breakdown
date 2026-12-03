package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles;
import com.axonivy.utils.rule.engine.portal.RuleManagement;
import com.axonivy.utils.rule.engine.test.mock.MockDmnEngine;
import com.axonivy.utils.rule.engine.test.mock.TestStore;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.RegisterVersionRequest;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;
import ch.ivyteam.ivy.process.call.SubProcessCallStartEvent;
import ch.ivyteam.ivy.process.call.SubProcessCallStartParamCaller;
import ch.ivyteam.ivy.process.call.SubProcessSearchFilter;
import ch.ivyteam.ivy.process.call.SubProcessSearchFilter.SearchScope;
import ch.ivyteam.ivy.security.exec.Sudo;

/**
 * The bridge to the tab "Rule Management" of the Axon Ivy Portal: the callable sub process Portal/RuleManagement,
 * called the way the Portal calls it. The Portal knows nothing of the rule engine but these signatures, so they
 * and the JDK types they answer with are a contract. The versions are stored in the file area of the test
 * application, the DMN engine is replaced by {@link MockDmnEngine}.
 */
@IvyProcessTest(enableWebServer = true)
@SuppressWarnings("unchecked")
class TestRuleManagement {

  @BeforeEach
  void setup() {
    MockDmnEngine.reset();
    TestStore.clear();
  }

  @Test
  void info() {
    Map<String, Object> info = (Map<String, Object>) result(call("ruleManagementInfo()", Map.of()));

    assertThat((String) info.get("editorLink")).as("the start of the DMN editor dialog").endsWith("/editRule.ivp");
  }

  @Test
  void storedModelsAndFilesOfTheProjects() {
    TestStore.store("discount", "discount", "purchaseAmount");

    List<Map<String, Object>> models = (List<Map<String, Object>>) result(call("ruleManagementModels()", Map.of()));

    assertThat(models).extracting(model -> model.get("name"))
        .as("sorted by name: the stored models and the .dmn files of rule-engine-test and rule-engine-demo")
        .containsSubsequence("discount", "invoice-approval", "invoice-discount");
    Map<String, Object> discount = byName(models, "discount");
    assertThat(discount).containsEntry("stored", true).containsEntry("activeVersion", 1)
        .containsEntry("versionCount", 1).containsEntry("decisions", List.of("discount"))
        .containsEntry("file", "discount.dmn");
    assertThat((String) discount.get("project")).startsWith("rule-engine-test");
    assertThat(byName(models, "invoice-approval")).containsEntry("stored", false).containsEntry("versionCount", 0);
    Map<String, Object> demo = byName(models, "invoice-discount");
    assertThat(demo).containsEntry("stored", false).containsEntry("file", "invoice-discount.dmn")
        .containsEntry("decisions", List.of("invoice_discount"));
    assertThat((String) demo.get("project")).as("a required project").startsWith("rule-engine-demo");
    assertThat(MockDmnEngine.calls()).as("listing needs no DMN engine").isEmpty();
  }

  @Test
  void versionsNewestFirst() {
    TestStore.store("discount", "discount", "purchaseAmount");
    VersionStore.current().register("discount", RegisterVersionRequest.builder()
        .content(TestStore.dmn("discount", "discount", "purchaseAmount", "segment"))
        .author("admin").description("Gold 20").source(VersionSource.PORTAL).activate(true).build());

    List<Map<String, Object>> versions = (List<Map<String, Object>>) result(call("ruleManagementVersions(String)",
        params("model", "discount")));

    assertThat(versions).extracting(version -> version.get("version")).containsExactly(2, 1);
    assertThat(versions.get(0)).containsEntry("status", "ACTIVE").containsEntry("source", "PORTAL")
        .containsEntry("description", "Gold 20").containsEntry("activatedBy", "admin").containsEntry("previousVersion", 1);
    assertThat(OffsetDateTime.parse((String) versions.get(0).get("effectiveDate"))).isNotNull();
    assertThat(versions.get(1)).containsEntry("status", "RETIRED");
  }

  @Test
  void activateAndRollBack() {
    TestStore.store("mock-portal", "mock-portal", "purchaseAmount");
    TestStore.store("mock-portal", TestStore.dmn("mock-portal", "mock-portal", "segment"), VersionSource.PORTAL, false);

    Map<String, Object> activated = (Map<String, Object>) result(call("ruleManagementActivate(String,Integer,String)",
        params("model", "mock-portal", "version", 2, "author", "admin")));
    assertThat(activated).containsEntry("version", 2).containsEntry("status", "ACTIVE").containsEntry("activatedBy", "admin");

    Map<String, Object> rolledBack = (Map<String, Object>) result(call("ruleManagementRollback(String,String)",
        params("model", "mock-portal", "author", "admin")));
    assertThat(rolledBack).containsEntry("version", 1).containsEntry("status", "ACTIVE").containsEntry("activatedBy", "admin");

    Map<String, Object> answer = call("ruleManagementRollback(String,String)", params("model", "mock-portal", "author", "admin"));
    assertThat((Map<String, Object>) answer.get("error")).as("version 1 was the first active one")
        .containsEntry("code", "INVALID_STATE");
  }

  @Test
  void aNewVersionOfTheApplication_isOfferedWhileTheVersionOfTheRuleOwnerIsActive() {
    TestStore.store("mock-pending", TestStore.dmn("mock-pending", "mock-pending", "purchaseAmount"), VersionSource.PROJECT, null);
    TestStore.store("mock-pending", TestStore.dmn("mock-pending", "mock-pending", "segment"), VersionSource.PORTAL, true);
    assertThat(byName(models(), "mock-pending")).as("the version of the Portal is the newest").doesNotContainKey("pendingVersion");

    // the application is upgraded with a changed file: it is stored as a draft, version 2 of the Portal stays active
    TestStore.store("mock-pending", TestStore.dmn("mock-pending", "mock-pending", "purchaseAmount", "segment"), VersionSource.PROJECT, null);
    assertThat(byName(models(), "mock-pending")).containsEntry("activeVersion", 2)
        .containsEntry("pendingVersion", 3).containsEntry("pendingFrom", "test");

    Map<String, Object> kept = (Map<String, Object>) result(call("ruleManagementRetire(String,Integer)",
        params("model", "mock-pending", "version", 3)));
    assertThat(kept).containsEntry("version", 3).containsEntry("status", "RETIRED");
    assertThat(byName(models(), "mock-pending")).as("not offered again").containsEntry("activeVersion", 2)
        .doesNotContainKey("pendingVersion");

    TestStore.store("mock-pending", TestStore.dmn("mock-pending", "mock-pending", "customer"), VersionSource.PROJECT, null);
    assertThat(byName(models(), "mock-pending")).containsEntry("pendingVersion", 4);
    result(call("ruleManagementActivate(String,Integer,String)", params("model", "mock-pending", "version", 4, "author", "admin")));
    assertThat(byName(models(), "mock-pending")).containsEntry("activeVersion", 4).doesNotContainKey("pendingVersion");

    Map<String, Object> answer = call("ruleManagementRetire(String,Integer)", params("model", "mock-pending", "version", 4));
    assertThat((Map<String, Object>) answer.get("error")).as("the active version cannot be retired")
        .containsEntry("code", "INVALID_STATE");
  }

  /** A changed rule goes live; an input that no process maps keeps the version a draft, and its row says why. */
  @Test
  void save_goesLiveUnlessTheFieldsChange() throws IOException {
    TestStore.store("discount", projectFile(), VersionSource.PROJECT, null);
    String changedRule = projectFile().replace("<text>15</text>", "<text>30</text>");
    String withSegment = Files.readString(Project.current().directory()
        .resolve("src_test/com/axonivy/utils/rule/engine/scenario/discount-portal.dmn.xml"));
    String added = "the decision 'discount' has the new input 'segment'";

    Map<String, Object> rule = (Map<String, Object>) RuleManagement.save("discount", changedRule, "admin", "Gold 30", true)
        .result();
    Map<String, Object> field = (Map<String, Object>) RuleManagement.save("discount", withSegment, "admin", "Segment GOLD", true)
        .result();

    assertThat(rule).containsEntry("version", 2).containsEntry("status", "ACTIVE").containsEntry("fieldChanges", List.of());
    assertThat(field).containsEntry("version", 3).containsEntry("status", "DRAFT");
    assertThat((List<String>) field.get("fieldChanges")).contains(added);
    List<Map<String, Object>> versions = (List<Map<String, Object>>) result(call("ruleManagementVersions(String)",
        params("model", "discount")));
    assertThat((List<String>) versions.get(0).get("fieldChanges")).as("the row of version 3 says why").contains(added);
    assertThat(versions.get(1)).containsEntry("fieldChanges", List.of());

    Map<String, Object> error = (Map<String, Object>) call("ruleManagementActivate(String,Integer,String)",
        params("model", "discount", "version", 3, "author", "admin")).get("error");
    assertThat(error).containsEntry("code", "FIELDS_CHANGED");
    assertThat((String) error.get("message")).contains("Version 3 of 'discount' changes fields").contains(added);
    assertThat(VersionStore.current().active("discount").version()).as("version 2 stays live").isEqualTo(2);
  }

  /**
   * The inputs and results of a model are texts, numbers, truth values, dates and times, structures and lists. A
   * model with a duration, here the file invoice-approval.dmn of the project, is not valid and is not stored.
   */
  @Test
  void modelWithATypeThatIsNotSupported_isNotValid_andNotStored() {
    String dmn = ProjectDmnFiles.load(ProjectDmnFiles.find(Project.current(), "invoice-approval").orElseThrow()).content();
    String duration = "the input 'paymentTerm' has the type days and time duration";

    Map<String, Object> validation = (Map<String, Object>) RuleManagement.validate(dmn).result();
    Map<String, Object> error = RuleManagement.save("invoice-approval", dmn, "admin", "with a due date", true).error();

    assertThat(validation).containsEntry("valid", false);
    assertThat((List<String>) validation.get("messages")).singleElement().asString()
        .startsWith("ERROR: The model uses types that are not supported").contains(duration)
        .endsWith("Supported are string, number, boolean, date, time, date and time, structures and lists.");
    assertThat(error).containsEntry("code", "UNSUPPORTED_TYPE");
    assertThat((String) error.get("message")).startsWith("The model 'invoice-approval' uses types that are not supported");
    assertThat((List<String>) error.get("details")).contains("ERROR: " + duration);
    assertThat(VersionStore.current().exists("invoice-approval")).isFalse();
  }

  /** Calls a start of the bridge as the Portal does: found by its signature in the security context. */
  private static Map<String, Object> call(String signature, Map<String, Object> params) {
    return Sudo.get(() -> {
      SubProcessCallStartEvent start = find(signature).get(0);
      if (params.isEmpty()) {
        return start.call().asMap();
      }
      SubProcessCallStartParamCaller caller = null;
      for (var param : params.entrySet()) {
        caller = (caller == null ? start : caller).withParam(param.getKey(), param.getValue());
      }
      return caller.call().asMap();
    });
  }

  private static List<SubProcessCallStartEvent> find(String signature) {
    return Sudo.get(() -> SubProcessCallStartEvent.find(SubProcessSearchFilter.create()
        .setSearchScope(SearchScope.SECURITY_CONTEXT)
        .setSignature(signature)
        .toFilter()));
  }

  private static Object result(Map<String, Object> answer) {
    assertThat(answer.get("error")).as("error of the call").isNull();
    return answer.get("result");
  }

  private static String projectFile() {
    return ProjectDmnFiles.load(ProjectDmnFiles.find(Project.current(), "discount").orElseThrow()).content();
  }

  private static List<Map<String, Object>> models() {
    return (List<Map<String, Object>>) result(call("ruleManagementModels()", Map.of()));
  }

  private static Map<String, Object> byName(List<Map<String, Object>> models, String name) {
    return models.stream().filter(model -> name.equals(model.get("name"))).findFirst()
        .orElseThrow(() -> new AssertionError("no model " + name + " in " + models));
  }

  private static Map<String, Object> params(Object... keysAndValues) {
    var params = new LinkedHashMap<String, Object>();
    for (int i = 0; i < keysAndValues.length; i += 2) {
      params.put((String) keysAndValues[i], keysAndValues[i + 1]);
    }
    return params;
  }
}
