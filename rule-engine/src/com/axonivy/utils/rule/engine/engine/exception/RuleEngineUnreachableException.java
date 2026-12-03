package com.axonivy.utils.rule.engine.engine.exception;

/** No DMN engine answers, or none is configured. */
public class RuleEngineUnreachableException extends RuleEngineException {

  private static final long serialVersionUID = 1L;

  public RuleEngineUnreachableException(String message, Throwable cause) {
    super(message, cause);
  }
}
