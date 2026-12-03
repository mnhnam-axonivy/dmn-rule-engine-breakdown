package com.axonivy.utils.rule.engine.program.internal;

import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineTimeoutException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineUnreachableException;

import ch.ivyteam.ivy.bpm.error.BpmError;

/** BPMN errors of the Business Rule Task. */
public final class RuleErrors {

  public static final String TIMEOUT = "rule:engine:timeout";
  public static final String UNREACHABLE = "rule:engine:unreachable";
  /** Unknown model or decision, invalid DMN file or failed evaluation. */
  public static final String DMN = "rule:engine:dmn";
  /** Incomplete configuration, or process data that cannot be mapped. */
  public static final String MAPPING = "rule:engine:mapping";

  public static final String ATTRIBUTE_CODE = "ruleEngineCode";
  public static final String ATTRIBUTE_DETAILS = "ruleEngineDetails";
  public static final String ATTRIBUTE_MODEL = "ruleEngineModel";

  private RuleErrors() {}

  public static BpmError mapping(String message) {
    return BpmError.create(MAPPING).withMessage(message).build();
  }

  public static BpmError mapping(String message, Throwable cause) {
    return BpmError.create(MAPPING).withMessage(message).withCause(cause).build();
  }

  public static BpmError of(RuleEngineException ex, String model) {
    var error = BpmError.create(code(ex))
        .withMessage(ex.getMessage())
        .withCause(ex)
        .withAttribute(ATTRIBUTE_MODEL, model);
    if (ex instanceof RuleEngineApiException api) {
      error.withAttribute(ATTRIBUTE_CODE, api.code());
      if (!api.details().isEmpty()) {
        var details = new StringBuilder();
        api.details().forEach(detail -> details.append(detail.severity()).append(": ")
            .append(detail.message()).append('\n'));
        error.withAttribute(ATTRIBUTE_DETAILS, details.toString().strip());
      }
    }
    return error.build();
  }

  private static String code(RuleEngineException ex) {
    if (ex instanceof RuleEngineTimeoutException) {
      return TIMEOUT;
    }
    return ex instanceof RuleEngineUnreachableException ? UNREACHABLE : DMN;
  }
}
