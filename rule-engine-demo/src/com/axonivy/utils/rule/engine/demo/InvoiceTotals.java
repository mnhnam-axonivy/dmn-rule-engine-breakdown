package com.axonivy.utils.rule.engine.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Applies the decided discounts: both on the order amount, each rounded to the cent. */
public final class InvoiceTotals {

  private InvoiceTotals() {}

  public static void apply(Invoice invoice) {
    BigDecimal amount = invoice.getOrderAmount();
    invoice.setDiscountAmount(percentOf(amount, invoice.getDiscountPercent()));
    invoice.setSpecialDiscountAmount(percentOf(amount, invoice.getSpecialDiscountPercent()));
    invoice.setTotal(amount.subtract(invoice.getDiscountAmount()).subtract(invoice.getSpecialDiscountAmount()));
  }

  /** No percent counts as 0: a version stored before the special discount existed does not decide it. */
  private static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
    BigDecimal value = percent == null ? BigDecimal.ZERO : amount.multiply(percent).movePointLeft(2);
    return value.setScale(2, RoundingMode.HALF_UP);
  }
}
