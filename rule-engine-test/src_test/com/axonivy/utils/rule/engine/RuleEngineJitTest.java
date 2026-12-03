package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.demo.DiscountTable;
import com.axonivy.utils.rule.engine.demo.Invoice;
import com.axonivy.utils.rule.engine.demo.InvoiceSamples;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles;
import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.test.Recommendation;
import com.axonivy.utils.rule.engine.test.TestData;
import com.axonivy.utils.rule.engine.test.mock.TestStore;
import com.axonivy.utils.rule.engine.version.ModelDeployer;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;
import com.axonivy.utils.rule.engine.version.entity.RegisterVersionRequest;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;
import com.axonivy.utils.rule.engine.version.entity.VersionStatus;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.bpm.engine.client.BpmClient;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;
import ch.ivyteam.ivy.scripting.objects.Date;

/** End to end with the KIE engine of rule-engine-jit and dmn/invoice-discount.dmn of the demo. */
@IvyProcessTest
class RuleEngineJitTest {

  private static final String DEMO = DiscountTable.MODEL;
  /** The discount of rule 13 in dmn/invoice-discount.dmn, Silver with 4 categories, whatever its formatting. */
  private static final Pattern SILVER =
      Pattern.compile("(?<=<outputEntry id=\"_rule_13_output_1\">\\s{0,40}<text>)2(?=</text>)");

  @BeforeEach
  public void setup() {
    RuleEngine.engine(null);
    TestStore.clear();
    ProjectDmnFiles.refresh();
  }

  @Test
  void demoInvoice_isDecidedByTheTable(BpmClient client) {
    var execution = TestInvoicePricing.execute(client, InvoiceSamples.standard());
    Invoice invoice = execution.subResult().param("invoice", Invoice.class);

    assertThat(execution.subResult().param("errorMessage", String.class)).isNullOrEmpty();
    assertThat(invoice.getOrderAmount()).isEqualByComparingTo("9200.00");
    assertThat(invoice.getDiscountPercent()).isEqualByComparingTo("2");
    assertThat(invoice.getDiscountReason()).isEqualTo("Silver customer");
    assertThat(invoice.getDiscountAmount()).isEqualByComparingTo("184.00");
    assertThat(invoice.getSpecialDiscountPercent()).as("4 categories in the lines").isEqualByComparingTo("0.5");
    assertThat(invoice.getSpecialDiscountReason()).isEqualTo("Complete workplace: 4 categories");
    assertThat(invoice.getSpecialDiscountAmount()).isEqualByComparingTo("46.00");
    assertThat(invoice.getTotal()).isEqualByComparingTo("8970.00");

    Integer decided = TestBusinessRuleTask.decidedBy(execution, DEMO);
    assertThat(decided).as("the version that decided is stored on the case").isNotNull().isPositive();
    assertThat(RuleEngine.versions(DEMO)).filteredOn(ModelVersion::isActive).extracting(ModelVersion::version)
        .containsExactly(decided);
    assertThat(DiscountTable.of(decided).matching(invoice)).as("the rule the page marks").isEqualTo(13);
  }

  /** The special discount counts the 3 accessory lines and the 4 categories of the sample. */
  @Test
  void demoInvoice_otherTier_otherRule(BpmClient client) {
    assertThat(discount(client, "Standard", 4)).isEqualTo("0 No discount + 0.5 Complete workplace: 4 categories = 9154.00");
    assertThat(discount(client, "Gold", 4)).isEqualTo("5 Gold customer + 1 Gold, 3 or more accessory lines = 8648.00");
    assertThat(discount(client, "Platinum", 4)).isEqualTo("8 Platinum customer + 0.5 Complete workplace: 4 categories = 8418.00");
    assertThat(discount(client, "Silver", 5)).as("a fifth laptop: 10,400")
        .isEqualTo("4 Silver, order of 10,000 or more + 0.5 Complete workplace: 4 categories = 9932.00");
    assertThat(discount(client, "Gold", 5)).isEqualTo("8 Gold, order of 10,000 or more + 1 Gold, 3 or more accessory lines = 9464.00");
  }

  @Test
  void specialDiscount_readsTheCategoriesOfTheLines(BpmClient client) {
    Invoice gold = InvoiceSamples.standard();
    gold.setCustomerTier("Gold");
    gold.getLines().get(3).setCategory("Hardware");
    Invoice twoCategories = InvoiceSamples.standard();
    twoCategories.getLines().forEach(line -> line.setCategory("Hardware"));
    twoCategories.getLines().get(1).setCategory("Software");

    Invoice twoAccessoryLines = TestInvoicePricing.price(client, gold);
    Invoice nothingSpecial = TestInvoicePricing.price(client, twoCategories);

    assertThat(twoAccessoryLines.getSpecialDiscountReason()).as("2 accessory lines, still 4 categories")
        .isEqualTo("Complete workplace: 4 categories");
    assertThat(nothingSpecial.getSpecialDiscountPercent()).isEqualByComparingTo("0");
    assertThat(nothingSpecial.getSpecialDiscountReason()).isEqualTo("No special discount");
    assertThat(nothingSpecial.getTotal()).isEqualByComparingTo("9016.00");
  }

  /** dmn-generator.test.ts of rule-engine-vscode checks that the generator still writes these files. */
  private static String newDmnRuleFile(String name) throws IOException {
    return Files.readString(Project.current().directory().getParent()
        .resolve("rule-engine-vscode/extension/src/dmn/fixtures").resolve(name));
  }

  /** The generated rule reads every type: dates, times, nested data classes and lists. */
  @Test
  void filesOfNewDmnRule_runInTheConnector(BpmClient client) throws IOException {
    String generated = newDmnRuleFile("generated-rule.dmn");
    String dmn = withOutput(withOutput(withOutput(generated,
        1, "testData.customer.name + \", \" + testData.customer.address.city + \", \" + string(count(testData.customer.tags))"
            + " + \" tags, \" + testData.positions[2].city + \", opens \" + string(testData.openingTime)"),
        2, "testData.amount + count(testData.labels) + (if testData.customer.vip then 0.5 else 0)"),
        3, "date(testData.orderedAt) + duration(\"P30D\")")
        .replaceFirst("(<inputEntry id=\"_rule_input_13\">\\s*<text>)-(</text>)", "$1&gt;= date(&quot;2026-12-01&quot;)$2");
    assertThat(dmn).as("the rule of the test, in the place of the placeholder").doesNotContain("<text>null</text>")
        .contains("&gt;= date(&quot;2026-12-01&quot;)").isNotEqualTo(generated);
    assertThat(RuleEngine.client().validate(dmn).messages()).extracting(Message::severity).doesNotContain(Message.ERROR);
    ModelDeployer.register(RuleEngine.client(), VersionStore.current(), "generated-rule",
        RegisterVersionRequest.builder().content(dmn).source(VersionSource.API).build());

    TestData result = TestBusinessRuleTask.run(client, "generatedRule", TestBusinessRuleTask.typedData());

    assertThat(result.getErrorMessage()).isNull();
    Recommendation recommendation = result.getRecommendation();
    assertThat(recommendation.getProduct()).isEqualTo("Jane Doe, Zug, 2 tags, Bern, opens 08:00:00");
    assertThat(recommendation.getScore()).as("1500 + one label + 0.5 for a VIP").isEqualTo(1501.5);
    assertThat(recommendation.getValidUntil()).as("30 days after the day of in.orderedAt").isEqualTo(new Date(2027, 1, 14));

    ModelDeployer.register(RuleEngine.client(), VersionStore.current(), "template-rule",
        RegisterVersionRequest.builder().content(newDmnRuleFile("template-rule.dmn")).source(VersionSource.API).build());
    assertThat(RuleEngine.evaluate("template-rule", "output", Map.of("input", "anything")).results())
        .as("the placeholder rule of the template").containsEntry("output", "");
  }

  private static String withOutput(String dmn, int column, String expression) {
    String escaped = expression.replace("&", "&amp;").replace("\"", "&quot;").replace(">", "&gt;");
    return dmn.replaceFirst("(<outputEntry id=\"_rule_output_" + column + "\">\\s*<text>)[^<]*(</text>)",
        "$1" + java.util.regex.Matcher.quoteReplacement(escaped) + "$2");
  }

  @Test
  void versionActivatedFromThePortal_isLiveAtOnce_andSurvivesRedeployment(BpmClient client) {
    var initialExecution = TestInvoicePricing.execute(client, InvoiceSamples.standard());
    assertThat(silverDiscount(initialExecution.subResult().param("invoice", Invoice.class))).isEqualTo(2);
    int projectVersion = TestBusinessRuleTask.decidedBy(initialExecution, DEMO);

    // a rule owner raises the discount of Silver customers
    String current = VersionStore.current().content(DEMO, projectVersion);
    String changed = SILVER.matcher(current).replaceFirst("3");
    assertThat(changed).isNotEqualTo(current);
    ModelVersion draft = RuleEngine.register(DEMO, changed, "rule.editor", "Silver customers get 3%");
    assertThat(draft.status()).isEqualTo(VersionStatus.DRAFT);
    assertThat(silverDiscount(client)).as("a draft is not live").isEqualTo(2);

    assertThat(RuleEngine.approve(DEMO, draft.version()).status()).isEqualTo(VersionStatus.APPROVED);
    ModelVersion active = RuleEngine.activate(DEMO, draft.version(), "rule.approver");
    assertThat(active.status()).isEqualTo(VersionStatus.ACTIVE);
    assertThat(active.activatedBy()).isEqualTo("rule.approver");

    var activationExecution = TestInvoicePricing.execute(client, InvoiceSamples.standard());
    Invoice afterActivation = activationExecution.subResult().param("invoice", Invoice.class);
    assertThat(silverDiscount(afterActivation)).as("live without restart or deployment").isEqualTo(3);
    assertThat(afterActivation.getTotal()).isEqualByComparingTo("8878.00");
    assertThat(TestBusinessRuleTask.decidedBy(activationExecution, DEMO)).isEqualTo(draft.version());
    assertThat(DiscountTable.of(draft.version()).rules().get(12).getOutputs()).as("the table the page shows")
        .containsExactly("3", "\"Silver customer\"", "0.5", "\"Complete workplace: 4 categories\"");

    // redeployment
    ModelDeployer.reset();
    var deployed = RuleEngine.deploy(Project.current());
    assertThat(deployed).extracting(ModelVersion::model).contains(DEMO, "discount");
    assertThat(silverDiscount(client)).as("redeployment does not overwrite the version of the Portal").isEqualTo(3);

    // rollback
    ModelVersion rolledBack = RuleEngine.rollback(DEMO, "rule.approver");
    assertThat(rolledBack.version()).isEqualTo(projectVersion);
    assertThat(silverDiscount(client)).isEqualTo(2);
    assertThat(RuleEngine.versions(DEMO)).filteredOn(ModelVersion::isActive).hasSize(1);
  }

  @Test
  void invalidDmn_isRejectedWithReadableMessage() {
    assertThatThrownBy(() -> RuleEngine.register("broken", "<definitions>this is not DMN</definitions>", "me", ""))
        .isInstanceOfSatisfying(RuleEngineApiException.class, ex -> {
          assertThat(ex.code()).isEqualTo(RuleEngineApiException.INVALID_MODEL);
          assertThat(ex.getMessage()).contains("Cannot find the declaration of element 'definitions'");
        });
  }

  /** @return both discounts of the sample invoice, with their reasons, and its total */
  private static String discount(BpmClient client, String tier, int laptops) {
    Invoice sample = InvoiceSamples.standard();
    sample.setCustomerTier(tier);
    sample.getLines().get(0).setQuantity(laptops);
    Invoice invoice = TestInvoicePricing.price(client, sample);
    return invoice.getDiscountPercent().stripTrailingZeros().toPlainString() + " " + invoice.getDiscountReason() + " + "
        + invoice.getSpecialDiscountPercent().stripTrailingZeros().toPlainString() + " " + invoice.getSpecialDiscountReason()
        + " = " + invoice.getTotal().toPlainString();
  }

  private static int silverDiscount(BpmClient client) {
    return silverDiscount(TestInvoicePricing.price(client, InvoiceSamples.standard()));
  }

  private static int silverDiscount(Invoice invoice) {
    assertThat(invoice.getDiscountReason()).isEqualTo("Silver customer");
    return invoice.getDiscountPercent().intValue();
  }
}
