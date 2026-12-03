package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.engine.EngineKind;
import com.axonivy.utils.rule.engine.engine.RuleEngineClient;
import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineUnreachableException;
import com.axonivy.utils.rule.engine.engine.internal.Engines;
import com.axonivy.utils.rule.engine.engine.internal.JitProject;
import com.axonivy.utils.rule.engine.portal.RuleManagement;
import com.axonivy.utils.rule.engine.program.internal.RuleErrors;
import com.axonivy.utils.rule.engine.program.internal.RuleTaskExecutor;
import com.axonivy.utils.rule.engine.test.TestData;
import com.axonivy.utils.rule.engine.test.mock.MockDecisionService;
import com.axonivy.utils.rule.engine.test.mock.MockDmnEngine;
import com.axonivy.utils.rule.engine.test.mock.MockJitRunner;
import com.axonivy.utils.rule.engine.test.mock.TestStore;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;

import ch.ivyteam.ivy.bpm.engine.client.BpmClient;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;

/** rule-engine-jit of this application, and the mocks of this project as external engines. */
@IvyProcessTest(enableWebServer = true)
class TestDmnEngines {

  private static final String DISCOUNT = TestStore.dmn("discount", "discount", "purchaseAmount", "type");

  @BeforeEach
  void setup() {
    MockDmnEngine.reset();
    Engines.forget();
    TestStore.clear();
  }

  @AfterEach
  void engineOfTheTests() {
    MockDmnEngine.reset();
  }

  private static RuleEngineClient external(String url) {
    return Engines.external(new RuleEngineConfig(Duration.ofSeconds(5), url));
  }

  @Test
  @SuppressWarnings("unchecked")
  void applicationWithRuleEngineJit_evaluatesWithTheInternalJitExecutor() {
    RuleEngine.engine(null);

    assertThat(JitProject.present()).as("rule-engine-test requires rule-engine-jit").isTrue();
    RuleEngineClient client = RuleEngine.client();
    assertThat(client.kind()).isEqualTo(EngineKind.INTERNAL_JIT);
    assertThat(client.editable()).isTrue();
    assertThat(client.url()).isNull();
    assertThat(client.validate(DISCOUNT).valid()).as("the real engine of rule-engine-jit").isTrue();
    assertThat((Map<String, Object>) RuleManagement.info().result()).as("what the Portal shows")
        .containsEntry("engine", "INTERNAL_JIT").containsEntry("editable", true);
  }

  @Test
  void internalEngineFailure_becomesRuleEngineException() {
    MockDmnEngine.onEvaluate(call -> {
      throw new IllegalStateException("out of memory");
    });

    assertThatThrownBy(() -> RuleEngine.client().evaluate(DISCOUNT, Map.of()))
        .isExactlyInstanceOf(RuleEngineException.class).hasMessageContaining("out of memory");
  }

  @Test
  void externalEngine_isAskedWhatItIs() {
    RuleEngineClient jit = external(MockJitRunner.url());
    RuleEngineClient service = external(MockDecisionService.url());

    assertThat(jit.kind()).isEqualTo(EngineKind.EXTERNAL_JIT);
    assertThat(jit.editable()).isTrue();
    assertThat(jit.description()).isEqualTo("the JIT executor at " + MockJitRunner.url());
    assertThat(service.kind()).isEqualTo(EngineKind.EXTERNAL_RUNTIME);
    assertThat(service.editable()).isFalse();
    assertThat(service.description()).isEqualTo("the DMN engine at " + MockDecisionService.url());
  }

  @Test
  void noEngine_isUnreachable() {
    assertThatThrownBy(() -> external(null)).isInstanceOf(RuleEngineUnreachableException.class)
        .hasMessageContaining("deploy the project rule-engine-jit").hasMessageContaining("RuleEngine.Url");
    assertThatThrownBy(() -> external("http://127.0.0.1:9")).isInstanceOf(RuleEngineUnreachableException.class)
        .hasMessageContaining("not reachable at http://127.0.0.1:9");
  }

  @Test
  void externalJitExecutor_evaluatesAndChecksTheDmnFile() {
    RuleEngineClient client = external(MockJitRunner.url());
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("{\"discount\":15}"));
    var input = new LinkedHashMap<String, Object>();
    input.put("purchaseAmount", 1500);
    input.put("type", null);

    var result = client.evaluate(DISCOUNT, input);

    assertThat(result.decision("discount").orElseThrow().result()).isEqualTo(15);
    var call = MockDmnEngine.calls("evaluate").get(0);
    assertThat(call.dmn()).as("the file goes with each call").isEqualTo(DISCOUNT);
    assertThat(call.input().get("purchaseAmount").asInt()).isEqualTo(1500);
    assertThat(call.input().get("type").isNull()).as("null inputs are sent").isTrue();

    MockDmnEngine.onValidate(call2 -> MockDmnEngine.findings("DMN: Missing output"));
    var validation = client.validate(DISCOUNT);
    assertThat(validation.valid()).isFalse();
    assertThat(validation.messages()).extracting(Message::severity, Message::message)
        .containsExactly(tuple("ERROR", "Missing output"));

    MockDmnEngine.onEvaluate(call3 -> MockDmnEngine.unreadable("no XML"));
    assertThatThrownBy(() -> client.evaluate("no XML", Map.of())).isInstanceOfSatisfying(RuleEngineApiException.class,
        ex -> assertThat(ex.code()).isEqualTo(RuleEngineApiException.INVALID_MODEL));
  }

  @Test
  void decisionService_evaluatesTheModelByItsName_andCannotCheckFiles() {
    RuleEngineClient client = external(MockDecisionService.url());
    MockDecisionService.onEvaluate(call -> MockDmnEngine.results("{\"discount\":{\"percent\":5,\"reason\":\"Gold\"}}"));

    var result = client.evaluateModel("invoice discount", Map.of("tier", "Gold"));

    assertThat(result.decision("discount").orElseThrow().result()).isEqualTo(Map.of("percent", 5, "reason", "Gold"));
    var call = MockDecisionService.calls().get(0);
    assertThat(call.model()).as("a name with a blank, in the path").isEqualTo("invoice discount");
    assertThat(call.input().get("tier").asString()).isEqualTo("Gold");

    assertThatThrownBy(() -> client.validate(DISCOUNT)).isInstanceOfSatisfying(RuleEngineApiException.class,
        ex -> assertThat(ex.code()).isEqualTo(RuleEngineApiException.NOT_EDITABLE))
        .hasMessageContaining("holds its models");
    MockDecisionService.onEvaluate(call2 -> null);
    assertThatThrownBy(() -> client.evaluateModel("unknown", Map.of())).isInstanceOfSatisfying(
        RuleEngineApiException.class, ex -> assertThat(ex.code()).isEqualTo(RuleEngineApiException.MODEL_NOT_FOUND))
        .hasMessageContaining("holds no model 'unknown'");

    MockDecisionService.onEvaluate(failing -> """
        {"decisionResults": [
          {"decisionName": "discount", "result": 5, "evaluationStatus": "SUCCEEDED", "messages": []},
          {"decisionName": "special", "result": null, "evaluationStatus": "SKIPPED",
           "messages": [{"severity": "ERROR", "message": "Required dependency 'lines' not found"}]}],
         "messages": [{"severity": "ERROR", "message": "Required dependency 'lines' not found"}]}""");
    var partly = client.evaluateModel("invoice discount", Map.of());
    assertThat(partly.decision("discount").orElseThrow().result()).as("the service answers 500 if another decision fails")
        .isEqualTo(5);
    assertThat(partly.decision("special").orElseThrow().succeeded()).isFalse();
  }

  @Test
  void businessRuleTask_withADecisionService_evaluatesTheModelOfTheService(BpmClient client) {
    MockDecisionService.reset();
    MockDecisionService.onEvaluate(call -> MockDmnEngine.results("{\"discount\":15}"));

    var execution = TestBusinessRuleTask.execute(client, "demoDiscount", TestBusinessRuleTask.sampleData());
    TestData result = execution.subResult().param("data", TestData.class);

    assertThat(result.getErrorMessage()).isNull();
    assertThat(result.getDiscount().intValue()).isEqualTo(15);
    var call = MockDecisionService.calls().get(0);
    assertThat(call.model()).as("the name of discount.dmn").isEqualTo("discount");
    assertThat(call.input().get("purchaseAmount").asInt()).isEqualTo(1500);
    assertThat(VersionStore.current().exists("discount")).as("a decision service has no versions").isFalse();
    assertThat(execution.workflow().activeCase().customFields()
        .stringField(RuleTaskExecutor.VERSION_FIELD_PREFIX + "discount").getOrNull()).isEqualTo(RuleTaskExecutor.DEPLOYED);
    assertThat(MockDmnEngine.calls()).as("no JIT executor").isEmpty();

    MockDecisionService.onEvaluate(any -> null);
    TestData notHeld = TestBusinessRuleTask.run(client, "demoDiscount", TestBusinessRuleTask.sampleData());
    assertThat(notHeld.getErrorCode()).isEqualTo(RuleErrors.DMN);
    assertThat(notHeld.getErrorMessage()).contains("holds no model 'discount'");
  }

  @Test
  @SuppressWarnings("unchecked")
  void decisionService_rulesCannotBeChangedAtRuntime() {
    TestStore.store("discount", DISCOUNT, VersionSource.PROJECT, true);
    MockDecisionService.reset();

    for (var change : List.<Runnable>of(
        () -> RuleEngine.register("discount", DISCOUNT, "admin", "a change"),
        () -> RuleEngine.approve("discount", 1),
        () -> RuleEngine.activate("discount", 1, "admin"),
        () -> RuleEngine.rollback("discount", "admin"),
        () -> RuleEngine.retire("discount", 1),
        () -> RuleEngine.evaluate("discount", 1, "discount", Map.of()))) {
      assertThatThrownBy(change::run).isInstanceOfSatisfying(RuleEngineApiException.class,
          ex -> assertThat(ex.code()).isEqualTo(RuleEngineApiException.NOT_EDITABLE));
    }
    var evaluated = RuleEngine.evaluate("discount", "discount", Map.of("purchaseAmount", 10));
    assertThat(evaluated.version()).as("the model of the service").isZero();
    assertThat(MockDecisionService.calls()).extracting(MockDecisionService.Call::model).containsExactly("discount");

    var info = (Map<String, Object>) RuleManagement.info().result();
    assertThat(info).containsEntry("engine", "EXTERNAL_RUNTIME").containsEntry("editable", false);
    for (var answer : List.of(RuleManagement.save("discount", DISCOUNT, "admin", "a change", true),
        RuleManagement.validate(DISCOUNT), RuleManagement.activate("discount", 1, "admin"),
        RuleManagement.retire("discount", 1), RuleManagement.rollback("discount", "admin"))) {
      assertThat(answer.error()).containsEntry("code", RuleEngineApiException.NOT_EDITABLE);
    }
    var models = (List<Map<String, Object>>) RuleManagement.models().result();
    assertThat(models).as("the files of the projects, not the stored versions")
        .allSatisfy(model -> assertThat(model).containsEntry("stored", false));
  }
}
