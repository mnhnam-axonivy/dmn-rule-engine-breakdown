package com.axonivy.utils.rule.engine.demo;

import java.util.ArrayList;

import com.axonivy.utils.rule.engine.demo.InvoicePricingDialog.InvoicePricingDialogData;

import ch.ivyteam.ivy.environment.Ivy;
import ch.ivyteam.ivy.scripting.objects.List;

/**
 * What the page of the demo shows besides the priced invoice: the version that decided, its tables, and the rule that
 * matched in each. In Java, because IvyScript initializes a field it reads: a version that is not set would read as 0.
 */
public final class InvoicePricingPage {

  private InvoicePricingPage() {}

  /** After the callable priced the invoice. */
  public static void priced(InvoicePricingDialogData data) {
    boolean decided = data.getErrorCode() == null || data.getErrorCode().isBlank();
    data.setRuleVersion(decided ? RuleVersion.ofCase(DiscountTable.MODEL) : null);
    data.setPreviousTotal(decided ? data.getLastTotal() : null);
    if (decided) {
      data.setLastTotal(data.getInvoice().getTotal());
    }
    showTables(data, decided);
  }

  private static void showTables(InvoicePricingDialogData data, boolean decided) {
    var tables = new ArrayList<RuleTable>();
    for (String decision : DiscountTable.DECISIONS) {
      try {
        tables.add(ruleTable(DiscountTable.of(data.getRuleVersion(), decision), decided ? data.getInvoice() : null));
      } catch (IllegalStateException ex) {
        // e.g. a version a rule owner stored before the model had this decision
        Ivy.log().warn("Rule engine demo: the table " + decision + " cannot be shown. " + ex.getMessage());
      }
    }
    data.setTables(List.create(RuleTable.class, tables));
  }

  private static RuleTable ruleTable(DiscountTable.Table table, Invoice decided) {
    Integer matched = decided == null ? null : table.matching(decided);
    var rules = new ArrayList<RuleRow>();
    for (RuleRow rule : table.rules()) {
      rule.setMatched(rule.getNumber().equals(matched));
      rules.add(rule);
    }
    var shown = new RuleTable();
    shown.setDecision(table.decision());
    shown.setHitPolicy(table.hitPolicy());
    shown.setInputs(List.create(String.class, table.inputs()));
    shown.setInputExpressions(List.create(String.class, table.inputExpressions()));
    shown.setOutputs(List.create(String.class, table.outputs()));
    shown.setRules(List.create(RuleRow.class, rules));
    return shown;
  }
}
