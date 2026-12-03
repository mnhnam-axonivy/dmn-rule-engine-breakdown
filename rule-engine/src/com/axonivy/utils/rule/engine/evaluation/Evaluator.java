package com.axonivy.utils.rule.engine.evaluation;

import java.util.LinkedHashMap;
import java.util.List;

import com.axonivy.utils.rule.engine.engine.DmnResult;
import com.axonivy.utils.rule.engine.engine.RuleEngineClient;
import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.evaluation.entity.EvaluateRequest;
import com.axonivy.utils.rule.engine.evaluation.entity.EvaluateResponse;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;

public final class Evaluator {

  /** The version reported for a decision service, which has no versions. */
  public static final int DEPLOYED = 0;

  private interface Errors {
    String DECISION_NOT_FOUND = "%s has no decision '%s'. Its decisions are: %s";
    String EVALUATION_FAILED = "Evaluation of %s failed: %s";
    String UNKNOWN_ERROR = "unknown error";
  }

  private interface Subjects {
    String VERSION = "version %d of model '%s'";
    String DEPLOYED = "model '%s' of %s";
  }

  private record Evaluated(String model, int version, String subject) {}

  private Evaluator() {}

  public static EvaluateResponse evaluate(RuleEngineClient client, VersionStore store, ModelVersion version,
      EvaluateRequest request) {
    var result = client.evaluate(store.content(version.model(), version.version()), request.input());
    var evaluated = new Evaluated(version.model(), version.version(),
        Subjects.VERSION.formatted(version.version(), version.model()));
    return response(evaluated, request, result);
  }

  /** @param name the definitions name, by which the decision service knows the model */
  public static EvaluateResponse evaluateDeployed(RuleEngineClient client, String model, String name,
      EvaluateRequest request) {
    var result = client.evaluateModel(name, request.input());
    return response(new Evaluated(model, DEPLOYED, Subjects.DEPLOYED.formatted(name, client.description())), request,
        result);
  }

  private static EvaluateResponse response(Evaluated evaluated, EvaluateRequest request, DmnResult result) {
    var decision = decisionName(request.decision());
    return decision == null ? all(evaluated, result) : one(evaluated, decision, result);
  }

  private static EvaluateResponse all(Evaluated evaluated, DmnResult result) {
    requireNoErrors(evaluated, result.messages());
    return response(evaluated, null, null, result);
  }

  /** Ignores errors of the other decisions: the engine evaluates them too, and they may lack inputs. */
  private static EvaluateResponse one(Evaluated evaluated, String name, DmnResult result) {
    var decision = result.decision(name).orElseThrow(() -> RuleEngineApiException.notFound(
        RuleEngineApiException.DECISION_NOT_FOUND,
        Errors.DECISION_NOT_FOUND.formatted(capitalized(evaluated.subject()), name, result.decisionNames())));
    if (!decision.succeeded()) {
      throw failed(evaluated, decision.messages());
    }
    return response(evaluated, name, decision.result(), new DmnResult(List.of(decision), decision.messages()));
  }

  private static EvaluateResponse response(Evaluated evaluated, String decision, Object result, DmnResult dmnResult) {
    var results = new LinkedHashMap<String, Object>();
    dmnResult.decisions().stream()
        .filter(DmnResult.Decision::succeeded)
        .forEach(each -> results.put(each.name(), each.result()));
    var messages = dmnResult.messages();
    return new EvaluateResponse(evaluated.model(), evaluated.version(), decision, result, results,
        messages.isEmpty() ? null : messages);
  }

  private static void requireNoErrors(Evaluated evaluated, List<Message> messages) {
    if (messages.stream().anyMatch(Message::isError)) {
      throw failed(evaluated, messages);
    }
  }

  private static RuleEngineApiException failed(Evaluated evaluated, List<Message> messages) {
    String first = messages.stream().filter(Message::isError).map(Message::message).findFirst().orElse(Errors.UNKNOWN_ERROR);
    return RuleEngineApiException.unprocessable(RuleEngineApiException.EVALUATION_FAILED,
        Errors.EVALUATION_FAILED.formatted(evaluated.subject(), first), messages);
  }

  private static String capitalized(String subject) {
    return Character.toUpperCase(subject.charAt(0)) + subject.substring(1);
  }

  private static String decisionName(String decision) {
    return decision == null || decision.isBlank() ? null : decision.trim();
  }
}
