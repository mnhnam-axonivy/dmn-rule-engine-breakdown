package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.demo.Invoice;
import com.axonivy.utils.rule.engine.demo.InvoiceSamples;
import com.axonivy.utils.rule.engine.program.internal.RuleErrors;
import com.axonivy.utils.rule.engine.test.mock.MockDmnEngine;
import com.axonivy.utils.rule.engine.test.mock.TestStore;

import ch.ivyteam.ivy.bpm.engine.client.BpmClient;
import ch.ivyteam.ivy.bpm.engine.client.ExecutionResult;
import ch.ivyteam.ivy.bpm.engine.client.element.BpmElement;
import ch.ivyteam.ivy.bpm.engine.client.element.BpmProcess;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;

/** The callable InvoicePricing of the demo, with {@link MockDmnEngine} answering for the sample invoice. */
@IvyProcessTest(enableWebServer = true)
class TestInvoicePricing {

  static final BpmElement PRICE = BpmProcess.name("InvoicePricing").elementName("price(Invoice)");

  @BeforeEach
  public void setup() {
    MockDmnEngine.reset();
    TestStore.clear();
  }

  @Test
  void discountsAreRoundedToTheCent(BpmClient client) {
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results("""
        {"invoice_discount": {"discountPercent": 2.5, "discountReason": "Odd",
           "specialDiscountPercent": 0.35, "specialDiscountReason": "Odder"}}"""));
    Invoice sample = InvoiceSamples.standard();
    sample.getLines().get(0).setQuantity(1);
    sample.getLines().get(0).setUnitPrice(new java.math.BigDecimal("0.30"));

    Invoice invoice = price(client, sample);

    assertThat(invoice.getOrderAmount()).isEqualByComparingTo("4400.30");
    assertThat(invoice.getDiscountAmount()).as("110.0075, half up").isEqualByComparingTo("110.01");
    assertThat(invoice.getSpecialDiscountAmount()).as("15.40105").isEqualByComparingTo("15.40");
    assertThat(invoice.getTotal()).isEqualByComparingTo("4274.89");
    assertThat(MockDmnEngine.calls("evaluate").get(0).input().get("invoice").get("lines").get(1).get("category").asString())
        .as("the whole invoice is the one input, its lines a list of structures").isEqualTo("Accessories");
  }

  @Test
  void noSpecialDiscount_countsAsZero(BpmClient client) {
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.results(
        "{\"invoice_discount\":{\"discountPercent\":2,\"discountReason\":\"Silver\"}}"));

    Invoice invoice = price(client, InvoiceSamples.standard());

    assertThat(invoice.getSpecialDiscountAmount()).isEqualByComparingTo("0");
    assertThat(invoice.getTotal()).isEqualByComparingTo("9016.00");
  }

  @Test
  void ruleEngineError_isAnswered_notThrown(BpmClient client) {
    MockDmnEngine.onEvaluate(call -> MockDmnEngine.failed("invoice_discount", "no rule matched"));

    var result = execute(client, InvoiceSamples.standard()).subResult();

    assertThat(result.param("errorCode", String.class)).isEqualTo(RuleErrors.DMN);
    assertThat(result.param("errorMessage", String.class)).contains("no rule matched");
    assertThat(result.param("invoice", Invoice.class).getTotal()).isNull();
  }

  static Invoice price(BpmClient client, Invoice invoice) {
    return execute(client, invoice).subResult().param("invoice", Invoice.class);
  }

  static ExecutionResult execute(BpmClient client, Invoice invoice) {
    return client.start().subProcess(PRICE).withParam("invoice", invoice).execute();
  }
}
