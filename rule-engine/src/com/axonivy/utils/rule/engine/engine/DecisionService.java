package com.axonivy.utils.rule.engine.engine;

import java.util.Map;

/** A DMN engine that holds its models, e.g. a KIE decision service built from the .dmn files. */
public interface DecisionService {

  /**
   * @param model the definitions name of the .dmn file
   * @throws com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException MODEL_NOT_FOUND if not held
   */
  DmnResult evaluate(String model, Map<String, Object> input);
}
