package com.axonivy.utils.rule.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;

import com.axonivy.utils.rule.engine.demo.DiscountTable;
import com.axonivy.utils.rule.engine.demo.Invoice;
import com.axonivy.utils.rule.engine.demo.RuleRow;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.environment.IvyTest;

/**
 * The table of the demo page: read from the model as FEEL text, and the rule that decided found by its result.
 */
@IvyTest
class TestDiscountTable {

  /** As New DMN Rule wrote it, with two columns that compute their values from the lines. */
  @Test
  void tableOfTheProjectFile_andTheRuleThatDecided() {
    DiscountTable.Table table = DiscountTable.of(null);

    assertThat(table.decision()).isEqualTo("invoice_discount");
    assertThat(table.hitPolicy()).isEqualTo("FIRST");
    assertThat(table.inputs()).containsExactly("invoice.customerTier", "invoice.orderAmount", "accessory lines", "categories");
    assertThat(table.inputExpressions()).containsExactly("invoice.customerTier", "invoice.orderAmount",
        "count(invoice.lines[category = \"Accessories\"])", "count(distinct values(invoice.lines.category))");
    assertThat(table.outputs())
        .containsExactly("discountPercent", "discountReason", "specialDiscountPercent", "specialDiscountReason");
    assertThat(table.rules()).hasSize(16);
    RuleRow silver = table.rules().get(12);
    assertThat(silver.getInputs()).as("unescaped").containsExactly("\"Silver\"", "-", "-", ">= 4");
    assertThat(silver.getOutputs()).containsExactly("2", "\"Silver customer\"", "0.5", "\"Complete workplace: 4 categories\"");

    assertThat(table.matching(result("2", "Silver customer", "0.5", "Complete workplace: 4 categories"))).isEqualTo(13);
    assertThat(table.matching(result("5", "Gold customer", "1", "Gold, 3 or more accessory lines"))).isEqualTo(8);
    assertThat(table.matching(result("8.00", "Platinum customer", "0", "No special discount"))).as("the same number")
        .isEqualTo(4);
    assertThat(table.matching(result("3", "Silver customer", "0", "No special discount"))).as("no rule gives this result")
        .isNull();
  }

  @Test
  void columnAddedByARuleOwner() throws IOException {
    String keyAccount = Files.readString(Project.current().directory()
        .resolve("src_test/com/axonivy/utils/rule/engine/scenario/invoice-discount-key-account.dmn.xml"));

    DiscountTable.Table table = DiscountTable.read(keyAccount, "discount");

    assertThat(table.inputs()).containsExactly("customerTier", "orderAmount", "customer");
    assertThat(table.rules()).hasSize(8);
    assertThat(table.rules().get(0).getInputs()).containsExactly("-", "-", "\"Bluebird Architects\"");
    assertThat(table.matching(result("10", "Key account: framework contract"))).isEqualTo(1);
    assertThatThrownBy(() -> DiscountTable.read("<definitions xmlns=\"https://www.omg.org/spec/DMN/20230324/MODEL/\"/>"))
        .hasMessageContaining("no decision table 'invoice_discount'");
  }

  private static Invoice result(String percent, String reason) {
    var invoice = new Invoice();
    invoice.setDiscountPercent(new BigDecimal(percent));
    invoice.setDiscountReason(reason);
    return invoice;
  }

  private static Invoice result(String percent, String reason, String specialPercent, String specialReason) {
    var invoice = result(percent, reason);
    invoice.setSpecialDiscountPercent(new BigDecimal(specialPercent));
    invoice.setSpecialDiscountReason(specialReason);
    return invoice;
  }
}
