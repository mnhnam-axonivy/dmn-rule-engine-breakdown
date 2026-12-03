package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.axonivy.utils.rule.engine.demo.Invoice;
import com.axonivy.utils.rule.engine.demo.InvoiceSamples;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles;
import com.axonivy.utils.rule.engine.engine.EngineKind;
import com.axonivy.utils.rule.engine.engine.RuleEngineClient;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.engine.internal.Engines;
import com.axonivy.utils.rule.engine.engine.internal.RemoteCalls;
import com.axonivy.utils.rule.engine.engine.internal.RemoteDecisionService;
import com.axonivy.utils.rule.engine.program.internal.RuleTaskExecutor;
import com.axonivy.utils.rule.engine.test.mock.MockDmnEngine;
import com.axonivy.utils.rule.engine.test.mock.TestStore;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.bpm.engine.client.BpmClient;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;

/** Against the containers of docker-examples: start them, then run with RULE_ENGINE_CONTAINERS=true. */
@IvyProcessTest
@EnabledIfEnvironmentVariable(named = "RULE_ENGINE_CONTAINERS", matches = "true")
class RuleEngineContainerTest {

  private static final String JIT_URL = url("RULE_ENGINE_JIT_URL", "http://localhost:8090");
  private static final String DMN_URL = url("RULE_ENGINE_DMN_URL", "http://localhost:8091");
  private static final Duration TIMEOUT = Duration.ofSeconds(20);
  /** The one input of the model, as New DMN Rule wrote it: the invoice, with one accessory line. */
  private static final Map<String, Object> GOLD = Map.of("invoice", Map.of("customerTier", "Gold", "orderAmount", 1500,
      "lines", List.of(Map.of("product", "Monitor", "category", "Accessories", "quantity", 1, "unitPrice", 1500,
          "amount", 1500))));
  private static final Map<String, Object> GOLD_DISCOUNT = Map.of("discountPercent", 5, "discountReason", "Gold customer",
      "specialDiscountPercent", 0, "specialDiscountReason", "No special discount");

  @BeforeEach
  void setup() {
    Engines.forget();
    TestStore.clear();
  }

  @AfterEach
  void engineOfTheTests() {
    MockDmnEngine.reset();
  }

  private static String url(String variable, String fallback) {
    String url = System.getenv(variable);
    return url == null || url.isBlank() ? fallback : url;
  }

  private static RuleEngineClient external(String url) {
    return Engines.external(new RuleEngineConfig(TIMEOUT, url));
  }

  @Test
  void jitExecutor_isFound_andChecksAndEvaluatesTheFile() {
    RuleEngineClient client = external(JIT_URL);
    String dmn = ProjectDmnFiles.load(ProjectDmnFiles.find(Project.current(), "invoice-discount").orElseThrow()).content();

    assertThat(client.kind()).isEqualTo(EngineKind.EXTERNAL_JIT);
    assertThat(client.validate(dmn).valid()).isTrue();
    assertThat(client.evaluate(dmn, GOLD).decision("invoice_discount").orElseThrow().result()).isEqualTo(GOLD_DISCOUNT);
  }

  @Test
  void dmnEngine_isFound_andEvaluatesTheModelItHolds() {
    RuleEngineClient client = external(DMN_URL);

    assertThat(client.kind()).isEqualTo(EngineKind.EXTERNAL_RUNTIME);
    assertThat(client.evaluateModel("invoice-discount", GOLD).decision("invoice_discount").orElseThrow().result())
        .isEqualTo(GOLD_DISCOUNT);
    assertThatThrownBy(() -> client.evaluateModel("no-such-model", GOLD))
        .isInstanceOfSatisfying(RuleEngineApiException.class,
            ex -> assertThat(ex.code()).isEqualTo(RuleEngineApiException.MODEL_NOT_FOUND));
  }

  @Test
  void demoInvoice_isDecidedByTheDmnEngine(BpmClient client) {
    RuleEngine.decisionService(new RemoteDecisionService(new RemoteCalls(DMN_URL, TIMEOUT)));

    var execution = TestInvoicePricing.execute(client, InvoiceSamples.standard());
    Invoice invoice = execution.subResult().param("invoice", Invoice.class);

    assertThat(execution.subResult().param("errorMessage", String.class)).isNullOrEmpty();
    assertThat(invoice.getDiscountPercent()).isEqualByComparingTo("2");
    assertThat(invoice.getDiscountReason()).isEqualTo("Silver customer");
    assertThat(invoice.getSpecialDiscountPercent()).as("from the lines").isEqualByComparingTo("0.5");
    assertThat(execution.workflow().activeCase().customFields()
        .stringField(RuleTaskExecutor.VERSION_FIELD_PREFIX + "invoice-discount").getOrNull())
        .isEqualTo(RuleTaskExecutor.DEPLOYED);
  }
}
