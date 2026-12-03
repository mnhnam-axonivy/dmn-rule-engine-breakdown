package com.axonivy.utils.rule.engine.engine.exception;

import java.util.List;

import com.axonivy.utils.rule.engine.engine.entity.Message;

import jakarta.ws.rs.core.Response.Status;

public class RuleEngineApiException extends RuleEngineException {

  private static final long serialVersionUID = 1L;

  public static final String MODEL_NOT_FOUND = "MODEL_NOT_FOUND";
  public static final String VERSION_NOT_FOUND = "VERSION_NOT_FOUND";
  public static final String DECISION_NOT_FOUND = "DECISION_NOT_FOUND";
  public static final String NO_ACTIVE_VERSION = "NO_ACTIVE_VERSION";
  public static final String INVALID_MODEL = "INVALID_MODEL";
  public static final String INVALID_STATE = "INVALID_STATE";
  public static final String INVALID_REQUEST = "INVALID_REQUEST";
  public static final String EVALUATION_FAILED = "EVALUATION_FAILED";
  /** The version changes fields that processes map. */
  public static final String FIELDS_CHANGED = "FIELDS_CHANGED";
  public static final String UNSUPPORTED_TYPE = "UNSUPPORTED_TYPE";
  /** The engine is a decision service: no versions at runtime. */
  public static final String NOT_EDITABLE = "NOT_EDITABLE";
  /** The external engine refused the credentials of the REST client ruleEngine. */
  public static final String UNAUTHORIZED = "UNAUTHORIZED";
  public static final String UNKNOWN = "UNKNOWN";

  private static final int UNPROCESSABLE_CONTENT = 422; // not in Status

  private final int statusCode;
  private final String code;
  private final transient List<Message> details;

  public RuleEngineApiException(int statusCode, String code, String message, List<Message> details, Throwable cause) {
    super(message, cause);
    this.statusCode = statusCode;
    this.code = code == null ? UNKNOWN : code;
    this.details = details == null ? List.of() : List.copyOf(details);
  }

  public static RuleEngineApiException badRequest(String code, String message) {
    return badRequest(code, message, null, null);
  }

  public static RuleEngineApiException badRequest(String code, String message, List<Message> details, Throwable cause) {
    return new RuleEngineApiException(Status.BAD_REQUEST.getStatusCode(), code, message, details, cause);
  }

  public static RuleEngineApiException notFound(String code, String message) {
    return new RuleEngineApiException(Status.NOT_FOUND.getStatusCode(), code, message, null, null);
  }

  public static RuleEngineApiException conflict(String code, String message) {
    return conflict(code, message, null);
  }

  public static RuleEngineApiException conflict(String code, String message, List<Message> details) {
    return new RuleEngineApiException(Status.CONFLICT.getStatusCode(), code, message, details, null);
  }

  public static RuleEngineApiException unprocessable(String code, String message, List<Message> details) {
    return new RuleEngineApiException(UNPROCESSABLE_CONTENT, code, message, details, null);
  }

  public int statusCode() {
    return statusCode;
  }

  public String code() {
    return code;
  }

  public List<Message> details() {
    return details == null ? List.of() : details;
  }

  public boolean isModelMissing() {
    return MODEL_NOT_FOUND.equals(code) || NO_ACTIVE_VERSION.equals(code);
  }
}
